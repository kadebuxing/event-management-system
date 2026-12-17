# Jira to Code Traceability

This document links each completed Jira item in the **Event Management and Staffing System** project to the Java implementation and the commits that introduced it. It supports the Phase 3 & 4 evidence for the individual screencast.

- Jira board: <https://1951783639.atlassian.net/jira/software/projects/OPEN/boards/34/backlog>
- Repository: <https://github.com/kadebuxing/event-management-system>
- Snapshot date: 17 December 2026
- Scope: all 12 items are implemented and marked **Done** in Jira.

## Status Summary

| Jira item | Summary | Points | Jira status | Implementation | Commits |
| --- | --- | ---: | --- | --- | --- |
| OPEN-1 | Create Event | 5 | Done | `EventService.createEvent`, `nextEventId`; menu 1 in `ConsoleApp` | `427b769`, `582c044` |
| OPEN-2 | List Events | 3 | Done | `EventService.events`, `findEvent`; menu 2 with filters in `ConsoleApp` | `427b769`, `582c044` |
| OPEN-3 | Register Attendee | 5 | Done | `EventService.registerAttendee`, `nextRegistrationReference`; menu 7 in `ConsoleApp` | `e6f3d9e`, `64b3b2f`, `582c044` |
| OPEN-4 | Manage Event Capacity | 3 | Done | `EventService.updateCapacity`, capacity check in `registerAttendee`; menu 6 | `427b769`, `64b3b2f`, `582c044` |
| OPEN-5 | Track Attendance | 2 | Done | `EventService.markAttended`, `attendedCount`; menu 9 | `64b3b2f`, `582c044` |
| OPEN-6 | Cancel Registration | 2 | Done | `EventService.cancelRegistration`; menu 8 | `64b3b2f`, `582c044` |
| OPEN-7 | Generate Reports | 5 | Done | `ReportService`, `EventReport`, `ReportOverview`; menu 10 with CSV export | `4efdbc3` |
| OPEN-8 | Cancel Event | 3 | Done | `EventService.cancelEvent`, `restoreEvent`; menu 5 | `427b769`, `582c044` |
| OPEN-9 | Data Persistence | 5 | Done | `FileEventRepository` atomic save, domain records; startup load in `Main` | `e6f3d9e`, `582c044` |
| OPEN-10 | Edit Event | 2 | Done | `EventService.editEvent`; menu 4 | `427b769`, `582c044` |
| OPEN-11 | Add JUnit regression suite | 5 | Done | JUnit 5 suite in `src/test/java`; `InMemoryEventRepository` test double | `3d4ca2b` |
| OPEN-12 | Add file locking for concurrent access | 3 | Done | `FileEventRepository` shared/exclusive `FileLock` on a `.lock` file with timeout | `4efdbc3` |

Total: **43 / 43 story points**, **12 / 12 items Done**.

## Selected Story: OPEN-3 Register Attendee

**User story:** As an Event Organiser, I want to be able to register people attending an event, so that I know how many are going.

### Acceptance criteria and evidence

| Acceptance criterion | Where it is implemented |
| --- | --- |
| The user must be given the option to add a registration to an event. | Menu item 7, `ConsoleApp.registerAttendeeFlow`, after selecting an active event. |
| Registration information must be easily available when looking at an event. | Menu 3, `ConsoleApp.showEventDetails`, lists registrations from `EventService.registrationsFor`. |
| The user must be shown how many people are currently registered. | `registerAttendeeFlow` prints registered/capacity before input; `EventService.registeredCount` is the single source. |
| The user must be notified when the venue capacity has been reached. | `EventService.registerAttendee` throws `EventServiceException` when `registered >= capacity`; the CLI prints the reason and returns to the menu. |
| A unique registration reference must be generated for each registered person. | `EventService.nextRegistrationReference` draws six characters from an unambiguous alphabet, retries on collision and returns `REG-XXXXXX`. |

### Code path

`ConsoleApp.registerAttendeeFlow` → `EventService.registerAttendee` → `registeredCount` and `nextRegistrationReference` → `new Registration(...)` → `commit(...)` → `FileEventRepository.save(...)`.

Related model and persistence: `Registration` record (reference, event ID, attendee name, timestamp, attended flag) and the `R|...` line in the single-file data format.

### Why this story was selected for the screencast

OPEN-3 is the central business flow: it is the point where an event, the capacity rule, a persistent registration and a unique reference meet. It depends on OPEN-9 (storage) and OPEN-1 (an event must exist), so it demonstrates the layered design end to end rather than an isolated screen.

## Testing (OPEN-11)

**User story:** As a developer, I want the business rules covered by JUnit tests, so
that regressions are caught automatically in CI.

### Test design

| Decision | Rationale |
| --- | --- |
| JUnit 5 + `maven-surefire-plugin` | The project already builds with Maven, so the suite runs with `./mvnw test` and no extra tooling. |
| Fixed `Clock` in every service test | "Future" and "past" are business rules, so the suite must not depend on the day it runs. A frozen clock makes the boundary cases reproducible. |
| `InMemoryEventRepository` test double | Service tests should not touch the file system. The double also records `save` calls, so tests can assert *that* persistence happened and how often. |
| Failure injection (`failOnSave`) | Proves the rollback rule: when the repository throws, the in-memory state must not contain the half-committed change. |
| Real file I/O only in `FileEventRepositoryTest` | The file format, escaping and atomic replace are the actual subject under test there, so `@TempDir` is used instead of a mock. |
| Equivalence classes and boundaries | Validation is tested with valid, blank, past, zero and negative inputs; capacity with below/equal/above the registered count. |

