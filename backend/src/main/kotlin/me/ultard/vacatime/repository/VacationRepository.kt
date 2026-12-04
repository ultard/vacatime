package me.ultard.vacatime.repository

import me.ultard.vacatime.domain.Vacation
import me.ultard.vacatime.domain.VacationPriority
import me.ultard.vacatime.domain.VacationStatus
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.JpaSpecificationExecutor
import org.springframework.data.jpa.repository.Query
import java.time.LocalDate
import java.util.UUID

/** Vacations that share archived flag, urgency, status, priority and type, counted by the database. */
data class VacationSummaryGroup(
    val archived: Boolean,
    val urgent: Boolean,
    val status: VacationStatus,
    val priority: VacationPriority,
    val vacationTypeName: String,
    val count: Long,
    val totalDays: Long,
)

interface VacationRepository :
    JpaRepository<Vacation, UUID>,
    JpaSpecificationExecutor<Vacation> {
    fun findByVacationNumber(vacationNumber: String): Vacation?

    @Query(
        """
        select count(vacation) > 0 from Vacation vacation
        where vacation.employee.id = :employeeId
          and vacation.id <> :excludedId
          and vacation.archived = false
          and vacation.status in :statuses
          and vacation.startDate <= :endDate
          and vacation.endDate >= :startDate
        """,
    )
    fun hasOverlappingVacation(
        employeeId: UUID,
        excludedId: UUID,
        statuses: Set<VacationStatus>,
        startDate: LocalDate,
        endDate: LocalDate,
    ): Boolean

    @Query(
        """
        select vacation from Vacation vacation
        where vacation.employee.id in :employeeIds
          and vacation.archived = false
          and vacation.status in :statuses
          and vacation.startDate <= :endDate
          and vacation.endDate >= :startDate
        """,
    )
    fun findAvailabilityVacations(
        employeeIds: Set<UUID>,
        statuses: Set<VacationStatus>,
        startDate: LocalDate,
        endDate: LocalDate,
    ): List<Vacation>

    @Query(
        """
        select new me.ultard.vacatime.repository.VacationSummaryGroup(
            vacation.archived, vacation.urgent, vacation.status, vacation.priority, vacationType.name,
            count(vacation), sum(vacation.daysCount)
        )
        from Vacation vacation
        join vacation.vacationType vacationType
        group by vacation.archived, vacation.urgent, vacation.status, vacation.priority, vacationType.name
        """,
    )
    fun summarize(): List<VacationSummaryGroup>
}
