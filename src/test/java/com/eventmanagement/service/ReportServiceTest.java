package com.eventmanagement.service;

import com.eventmanagement.persistence.DataSnapshot;
import com.eventmanagement.persistence.EventRepository;
import com.eventmanagement.support.InMemoryEventRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression suite for OPEN-7 "Generate Reports".
 */
@DisplayName("ReportService")
class ReportServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-01-01T09:00:00Z"), ZoneId.of("UTC"));
    private static final LocalDateTime NOW = LocalDateTime.now(CLOCK);
    private static final LocalDateTime FUTURE = NOW.plusDays(7);

    private EventService service() throws IOException {
        EventRepository repository = new InMemoryEventRepository(new DataSnapshot(List.of(), List.of()));
        return new EventService(repository, CLOCK);
    }

    @Test
    @DisplayName("aggregates capacity, registrations and attendance across events")
    void aggregatesFigures() throws IOException {
        EventService service = service();
        var conference = service.createEvent("Conference", FUTURE, "Hall A", 10);
        var workshop = service.createEvent("Workshop", FUTURE.plusDays(1), "Hall B", 4);

        service.registerAttendee(conference.id(), "Alice");
        service.registerAttendee(conference.id(), "Bob");
        var cara = service.registerAttendee(workshop.id(), "Cara");
        service.markAttended(workshop.id(), cara.reference());
        service.cancelEvent(workshop.id());

        Report report = new ReportService(service).generate();
        ReportOverview overview = report.overview();

        assertEquals(2, overview.totalEvents());
        assertEquals(1, overview.activeEvents());
        assertEquals(1, overview.cancelledEvents());
        assertEquals(1, overview.upcomingEvents());
        assertEquals(0, overview.pastEvents());
        assertEquals(14, overview.totalCapacity());
        assertEquals(3, overview.totalRegistered());
        assertEquals(1, overview.totalAttended());
        assertEquals(21, overview.fillRatePercent());
        assertEquals(33, overview.attendanceRatePercent());

        EventReport first = report.events().get(0);
        assertEquals(conference.id(), first.eventId());
        assertEquals(2, first.registered());
        assertEquals(0, first.attended());
        assertEquals(8, first.available());
        assertEquals(20, first.fillRatePercent());
        assertEquals(0, first.attendanceRatePercent());

        EventReport second = report.events().get(1);
        assertEquals(1, second.registered());
        assertEquals(1, second.attended());
        assertEquals(25, second.fillRatePercent());
        assertEquals(100, second.attendanceRatePercent());
    }

    @Test
    @DisplayName("reports a zero rate instead of dividing by zero")
    void handlesEmptyDenominators() throws IOException {
        EventService service = service();
        service.createEvent("Unused hall", FUTURE, "Hall A", 10);

        Report report = new ReportService(service).generate();

        assertEquals(1, report.overview().totalEvents());
        assertEquals(0, report.events().get(0).fillRatePercent());
        assertEquals(0, report.events().get(0).attendanceRatePercent());
    }

    @Test
    @DisplayName("handles an empty project")
    void emptyProject() throws IOException {
        Report report = new ReportService(service()).generate();

        assertEquals(0, report.overview().totalEvents());
        assertTrue(report.events().isEmpty());
        assertEquals(1, new ReportService(service()).toCsv(report).lines().count());
    }

    @Test
    @DisplayName("quotes CSV fields that contain a comma or a quote")
    void escapesCsvFields() throws IOException {
        EventService service = service();
        service.createEvent("Java, \"Agile\" Night", FUTURE, "Hall A", 10);

        String csv = new ReportService(service).toCsv(new ReportService(service).generate());
        List<String> lines = csv.lines().toList();

        assertEquals(2, lines.size());
        assertTrue(lines.get(0).startsWith("Event ID,Name,Date"), lines.get(0));
        assertTrue(lines.get(1).contains("\"Java, \"\"Agile\"\" Night\""), lines.get(1));
    }

    @Test
    @DisplayName("writes the CSV to disk, creating parent directories")
    void writesCsv(@TempDir Path dir) throws IOException {
        EventService service = service();
        service.createEvent("Conference", FUTURE, "Hall A", 10);
        ReportService reports = new ReportService(service);
        Report report = reports.generate();

        Path target = dir.resolve("nested/event-report.csv");
        Path written = reports.writeCsv(report, target);

        assertEquals(target.toAbsolutePath().normalize(), written);
        assertEquals(reports.toCsv(report), Files.readString(written, StandardCharsets.UTF_8));
    }
}
