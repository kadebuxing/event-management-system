package com.eventmanagement.service;

import com.eventmanagement.domain.EventStatus;

import java.time.LocalDateTime;

/**
 * One row of the event report produced by {@link ReportService}.
 *
 * <p>Rates are expressed as whole percentages so that the console table and the CSV
 * export show the same numbers. A rate is 0 when its denominator is 0.</p>
 */
public record EventReport(
        String eventId,
        String name,
        LocalDateTime start,
        String venue,
        EventStatus status,
        boolean past,
        int capacity,
        int registered,
        int attended,
        int available
) {
    public int fillRatePercent() {
        return capacity <= 0 ? 0 : Math.round(registered * 100f / capacity);
    }

    public int attendanceRatePercent() {
        return registered <= 0 ? 0 : Math.round(attended * 100f / registered);
    }
}
