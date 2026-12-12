package com.eventmanagement.service;

import com.eventmanagement.domain.Event;
import com.eventmanagement.domain.EventStatus;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds the event report exposed as OPEN-7 "Generate Reports".
 *
 * <p>The report combines aggregate figures ({@link ReportOverview}) with one row per
 * event ({@link EventReport}) and can be exported as CSV so the numbers can be used
 * outside the console application.</p>
 */
public final class ReportService {

    private static final List<String> CSV_HEADER = List.of(
            "Event ID", "Name", "Date", "Venue", "Status", "Past",
            "Capacity", "Registered", "Attended", "Available", "Fill %", "Attendance %");

    private final EventService events;

    public ReportService(EventService events) {
        this.events = events;
    }

    /**
     * Snapshot of the current state. {@code upcomingEvents} counts active events that
     * have not started yet; {@code pastEvents} counts everything that has started,
     * regardless of status.
     */
    public Report generate() {
        LocalDateTime now = events.now();
        List<EventReport> rows = new ArrayList<>();
        for (Event event : events.events()) {
            rows.add(new EventReport(
                    event.id(),
                    event.name(),
                    event.start(),
                    event.venue(),
                    event.status(),
                    event.hasStarted(now),
                    event.capacity(),
                    events.registeredCount(event),
                    events.attendedCount(event),
                    events.availablePlaces(event)));
        }

        int activeEvents = (int) rows.stream()
                .filter(row -> row.status() == EventStatus.ACTIVE)
                .count();
        int cancelledEvents = (int) rows.stream()
                .filter(row -> row.status() == EventStatus.CANCELLED)
                .count();
        int pastEvents = (int) rows.stream().filter(EventReport::past).count();
        int upcomingEvents = (int) rows.stream()
                .filter(row -> !row.past() && row.status() == EventStatus.ACTIVE)
                .count();

        ReportOverview overview = new ReportOverview(
                rows.size(),
                activeEvents,
                cancelledEvents,
                upcomingEvents,
                pastEvents,
                rows.stream().mapToInt(EventReport::capacity).sum(),
                rows.stream().mapToInt(EventReport::registered).sum(),
                rows.stream().mapToInt(EventReport::attended).sum());

        return new Report(now, overview, rows);
    }

    /**
     * Renders the report as CSV. Fields containing a comma, a quote or a line break are
     * quoted and their quotes doubled, so the output opens correctly in a spreadsheet.
     */
    public String toCsv(Report report) {
        StringBuilder csv = new StringBuilder();
        csv.append(String.join(",", CSV_HEADER)).append('\n');
        for (EventReport row : report.events()) {
            csv.append(String.join(",",
                            escape(row.eventId()),
                            escape(row.name()),
                            escape(row.start().toString()),
                            escape(row.venue()),
                            escape(row.status().name()),
                            escape(Boolean.toString(row.past())),
                            Integer.toString(row.capacity()),
                            Integer.toString(row.registered()),
                            Integer.toString(row.attended()),
                            Integer.toString(row.available()),
                            Integer.toString(row.fillRatePercent()),
                            Integer.toString(row.attendanceRatePercent())))
                    .append('\n');
        }
        return csv.toString();
    }

    /**
     * Writes the CSV next to the data file, creating parent directories when needed.
     *
     * @return the path that was written
     */
    public Path writeCsv(Report report, Path target) throws IOException {
        Path absolute = target.toAbsolutePath().normalize();
        Path parent = absolute.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(absolute, toCsv(report), StandardCharsets.UTF_8);
        return absolute;
    }

    private static String escape(String value) {
        String text = value == null ? "" : value;
        boolean needsQuotes = text.indexOf(',') >= 0
                || text.indexOf('"') >= 0
                || text.indexOf('\n') >= 0
                || text.indexOf('\r') >= 0;
        if (!needsQuotes) {
            return text;
        }
        return '"' + text.replace("\"", "\"\"") + '"';
    }
}
