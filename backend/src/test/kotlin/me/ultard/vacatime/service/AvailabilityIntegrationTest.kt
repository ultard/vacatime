package me.ultard.vacatime.service

import me.ultard.vacatime.domain.Role
import me.ultard.vacatime.domain.User
import me.ultard.vacatime.domain.VacationStatus
import me.ultard.vacatime.dto.AvailabilityDto
import me.ultard.vacatime.dto.DepartmentDto
import me.ultard.vacatime.dto.DepartmentRequest
import me.ultard.vacatime.dto.ShiftAssignmentRequest
import me.ultard.vacatime.dto.ShiftDayRequest
import me.ultard.vacatime.dto.ShiftDto
import me.ultard.vacatime.dto.ShiftPlanRequest
import me.ultard.vacatime.dto.ShiftRequest
import me.ultard.vacatime.dto.StaffingShortageDto
import me.ultard.vacatime.support.ApiIntegrationTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.LocalDate
import java.util.UUID

class AvailabilityIntegrationTest : ApiIntegrationTest() {
    // Plans are replaced per date for the whole database, so each test uses its own dates.
    private fun planDay(offset: Long): LocalDate = LocalDate.now().plusDays(offset)

    @Test
    fun `forecast separates confirmed and pending shortages`() {
        val scenario = createScenario(planDay(200))

        val availability =
            response<AvailabilityDto>(
                mockMvc
                    .perform(
                        get("/api/analytics/availability")
                            .header("Authorization", authorization(scenario.editor))
                            .param("from", scenario.firstDay.toString())
                            .param("to", scenario.secondDay.toString())
                            .param("departmentId", scenario.departmentId.toString()),
                    ).andExpect(status().isOk),
            )
        val (firstDay, secondDay) =
            availability.departments
                .single()
                .shifts
                .single()
                .days

        assertEquals(3, firstDay.scheduledStaff)
        assertEquals(1, firstDay.pendingAbsent)
        assertEquals(2, firstDay.forecastAvailable)
        assertFalse(firstDay.forecastShortage!!)

        assertEquals(1, secondDay.approvedAbsent)
        assertEquals(1, secondDay.availableAfterApproved)
        assertTrue(secondDay.confirmedShortage!!)
        assertTrue(secondDay.forecastShortage!!)
    }

    @Test
    fun `staffing impact lists only shifts that would fall below minimum`() {
        val scenario = createScenario(planDay(210))

        val shortages =
            response<Array<StaffingShortageDto>>(
                mockMvc
                    .perform(
                        get("/api/vacations/${scenario.pendingVacationId}/staffing-impact")
                            .header("Authorization", authorization(scenario.editor)),
                    ).andExpect(status().isOk),
            )

        val shortage = shortages.single()

        assertEquals(scenario.secondDay, shortage.date)
        assertEquals(2, shortage.minimumStaff)
        assertEquals(1, shortage.availableBefore)
        assertEquals(0, shortage.availableAfter)
    }

    @Test
    fun `staffing impact of unknown vacation is not found`() {
        val editor = createUser(Role.EDITOR)

        mockMvc
            .perform(
                get("/api/vacations/${UUID.randomUUID()}/staffing-impact")
                    .header("Authorization", authorization(editor)),
            ).andExpect(status().isNotFound)
    }

    private data class Scenario(
        val editor: User,
        val departmentId: UUID,
        val firstDay: LocalDate,
        val secondDay: LocalDate,
        val pendingVacationId: UUID,
    )

    /**
     * One shift with minimum 2. First day: employees A, B, C; second day: A and B.
     * B has an approved vacation on the second day, A has a pending vacation on both days.
     */
    private fun createScenario(firstDay: LocalDate): Scenario {
        val admin = createUser(Role.ADMIN)
        val editor = createUser(Role.EDITOR)
        val employeeA = createUser(Role.VIEWER)
        val employeeB = createUser(Role.VIEWER)
        val employeeC = createUser(Role.VIEWER)
        val secondDay = firstDay.plusDays(1)

        val department =
            response<DepartmentDto>(
                postJson(
                    "/api/admin/departments",
                    DepartmentRequest("Dept ${UUID.randomUUID()}"),
                    admin,
                ).andExpect(status().isOk),
            )
        val shift =
            response<ShiftDto>(
                postJson(
                    "/api/admin/departments/${department.id}/shifts",
                    ShiftRequest("Day"),
                    admin,
                ).andExpect(status().isOk),
            )
        val plan =
            ShiftPlanRequest(
                listOf(
                    ShiftDayRequest(
                        firstDay,
                        listOf(
                            ShiftAssignmentRequest(
                                shift.id,
                                2,
                                listOf(employeeA.id, employeeB.id, employeeC.id),
                            ),
                        ),
                    ),
                    ShiftDayRequest(
                        secondDay,
                        listOf(
                            ShiftAssignmentRequest(shift.id, 2, listOf(employeeA.id, employeeB.id)),
                        ),
                    ),
                ),
            )

        mockMvc
            .perform(
                put("/api/admin/shift-plans")
                    .header("Authorization", authorization(admin))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(plan)),
            ).andExpect(status().isOk)

        createVacation(
            editor,
            vacationRequest(
                employeeB,
                secondDay,
            ).copy(endDate = secondDay, status = VacationStatus.APPROVED),
        )

        val pending =
            createVacation(
                editor,
                vacationRequest(
                    employeeA,
                    firstDay,
                ).copy(endDate = secondDay, status = VacationStatus.PENDING),
            )

        return Scenario(editor, department.id, firstDay, secondDay, pending.id)
    }
}
