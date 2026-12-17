# Event Management System

A Java 17 console application for organising events: create and edit events, manage
capacity, register attendees, track attendance and cancel registrations. All data is
persisted to a local file with an atomic write, so a crash during a save never leaves
a half-written data file behind.

Built as the individual project for **Agile Software Design 3** (Phases 3 & 4:
Testing & Quality, Finalisation & Delivery).

## Features

| Capability | Class | Jira |
| --- | --- | --- |
| Create an event | `EventService.createEvent` | OPEN-1 |
| List and inspect events | `EventService.events`, `ConsoleApp` | OPEN-2 |
| Register an attendee with a unique reference | `EventService.registerAttendee` | OPEN-3 |
| Manage capacity (never below registered count) | `EventService.updateCapacity` | OPEN-4 |
| Track attendance | `EventService.markAttended` | OPEN-5 |
| Cancel a registration | `EventService.cancelRegistration` | OPEN-6 |
| Cancel / restore an event | `EventService.cancelEvent`, `restoreEvent` | OPEN-8 |
| Atomic file persistence | `FileEventRepository` | OPEN-9 |
| Edit an event | `EventService.editEvent` | OPEN-10 |
| JUnit 5 regression suite | `src/test/java` | OPEN-11 |
| Generate reports (console table + CSV export) | `ReportService`, menu 10 | OPEN-7 |
| File locking for concurrent access | `FileEventRepository` (shared/exclusive `FileLock`) | OPEN-12 |

## Build

Git Bash:

```bash
./mvnw clean package
```

Windows:

```bat
mvnw.cmd clean package
```

## Test

```bash
./mvnw test          # or: mvnw.cmd test
```

The suite has **42 tests** and runs in a few seconds against a fixed clock, so it is
deterministic and independent of the machine's date.

| Test class | Tests | Covers |
| --- | --- | --- |
| `EventServiceTest` | 22 | Business rules: validation, capacity limits, registration, attendance, cancellation, rollback when persistence fails |
| `FileEventRepositoryTest` | 10 | File format round-trip, unicode and `|` escaping, corrupt/duplicate/orphan records, atomic replace, lock file, lock timeout, concurrent writers |
| `ReportServiceTest` | 5 | Report aggregation, zero denominators, CSV quoting, CSV file writing |
| `EventTest` | 5 | Domain invariants: positive capacity, immutability of records, `hasStarted` boundary |

`InMemoryEventRepository` (in `src/test/java/com/eventmanagement/support`) is a test
double that records writes and can simulate a disk failure, which is how the
"state is not mutated when the save fails" rule is verified.

## Continuous integration

GitHub Actions runs the full test suite on every push and pull request to `main`:
[`.github/workflows/maven.yml`](.github/workflows/maven.yml) checks out the
repository, sets up JDK 17 (Temurin) and runs `./mvnw -B clean test`. A green run
means all 42 tests pass on a clean checkout.

## Run

```bash
java -jar target/event-management-system-1.0.0.jar
```

The data file is `data/events.db` by default; override it with `-Devent.data.file=<path>`.

## Project evidence

- Jira board: <https://1951783639.atlassian.net/jira/software/projects/OPEN/boards/34/backlog>
- Jira-to-code traceability (acceptance criteria, commits, deferred items):
  [`docs/jira-traceability.md`](docs/jira-traceability.md)

## How to reproduce the selected story (OPEN-3)

1. Menu **1** — create a future event with a capacity of 2.
2. Menu **7** — register two attendees; note the `REG-XXXXXX` references.
3. Menu **7** again — the third attempt is blocked with the capacity message.
4. Menu **8** — cancel one registration; a place becomes available again.
5. Menu **10** — generate the report and export it to CSV.
6. Restart the application and use menu **3** — the registrations are still present.

## Concurrency

All reads and writes go through an OS file lock on `data/events.db.lock`:

- writers take an **exclusive** lock, readers a **shared** lock;
- a writer waits at most 5 seconds, then fails with
  `Timed out … Another process is still working on the data.`
- the lock is taken on a separate file because the data file is replaced by an atomic
  move on every save, which would detach a lock taken on the data file itself.
