package me.ultard.vacatime.filter

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.slf4j.MDC
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter
import java.util.UUID

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class CorrelationFilter : OncePerRequestFilter() {
    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        val correlationId =
            request.getHeader("X-Correlation-ID")?.takeIf {
                it.matches(Regex("[a-zA-Z0-9._-]{1,100}"))
            } ?: UUID.randomUUID().toString()

        request.setAttribute("correlationId", correlationId)
        response.setHeader("X-Correlation-ID", correlationId)
        MDC.put("correlationId", correlationId)

        val startedAt = System.nanoTime()

        try {
            filterChain.doFilter(request, response)
        } finally {
            logRequest(request, response, startedAt)
            MDC.remove("correlationId")
        }
    }

    /** One line per request without query string or headers, so tokens and personal data stay out of the log. */
    private fun logRequest(
        request: HttpServletRequest,
        response: HttpServletResponse,
        startedAt: Long,
    ) {
        if (request.requestURI == HEALTH_PATH) return

        val durationMs = (System.nanoTime() - startedAt) / NANOS_PER_MILLI

        if (response.status >= SERVER_ERROR) {
            log.warn(
                "{} {} -> {} in {} ms",
                request.method,
                request.requestURI,
                response.status,
                durationMs,
            )
            return
        }

        log.info(
            "{} {} -> {} in {} ms",
            request.method,
            request.requestURI,
            response.status,
            durationMs,
        )
    }

    private companion object {
        val log = LoggerFactory.getLogger(CorrelationFilter::class.java)

        // Docker and uptime checks poll health every few seconds and would drown the useful lines.
        const val HEALTH_PATH = "/actuator/health"
        const val NANOS_PER_MILLI = 1_000_000
        const val SERVER_ERROR = 500
    }
}
