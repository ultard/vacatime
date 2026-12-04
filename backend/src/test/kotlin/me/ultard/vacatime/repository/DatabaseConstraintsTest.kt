package me.ultard.vacatime.repository

import me.ultard.vacatime.support.ApiIntegrationTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate
import java.util.UUID

class DatabaseConstraintsTest : ApiIntegrationTest() {
    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    fun `assignment date must match its plan date`() {
        val employee = createUser()
        val planDate = LocalDate.now().plusDays(300)
        val planId = createPlan(planDate)

        jdbcTemplate.update(
            "INSERT INTO shift_plan_assignments (id, plan_id, employee_id, work_date) VALUES (?, ?, ?, ?)",
            UUID.randomUUID(),
            planId,
            employee.id,
            planDate,
        )

        assertThrows<DataIntegrityViolationException> {
            jdbcTemplate.update(
                "INSERT INTO shift_plan_assignments (id, plan_id, employee_id, work_date) VALUES (?, ?, ?, ?)",
                UUID.randomUUID(),
                planId,
                createUser().id,
                planDate.plusDays(1),
            )
        }
    }

    private fun createPlan(date: LocalDate): UUID {
        val departmentId = UUID.randomUUID()
        val shiftId = UUID.randomUUID()
        val planId = UUID.randomUUID()

        jdbcTemplate.update(
            "INSERT INTO departments (id, name, active, created_at, updated_at) VALUES (?, ?, true, now(), now())",
            departmentId,
            "Dept $departmentId",
        )
        jdbcTemplate.update(
            "INSERT INTO shifts (id, department_id, name, active, created_at, updated_at) VALUES (?, ?, 'Day', true, now(), now())",
            shiftId,
            departmentId,
        )
        jdbcTemplate.update(
            "INSERT INTO shift_plans (id, shift_id, work_date, minimum_staff) VALUES (?, ?, ?, 1)",
            planId,
            shiftId,
            date,
        )

        return planId
    }
}
