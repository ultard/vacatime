package me.ultard.vacatime.service

import me.ultard.vacatime.dto.AnalyticsDto
import me.ultard.vacatime.repository.VacationRepository
import me.ultard.vacatime.repository.VacationSummaryGroup
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class AnalyticsService(
    private val vacationRepository: VacationRepository,
) {
    fun summary(): AnalyticsDto {
        val groups = vacationRepository.summarize()
        val totalCount = groups.sumOf { it.count }
        val totalDays = groups.sumOf { it.totalDays }

        return AnalyticsDto(
            totalCount = totalCount,
            activeCount = groups.filterNot { it.archived }.sumOf { it.count },
            archivedCount = groups.filter { it.archived }.sumOf { it.count },
            urgentCount = groups.filter { it.urgent }.sumOf { it.count },
            averageDaysCount = if (totalCount == 0L) 0.0 else totalDays.toDouble() / totalCount,
            byVacationType = groups.countBy { it.vacationTypeName },
            byStatus = groups.countBy { it.status.name },
            byPriority = groups.countBy { it.priority.name },
        )
    }

    private fun List<VacationSummaryGroup>.countBy(
        key: (VacationSummaryGroup) -> String,
    ): Map<String, Long> = groupBy(key).mapValues { (_, groups) -> groups.sumOf { it.count } }
}
