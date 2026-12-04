package me.ultard.vacatime.service

import me.ultard.vacatime.domain.Department
import me.ultard.vacatime.domain.Shift
import me.ultard.vacatime.domain.ShiftPlan
import me.ultard.vacatime.domain.Vacation
import me.ultard.vacatime.domain.VacationStatus
import me.ultard.vacatime.dto.AvailabilityDto
import me.ultard.vacatime.dto.DepartmentAvailabilityDto
import me.ultard.vacatime.dto.ShiftAvailabilityDto
import me.ultard.vacatime.dto.ShiftDayAvailabilityDto
import me.ultard.vacatime.dto.StaffingShortageDto
import me.ultard.vacatime.error.NotFoundException
import me.ultard.vacatime.error.ValidationException
import me.ultard.vacatime.repository.DepartmentRepository
import me.ultard.vacatime.repository.ShiftPlanRepository
import me.ultard.vacatime.repository.ShiftRepository
import me.ultard.vacatime.repository.VacationRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.UUID

@Service
@Transactional(readOnly = true)
class AvailabilityService(
    private val departmentRepository: DepartmentRepository,
    private val shiftRepository: ShiftRepository,
    private val shiftPlanRepository: ShiftPlanRepository,
    private val vacationRepository: VacationRepository,
) {
    fun forecast(
        from: LocalDate,
        to: LocalDate,
        departmentId: UUID?,
    ): AvailabilityDto {
        validateRange(from, to)
        if (departmentId != null &&
            departmentRepository.findByIdAndActiveTrue(departmentId) == null
        ) {
            throw NotFoundException("Department not found")
        }

        val shifts =
            shiftRepository
                .findActiveForAvailability()
                .filter { departmentId == null || it.department?.id == departmentId }
        val plans = shiftPlanRepository.findAvailabilityPlans(from, to, departmentId)
        val plansByKey = plans.associateBy { requireNotNull(it.shift).id to it.workDate }
        val employeeIds =
            plans
                .flatMap {
                    it.assignments.mapNotNull { assignment ->
                        assignment.employee?.id
                    }
                }.toSet()
        val vacations =
            if (employeeIds.isEmpty()) {
                emptyList()
            } else {
                vacationRepository.findAvailabilityVacations(
                    employeeIds,
                    setOf(VacationStatus.APPROVED, VacationStatus.PENDING),
                    from,
                    to,
                )
            }
        val vacationsByEmployee = vacations.groupBy { it.employee!!.id }
        val dates = generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.toList()

        val result =
            shifts
                .groupBy { requireNotNull(it.department) }
                .map { (department, departmentShifts) ->
                    department.toAvailabilityDto(
                        departmentShifts,
                        dates,
                        plansByKey,
                        vacationsByEmployee,
                    )
                }
        return AvailabilityDto(from, to, result)
    }

    /**
     * Planned shifts that would fall below their minimum staff if [vacationId] were approved.
     * Only today and later dates are checked: past plans can no longer be staffed differently.
     */
    fun approvalImpact(vacationId: UUID): List<StaffingShortageDto> {
        val vacation =
            vacationRepository.findById(vacationId).orElse(null)
                ?: throw NotFoundException("Vacation not found")
        val employeeId = requireNotNull(vacation.employee).id
        val from = maxOf(vacation.startDate, LocalDate.now())

        if (from.isAfter(vacation.endDate)) return emptyList()

        val plans =
            shiftPlanRepository
                .findAvailabilityPlans(from, vacation.endDate, null)
                .filter { employeeId in it.assignedEmployeeIds() }

        if (plans.isEmpty()) return emptyList()

        val otherApprovedByEmployee =
            vacationRepository
                .findAvailabilityVacations(
                    plans.flatMap { it.assignedEmployeeIds() }.toSet(),
                    setOf(VacationStatus.APPROVED),
                    from,
                    vacation.endDate,
                ).filter { it.id != vacation.id }
                .groupBy { requireNotNull(it.employee).id }

        return plans.mapNotNull { plan ->
            val employees = plan.assignedEmployeeIds()
            val absent =
                employees.absentOn(
                    plan.workDate,
                    VacationStatus.APPROVED,
                    otherApprovedByEmployee,
                )
            val availableBefore = employees.size - absent.size
            val availableAfter = availableBefore - 1

            if (availableAfter >= plan.minimumStaff) return@mapNotNull null

            val shift = requireNotNull(plan.shift)

            StaffingShortageDto(
                date = plan.workDate,
                departmentName = requireNotNull(shift.department).name,
                shiftName = shift.name,
                minimumStaff = plan.minimumStaff,
                availableBefore = availableBefore,
                availableAfter = availableAfter,
            )
        }
    }

    private fun validateRange(
        from: LocalDate,
        to: LocalDate,
    ) {
        val today = LocalDate.now()
        if (from.isAfter(to) || from.isBefore(today) || ChronoUnit.DAYS.between(from, to) > 365) {
            throw ValidationException(
                "Availability range must be within today and the following 365 days",
            )
        }
    }
}

private fun Department.toAvailabilityDto(
    shifts: List<Shift>,
    dates: List<LocalDate>,
    plansByKey: Map<Pair<UUID, LocalDate>, ShiftPlan>,
    vacationsByEmployee: Map<UUID, List<Vacation>>,
) = DepartmentAvailabilityDto(
    id = id,
    name = name,
    shifts =
        shifts.map { shift ->
            ShiftAvailabilityDto(
                id = shift.id,
                name = shift.name,
                days =
                    dates.map { date ->
                        val plan =
                            plansByKey[shift.id to date]
                                ?: return@map ShiftDayAvailabilityDto.unplanned(date)

                        plan.toDayAvailability(vacationsByEmployee)
                    },
            )
        },
)

private fun ShiftPlan.toDayAvailability(
    vacationsByEmployee: Map<UUID, List<Vacation>>,
): ShiftDayAvailabilityDto {
    val employees = assignedEmployeeIds()
    val approvedEmployees =
        employees.absentOn(
            workDate,
            VacationStatus.APPROVED,
            vacationsByEmployee,
        )
    val pendingEmployees =
        (employees - approvedEmployees).absentOn(
            workDate,
            VacationStatus.PENDING,
            vacationsByEmployee,
        )

    val availableAfterApproved = employees.size - approvedEmployees.size
    val forecastAvailable = availableAfterApproved - pendingEmployees.size

    return ShiftDayAvailabilityDto(
        date = workDate,
        planned = true,
        minimumStaff = minimumStaff,
        scheduledStaff = employees.size,
        approvedAbsent = approvedEmployees.size,
        pendingAbsent = pendingEmployees.size,
        availableAfterApproved = availableAfterApproved,
        forecastAvailable = forecastAvailable,
        confirmedShortage = availableAfterApproved < minimumStaff,
        forecastShortage = forecastAvailable < minimumStaff,
    )
}

private fun ShiftPlan.assignedEmployeeIds(): Set<UUID> =
    assignments
        .mapNotNull {
            it.employee?.id
        }.toSet()

/** Employees from this set who have a vacation with [status] covering [date]. */
private fun Set<UUID>.absentOn(
    date: LocalDate,
    status: VacationStatus,
    vacationsByEmployee: Map<UUID, List<Vacation>>,
): Set<UUID> =
    filterTo(mutableSetOf()) { employeeId ->
        vacationsByEmployee[employeeId].orEmpty().any {
            it.status == status && it.startDate <= date && it.endDate >= date
        }
    }
