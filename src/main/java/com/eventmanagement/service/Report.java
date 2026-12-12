package com.eventmanagement.service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * A generated report: aggregate figures plus one row per event.
 */
public record Report(LocalDateTime generatedAt, ReportOverview overview, List<EventReport> events) {
    public Report {
        events = List.copyOf(events);
    }
}
