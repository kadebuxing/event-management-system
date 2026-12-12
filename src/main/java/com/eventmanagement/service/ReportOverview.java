package com.eventmanagement.service;

/**
 * Aggregate figures shown at the top of a generated report.
 */
public record ReportOverview(
        int totalEvents,
        int activeEvents,
        int cancelledEvents,
        int upcomingEvents,
        int pastEvents,
        int totalCapacity,
        int totalRegistered,
        int totalAttended
) {
    public int fillRatePercent() {
        return totalCapacity <= 0 ? 0 : Math.round(totalRegistered * 100f / totalCapacity);
    }

    public int attendanceRatePercent() {
        return totalRegistered <= 0 ? 0 : Math.round(totalAttended * 100f / totalRegistered);
    }
}
