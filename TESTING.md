# CareOS verification

The desktop test checks the sign-in card shadows and opens a doctor profile from the directory and workspace search. It verifies that editing and refreshing retain the same tab.

The desktop smoke test checks that single-click retains the active tab, double-click opens patient and medicine records, and room details open and refresh inside a tab. It also checks the opening animation timing and the position and action of the sign-in Help button.

## Main Dashboard and profile refresh

The JavaFX smoke test opens Help before and after sign-in, checks the dashboard clock and animation setting, renders a stored avatar in chat, and opens pharmacy and inventory detail tabs from their rows. The PostgreSQL integration test verifies the medicine image and dispensing record, private-channel access to avatars, and photo removal. A Windows startup test verifies that the animation setting survives a restart.

## Workspace refresh for 0.6.1

The Windows JavaFX smoke test checks the sign-in motion control, keyboard search opening a patient chart, department chart drill-down, a new notification banner, sending and switching conversations, and the room detail roster. The two-client PostgreSQL test checks reply and file persistence, removal of hidden quotes, reactions, pin and mute preferences, and access checks for private conversations, message edits, and downloads.

## Supabase integration tests for 0.6.1

The original 0.6 regression tests use disposable local fixtures. A separate Java service test uses an isolated PostgreSQL instance and two independent client sessions. It covers registration through simulated outpatient payment, patient memos, attachment permissions and export, floor editing, private chat, employee approval, permission overrides, inventory, and recovery after restarting the service.

The Supabase account handoff can also be tested with a real demo account while workflow writes stay in the isolated PostgreSQL database. The live project needs the CareOS service to be started with its database connection before the complete live workspace can be verified.

The linked demo import was tested twice in isolated PostgreSQL. It retained a preexisting patient and created one set of demo records. The live import was also run twice, then checked using CareOS’s normal role-scoped requests.

## Original 0.6 baseline

CareOS 0.6 passed `mvn verify` on Windows x64 with Temurin JDK 21.0.13.1+2 and Maven 3.9.11. **40 tests passed** with zero failures, errors, or skips.

| Check | Evidence |
|---|---|
| Foundation and patient workflows | Authorization, outpatient, inpatient, inventory, and employee workflow tests passed |
| Registration and notifications | Pending access is blocked, administrators can review requests, and approved employees can sign in with the submitted password. Tests cover recipient-specific notifications and chat read state |
| Building | Eight floors and the basement, persisted room move and resize, collision rejection, bed creation, maintenance and occupied-room restrictions |
| JavaFX | Nine-level cutaway and room inspector, edit-mode controls, real permission checklist save, doctor directory, chart attachment tab, conversation switching, registration, sign-out, and all seven demo roles |
| Files and profiles | Attachment export matches the original bytes and rejects mismatched patients, images are optional and scoped, and authorized physician profile edits persist |
| Chat and permissions | Direct and group membership, unread isolation, moderation, role inheritance, employee-level overrides and administrator protection |
| Upgrade | A copy of the version 0.5 database upgraded from schema 7 to 8. It retained 12 patients, 46 appointments, 46 invoices, 27 payments, 14 beds, one admission, its stay, and the test chat message and read position. SQLite integrity and foreign key checks passed |

Actual JavaFX screenshots show the [building](docs/screenshots/careos-06-building.png), [permissions](docs/screenshots/careos-06-permissions.png), [patient files](docs/screenshots/careos-06-patient-files.png), and [chat](docs/screenshots/careos-06-chat.png). See [verification](verification) for the test reports.

