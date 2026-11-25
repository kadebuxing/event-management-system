package com.eventmanagement.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Event domain invariants")
class EventTest {

    private static final LocalDateTime START = LocalDateTime.of(2026, 3, 10, 18, 0);

    private static Event sample() {
        return new Event("EVT-0001", "Java Conference", START, "Hall A", 50, EventStatus.ACTIVE);
    }

    @Test
    @DisplayName("rejects a non-positive capacity")
    void rejectsNonPositiveCapacity() {
        assertThrows(IllegalArgumentException.class,
                () -> new Event("EVT-0001", "Java Conference", START, "Hall A", 0, EventStatus.ACTIVE));
    }

    @Test
    @DisplayName("withDetails keeps id, capacity and status")
    void withDetailsKeepsIdentity() {
        Event updated = sample().withDetails("Renamed", START.plusDays(1), "Hall B");

        assertEquals("EVT-0001", updated.id());
        assertEquals(50, updated.capacity());
        assertEquals(EventStatus.ACTIVE, updated.status());
        assertEquals("Renamed", updated.name());
        assertEquals("Hall B", updated.venue());
    }

    @Test
    @DisplayName("hasStarted is true at the start instant and after it")
    void hasStartedBoundary() {
        Event event = sample();

        assertFalse(event.hasStarted(START.minusSeconds(1)));
        assertTrue(event.hasStarted(START));
        assertTrue(event.hasStarted(START.plusHours(1)));
    }

    @Test
    @DisplayName("isCancelled reflects the status field")
    void isCancelled() {
        assertFalse(sample().isCancelled());
        assertTrue(sample().withStatus(EventStatus.CANCELLED).isCancelled());
    }

    @Test
    @DisplayName("markAttended returns a new registration and keeps the original untouched")
    void markAttendedIsImmutable() {
        Registration registration = new Registration(
                "REG-ABCDEF", "EVT-0001", "Alice", START.minusDays(2), false);

        Registration attended = registration.markAttended();

        assertTrue(attended.attended());
        assertFalse(registration.attended(), "records are immutable");
        assertEquals(registration.reference(), attended.reference());
    }
}
