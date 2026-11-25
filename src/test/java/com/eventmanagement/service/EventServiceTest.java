package com.eventmanagement.service;

import com.eventmanagement.domain.Event;
import com.eventmanagement.domain.EventStatus;
import com.eventmanagement.domain.Registration;
import com.eventmanagement.persistence.DataSnapshot;
import com.eventmanagement.support.InMemoryEventRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression suite for the booking rules that back OPEN-1, OPEN-2, OPEN-3,
 * OPEN-4, OPEN-5, OPEN-6, OPEN-8 and OPEN-10.
 *
 * <p>Every test runs against a fixed clock so that "future" and "past" are not
 * dependent on when the suite is executed.</p>
 */
class EventServiceTest {

    private static final ZoneId ZONE = ZoneId.of("UTC");
    private static final Instant FIXED_INSTANT = Instant.parse("2026-01-01T09:00:00Z");
    private static final Clock CLOCK = Clock.fixed(FIXED_INSTANT, ZONE);
    private static final LocalDateTime NOW = LocalDateTime.now(CLOCK);
    private static final LocalDateTime FUTURE = NOW.plusDays(7);
    private static final LocalDateTime PAST = NOW.minusDays(1);

    private InMemoryEventRepository repository;

    private EventService newService() throws IOException {
        repository = new InMemoryEventRepository();
        return new EventService(repository, CLOCK);
    }

    private EventService newServiceWith(DataSnapshot snapshot) throws IOException {
        repository = new InMemoryEventRepository(snapshot);
        return new EventService(repository, CLOCK);
    }

    private static Event stored(String id, LocalDateTime start, int capacity) {
        return new Event(id, "Stored Event", start, "Main Hall", capacity, EventStatus.ACTIVE);
    }

    @Nested
    @DisplayName("Creating events (OPEN-1)")
    class CreatingEvents {

        @Test
        @DisplayName("assigns sequential EVT ids and stores the event")
        void assignsSequentialIds() throws IOException {
            EventService service = newService();

            Event first = service.createEvent("Java Conference", FUTURE, "Hall A", 50);
            Event second = service.createEvent("Agile Workshop", FUTURE.plusDays(1), "Hall B", 20);

            assertEquals("EVT-0001", first.id());
            assertEquals("EVT-0002", second.id());
            assertEquals(2, service.events().size());
            assertEquals(2, repository.saveCount());
        }

        @Test
        @DisplayName("trims surrounding whitespace from the name and venue")
        void trimsText() throws IOException {
            EventService service = newService();

            Event event = service.createEvent("  Java Conference  ", FUTURE, "  Hall A  ", 50);

            assertEquals("Java Conference", event.name());
            assertEquals("Hall A", event.venue());
        }

        @Test
        @DisplayName("rejects a blank name")
        void rejectsBlankName() throws IOException {
            EventService service = newService();

            EventServiceException error = assertThrows(EventServiceException.class,
                    () -> service.createEvent("   ", FUTURE, "Hall A", 50));

            assertTrue(error.getMessage().contains("Event name cannot be empty"));
            assertTrue(service.events().isEmpty());
        }

        @Test
        @DisplayName("rejects a blank venue")
        void rejectsBlankVenue() throws IOException {
            EventService service = newService();

            assertThrows(EventServiceException.class,
                    () -> service.createEvent("Java Conference", FUTURE, "", 50));
        }

        @Test
        @DisplayName("rejects a start date in the past")
        void rejectsPastStart() throws IOException {
            EventService service = newService();

            EventServiceException error = assertThrows(EventServiceException.class,
                    () -> service.createEvent("Java Conference", PAST, "Hall A", 50));

            assertTrue(error.getMessage().contains("must be in the future"));
        }

        @Test
        @DisplayName("rejects a capacity of zero or less")
        void rejectsNonPositiveCapacity() throws IOException {
            EventService service = newService();

            assertThrows(EventServiceException.class,
                    () -> service.createEvent("Java Conference", FUTURE, "Hall A", 0));
            assertThrows(EventServiceException.class,
                    () -> service.createEvent("Java Conference", FUTURE, "Hall A", -5));
        }
    }

    @Nested
    @DisplayName("Editing events (OPEN-10)")
    class EditingEvents {