### Test inventory (42 tests)

| Class | Tests | Focus |
| --- | --- | --- |
| `EventServiceTest` | 22 | Validation, capacity limits, registration, attendance, cancellation, persistence reload, rollback |
| `FileEventRepositoryTest` | 10 | Round-trip, unicode and `|` escaping, malformed/duplicate/orphan records, comments, lock file and lock timeout, concurrent writers |
| `ReportServiceTest` | 5 | Aggregation, zero denominators, CSV quoting, CSV file writing |
| `EventTest` | 5 | Record invariants, immutability, `hasStarted` boundary |

### Acceptance criteria and evidence

| Acceptance criterion | Where it is implemented |
| --- | --- |
| Introduce JUnit 5 with a standard build. | `pom.xml` adds `junit-jupiter` 5.11.4 (test scope) and `maven-surefire-plugin`; the suite runs with `./mvnw test`. |
| Cover event creation, registration/capacity, cancellation, attendance and persistence. | `EventServiceTest` is grouped by story: `CreatingEvents` (OPEN-1), `EditingEvents` (OPEN-10), `ManagingCapacity` (OPEN-4), `CancellingEvents` (OPEN-8), `Registrations` (OPEN-3/5/6), `Persistence` (OPEN-9); `FileEventRepositoryTest` covers the file format and storage. |
| Run in GitHub Actions. | `.github/workflows/maven.yml` runs `./mvnw -B -ntp clean test` on every push and pull request (JDK 17, Temurin). |
| Keep current behaviour and messages unchanged. | The tests assert the existing messages (for example "reached its capacity", "must be in the future") and the full suite of 42 tests passes: `./mvnw test` — 42 tests, 0 failures, ~5 s including compilation. |

## Commit History

| Commit | Message | Purpose |
| --- | --- | --- |
| `8fd2b65` | `chore: scaffold Maven Java 17 project` | Maven wrapper, compiler target 17, ignore rules |
| `e6f3d9e` | `feat(OPEN-9): add domain model and atomic file persistence` | Records, repository contract, atomic file storage |
| `427b769` | `feat(OPEN-1/2/4/8/10): implement event lifecycle and capacity rules` | Create, list, edit, cancel/restore, capacity |
| `64b3b2f` | `feat(OPEN-3/5/6): implement attendee registration, attendance and cancellation` | Registration references, capacity blocking, attendance, cancellation |
| `582c044` | `feat: add console workflows and application entry point` | Menu, validation, tables, UTF-8 startup, data-file configuration |
| `fabe54b` | `docs: add README with setup and Jira progress` | Build/run instructions and Jira mapping |
| `3d4ca2b` | `test(OPEN-11): add JUnit 5 regression suite` | JUnit 5 setup, 34 tests, in-memory repository double, traceability update |
| `4efdbc3` | `feat(OPEN-7/OPEN-12): add report generation and file locking` | Report service with CSV export, menu 10, shared/exclusive file locking with timeout, 8 new tests |
| `7a26c5f` | `docs: correct commit hash for OPEN-7/OPEN-12 evidence` | Corrected the traceability references for the final increment |

The history is layered by responsibility and by Jira key, so the commits for OPEN-3 can be inspected independently of the UI work.

## Delivered Scope

All 12 items in the Jira backlog are implemented, so nothing is carried forward as
"deferred". Three items — OPEN-7, OPEN-11 and OPEN-12 — were completed as the final increment after Sprint 2 was closed:

| Jira item | What was added | Evidence |
| --- | --- | --- |
| OPEN-11 Add JUnit regression suite | JUnit 5 suite with fixed-clock service tests, an in-memory repository double and file-level tests; 42 tests in total. | `EventServiceTest`, `FileEventRepositoryTest`, `ReportServiceTest`, `EventTest` |
| OPEN-7 Generate Reports | `ReportService` builds an overview plus one row per event (capacity, registered, attended, available, fill % and attendance %), printed as a console table by menu 10 and exportable to CSV. | `ReportServiceTest`; manual run of menu 10 writes `reports/event-report.csv`. |
| OPEN-12 File locking | `FileEventRepository` takes an exclusive `FileLock` on a sibling `events.db.lock` for writes and a shared lock for reads, waiting at most 5 s before failing with a clear message. Locking a separate file keeps the atomic move of the data file safe. | `saveTimesOutWhileLocked`, `concurrentWritersStayConsistent`, `createsLockFile`. |

### Why file locking needed care

The data file is replaced on every save (write to a temp file, then atomic move). Locking
the data file itself would therefore be useless: the inode being locked is replaced. The
lock is taken on a stable sibling file instead, so two processes contend on the same
inode even though the data file is swapped underneath them.

## Reproducing the Evidence

```bash
./mvnw clean package
java -jar target/event-management-system-1.0.0.jar
```

Run the automated suite with `./mvnw test`.

Use menu 1 to create a future event, menu 7 to register an attendee, then menu 3 to view the registration. Restart the application to confirm the record is still present.
