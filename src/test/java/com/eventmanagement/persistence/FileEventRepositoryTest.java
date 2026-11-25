package com.eventmanagement.persistence;

import com.eventmanagement.domain.Event;
import com.eventmanagement.domain.EventStatus;
import com.eventmanagement.domain.Registration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression suite for the file format and the atomic-save behaviour of OPEN-9.
 */
@DisplayName("FileEventRepository")
class FileEventRepositoryTest {

    private static final LocalDateTime START = LocalDateTime.of(2026, 3, 10, 18, 0);

    @Test
    @DisplayName("returns an empty snapshot when the data file does not exist")
    void missingFileIsEmpty(@TempDir Path dir) throws IOException {
        FileEventRepository repository = new FileEventRepository(dir.resolve("data.txt"));

        DataSnapshot snapshot = repository.load();

        assertTrue(snapshot.events().isEmpty());
        assertTrue(snapshot.registrations().isEmpty());
    }

    @Test
    @DisplayName("round-trips events and registrations, including unicode and separators")
    void roundTrip(@TempDir Path dir) throws IOException {
        FileEventRepository repository = new FileEventRepository(dir.resolve("nested/data.txt"));
        Event event = new Event("EVT-0001", "Java & Agile | Night", START, "礼堂 A", 42, EventStatus.ACTIVE);
        Registration registration = new Registration(
                "REG-XY7K2M", "EVT-0001", "Zoë O'Brien", START.minusDays(3), true);

        repository.save(new DataSnapshot(List.of(event), List.of(registration)));
        DataSnapshot loaded = repository.load();

        assertEquals(1, loaded.events().size());
        assertEquals(event, loaded.events().get(0));
        assertEquals(registration, loaded.registrations().get(0));
        assertTrue(Files.exists(repository.dataFile()), "nested parent directories are created");
    }

    @Test
    @DisplayName("a second save replaces the previous content completely")
    void secondSaveReplacesContent(@TempDir Path dir) throws IOException {
        FileEventRepository repository = new FileEventRepository(dir.resolve("data.txt"));
        repository.save(new DataSnapshot(
                List.of(new Event("EVT-0001", "First", START, "Hall A", 10, EventStatus.ACTIVE)),
                List.of()));

        repository.save(new DataSnapshot(
                List.of(new Event("EVT-0009", "Second", START, "Hall B", 5, EventStatus.CANCELLED)),
                List.of()));

        DataSnapshot loaded = repository.load();
        assertEquals(1, loaded.events().size());
        assertEquals("EVT-0009", loaded.events().get(0).id());
        assertEquals(EventStatus.CANCELLED, loaded.events().get(0).status());
    }

    @Test
    @DisplayName("rejects a record with the wrong number of fields and reports the line")
    void rejectsMalformedRecord(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("data.txt");
        Files.writeString(file, "# header\nE|EVT-0001|only-three-fields", StandardCharsets.UTF_8);
        FileEventRepository repository = new FileEventRepository(file);

        IOException error = assertThrows(IOException.class, repository::load);

        assertTrue(error.getMessage().contains("line 2"), error.getMessage());
    }

    @Test
    @DisplayName("rejects duplicate event ids")
    void rejectsDuplicateEventId(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("data.txt");
        String line = "E|EVT-0001|Event|2026-03-10T18:00|Hall|10|ACTIVE";
        Files.writeString(file, line + "\n" + line + "\n", StandardCharsets.UTF_8);

        IOException error = assertThrows(IOException.class,
                () -> new FileEventRepository(file).load());

        assertTrue(error.getMessage().contains("duplicate event ID"), error.getMessage());
    }

    @Test
    @DisplayName("rejects a registration that points at an unknown event")
    void rejectsOrphanRegistration(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("data.txt");
        Files.writeString(file,
                "E|EVT-0001|Event|2026-03-10T18:00|Hall|10|ACTIVE\n"
                        + "R|REG-ABCDEF|EVT-9999|Alice|2026-03-01T10:00|false\n",
                StandardCharsets.UTF_8);

        IOException error = assertThrows(IOException.class,
                () -> new FileEventRepository(file).load());

        assertTrue(error.getMessage().contains("unknown event EVT-9999"), error.getMessage());
    }

    @Test
    @DisplayName("ignores blank lines and comments")
    void ignoresCommentsAndBlankLines(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("data.txt");
        Files.writeString(file,
                "# event-management data v1\n\nE|EVT-0001|Event|2026-03-10T18:00|Hall|10|ACTIVE\n\n",
                StandardCharsets.UTF_8);

        DataSnapshot snapshot = new FileEventRepository(file).load();

        assertEquals(1, snapshot.events().size());
    }
}