        @Test
        @DisplayName("updates details while keeping the id and status")
        void updatesDetails() throws IOException {
            EventService service = newService();
            Event created = service.createEvent("Old name", FUTURE, "Hall A", 30);

            Event updated = service.editEvent(created.id(), "New name", FUTURE.plusDays(2), "Hall C");

            assertEquals(created.id(), updated.id());
            assertEquals("New name", updated.name());
            assertEquals("Hall C", updated.venue());
            assertEquals(EventStatus.ACTIVE, updated.status());
            assertEquals(1, service.events().size());
        }

        @Test
        @DisplayName("refuses to edit an event that has already started")
        void refusesPastEvent() throws IOException {
            EventService service = newServiceWith(new DataSnapshot(
                    List.of(stored("EVT-0001", PAST, 10)), List.of()));

            EventServiceException error = assertThrows(EventServiceException.class,
                    () -> service.editEvent("EVT-0001", "New name", FUTURE, "Hall C"));

            assertTrue(error.getMessage().contains("has passed"));
        }

        @Test
        @DisplayName("reports an unknown event id")
        void unknownEvent() throws IOException {
            EventService service = newService();

            EventServiceException error = assertThrows(EventServiceException.class,
                    () -> service.editEvent("EVT-9999", "Name", FUTURE, "Hall"));

            assertTrue(error.getMessage().contains("No event found"));
        }
    }

    @Nested
    @DisplayName("Managing capacity (OPEN-4)")
    class ManagingCapacity {

        @Test
        @DisplayName("allows raising capacity and lowering it to the registered count")
        void allowsValidCapacityChanges() throws IOException {
            EventService service = newService();
            Event event = service.createEvent("Workshop", FUTURE, "Hall A", 10);
            service.registerAttendee(event.id(), "Alice");
            service.registerAttendee(event.id(), "Bob");

            assertEquals(20, service.updateCapacity(event.id(), 20).capacity());
            assertEquals(2, service.updateCapacity(event.id(), 2).capacity());
        }

        @Test
        @DisplayName("rejects capacity below the number already registered")
        void rejectsCapacityBelowRegistered() throws IOException {
            EventService service = newService();
            Event event = service.createEvent("Workshop", FUTURE, "Hall A", 10);
            service.registerAttendee(event.id(), "Alice");
            service.registerAttendee(event.id(), "Bob");
            service.registerAttendee(event.id(), "Cara");

            EventServiceException error = assertThrows(EventServiceException.class,
                    () -> service.updateCapacity(event.id(), 2));

            assertTrue(error.getMessage().contains("cannot be lower than the 3 attendee"));
        }
    }

    @Nested
    @DisplayName("Cancelling and restoring events (OPEN-8)")
    class CancellingEvents {

        @Test
        @DisplayName("cancels then restores an event")
        void cancelThenRestore() throws IOException {
            EventService service = newService();
            Event event = service.createEvent("Workshop", FUTURE, "Hall A", 10);

            assertEquals(EventStatus.CANCELLED, service.cancelEvent(event.id()).status());
            assertTrue(service.findEvent(event.id()).orElseThrow().isCancelled());
            assertEquals(EventStatus.ACTIVE, service.restoreEvent(event.id()).status());
        }

        @Test
        @DisplayName("rejects cancelling twice and restoring an active event")
        void rejectsInvalidTransitions() throws IOException {
            EventService service = newService();
            Event event = service.createEvent("Workshop", FUTURE, "Hall A", 10);
            service.cancelEvent(event.id());

            assertThrows(EventServiceException.class, () -> service.cancelEvent(event.id()));

            service.restoreEvent(event.id());
            assertThrows(EventServiceException.class, () -> service.restoreEvent(event.id()));
        }
    }

    @Nested
    @DisplayName("Registering attendees (OPEN-3, OPEN-5, OPEN-6)")
    class Registrations {

        @Test
        @DisplayName("creates a unique REG reference and records the attendee")
        void registersAttendee() throws IOException {
            EventService service = newService();
            Event event = service.createEvent("Workshop", FUTURE, "Hall A", 2);

            Registration registration = service.registerAttendee(event.id(), "Alice");

            assertTrue(registration.reference().matches("REG-[A-HJ-NP-Z2-9]{6}"),
                    "unexpected reference format: " + registration.reference());
            assertEquals("Alice", registration.attendeeName());
            assertFalse(registration.attended());
            assertEquals(1, service.registeredCount(event));
            assertEquals(1, service.availablePlaces(event));
        }

