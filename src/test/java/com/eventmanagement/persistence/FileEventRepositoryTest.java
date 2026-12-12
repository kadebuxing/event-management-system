package com.eventmanagement.persistence;

import com.eventmanagement.domain.Event;
import com.eventmanagement.domain.EventStatus;
import com.eventmanagement.domain.Registration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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

    @Test
    @DisplayName("creates a sibling lock file next to the data file")
    void createsLockFile(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("data.txt");
        FileEventRepository repository = new FileEventRepository(file);

        repository.save(new DataSnapshot(List.of(), List.of()));

        assertEquals(dir.resolve("data.txt.lock").toAbsolutePath().normalize(), repository.lockFile());
        assertTrue(Files.exists(repository.lockFile()), "the lock file should exist after a save");
    }

    @Test
    @DisplayName("a writer times out instead of hanging while another process holds the lock")
    void saveTimesOutWhileLocked(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("data.txt");
        FileEventRepository repository = new FileEventRepository(file, Duration.ofMillis(200));

        try (FileChannel channel = FileChannel.open(repository.lockFile(),
                StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE);
             FileLock held = channel.lock()) {

            IOException error = assertThrows(IOException.class,
                    () -> repository.save(new DataSnapshot(List.of(), List.of())));

            assertTrue(error.getMessage().contains("Timed out"), error.getMessage());
            assertFalse(Files.exists(file), "the data file must not be touched while the lock is held");
        }

        // Once the lock is released the same repository can save again.
        repository.save(new DataSnapshot(
                List.of(new Event("EVT-0001", "After lock", START, "Hall A", 5, EventStatus.ACTIVE)),
                List.of()));
        assertEquals(1, repository.load().events().size());
    }

    @Test
    @DisplayName("concurrent writers never produce a corrupt data file")
    void concurrentWritersStayConsistent(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("data.txt");
        FileEventRepository first = new FileEventRepository(file, Duration.ofSeconds(10));
        FileEventRepository second = new FileEventRepository(file, Duration.ofSeconds(10));
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (FileEventRepository repository : List.of(first, second)) {
                pool.submit(() -> {
                    start.await();
                    for (int index = 0; index < 10; index++) {
                        repository.save(new DataSnapshot(
                                List.of(new Event("EVT-0001", "Concurrent " + index,
                                        START, "Hall A", 5, EventStatus.ACTIVE)),
                                List.of()));
                    }
                    return null;
                });
            }
            start.countDown();
            pool.shutdown();
            assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS), "writers should finish");
        } finally {
            pool.shutdownNow();
        }

        DataSnapshot snapshot = first.load();
        assertEquals(1, snapshot.events().size());
        assertTrue(snapshot.events().get(0).name().startsWith("Concurrent "));
    }
}