        @Test
        @DisplayName("blocks registrations once capacity is reached")
        void blocksWhenFull() throws IOException {
            EventService service = newService();
            Event event = service.createEvent("Workshop", FUTURE, "Hall A", 2);
            service.registerAttendee(event.id(), "Alice");
            service.registerAttendee(event.id(), "Bob");

            EventServiceException error = assertThrows(EventServiceException.class,
                    () -> service.registerAttendee(event.id(), "Cara"));

            assertTrue(error.getMessage().contains("reached its capacity"));
            assertEquals(0, service.availablePlaces(event));
        }

        @Test
        @DisplayName("rejects registrations for a cancelled event")
        void rejectsCancelledEvent() throws IOException {
            EventService service = newService();
            Event event = service.createEvent("Workshop", FUTURE, "Hall A", 10);
            service.cancelEvent(event.id());

            EventServiceException error = assertThrows(EventServiceException.class,
                    () -> service.registerAttendee(event.id(), "Alice"));

            assertTrue(error.getMessage().contains("cancelled"));
        }

        @Test
        @DisplayName("rejects registrations for an event that already started")
        void rejectsPastEvent() throws IOException {
            EventService service = newServiceWith(new DataSnapshot(
                    List.of(stored("EVT-0001", PAST, 10)), List.of()));

            EventServiceException error = assertThrows(EventServiceException.class,
                    () -> service.registerAttendee("EVT-0001", "Alice"));

            assertTrue(error.getMessage().contains("already taken place"));
        }

        @Test
        @DisplayName("cancelling a registration frees the place")
        void cancelRegistrationFreesPlace() throws IOException {
            EventService service = newService();
            Event event = service.createEvent("Workshop", FUTURE, "Hall A", 1);
            Registration registration = service.registerAttendee(event.id(), "Alice");
            assertEquals(0, service.availablePlaces(event));

            service.cancelRegistration(event.id(), registration.reference());

            assertEquals(1, service.availablePlaces(event));
            assertTrue(service.findRegistration(event.id(), registration.reference()).isEmpty());
        }

        @Test
        @DisplayName("rejects an unknown registration reference")
        void rejectsUnknownReference() throws IOException {
            EventService service = newService();
            Event event = service.createEvent("Workshop", FUTURE, "Hall A", 5);

            EventServiceException error = assertThrows(EventServiceException.class,
                    () -> service.cancelRegistration(event.id(), "REG-ZZZZZZ"));

            assertTrue(error.getMessage().contains("No registration found"));
        }

        @Test
        @DisplayName("marks attendance once and stays idempotent")
        void marksAttendance() throws IOException {
            EventService service = newService();
            Event event = service.createEvent("Workshop", FUTURE, "Hall A", 5);
            Registration registration = service.registerAttendee(event.id(), "Alice");

            Registration first = service.markAttended(event.id(), registration.reference());
            Registration second = service.markAttended(event.id(), registration.reference());

            assertTrue(first.attended());
            assertTrue(second.attended());
            assertEquals(1, service.attendedCount(event));
            assertEquals(1, service.registeredCount(event));
        }
    }

    @Nested
    @DisplayName("Persistence integration (OPEN-9)")
    class Persistence {

        @Test
        @DisplayName("reloads previously saved data in a new service instance")
        void reloadsSavedData() throws IOException {
            EventService service = newService();
            Event event = service.createEvent("Workshop", FUTURE, "Hall A", 5);
            service.registerAttendee(event.id(), "Alice");

            EventService restarted = new EventService(repository, CLOCK);

            assertEquals(1, restarted.events().size());
            assertEquals(1, restarted.registrationsFor(event.id()).size());
            assertEquals("Workshop", restarted.findEvent(event.id()).orElseThrow().name());
        }

        @Test
        @DisplayName("keeps in-memory state unchanged when the repository rejects the write")
        void rollsBackWhenSaveFails() throws IOException {
            EventService service = newService();
            repository.failOnSave(true);

            EventServiceException error = assertThrows(EventServiceException.class,
                    () -> service.createEvent("Workshop", FUTURE, "Hall A", 5));

            assertTrue(error.getMessage().contains("Your change was not applied"));
            assertTrue(service.events().isEmpty(), "the failed event must not leak into memory");
        }
    }
}
