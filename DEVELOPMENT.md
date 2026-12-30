# Development

## CareOS 0.6.1 Supabase integration

The Java service uses a bounded four-connection HikariCP pool for the Supabase Session pooler. PostgreSQL still verifies the server certificate and hostname. The service initializes the private search path when each physical connection opens, checks active accounts and permissions on their protected operations, and closes pooled connections on shutdown.

The desktop still uses the original 0.6 JavaFX views. Their data dependencies implement the interfaces in `com.careos.remote.Workspace`. `WorkspaceClient` sends bounded JSON requests for those named operations. `WorkspaceServer` maps only those interfaces to the original Java services, uses its own authenticated session identity, and calls PostgreSQL with prepared statements. File pickers read chosen bytes and write explicit exports on the workstation. Attachment and image persistence is in PostgreSQL.

Run `mvn verify` with Java 21. The original regression suite uses disposable SQLite fixtures under the test tree. The remote PostgreSQL test also runs when `CAREOS_TEST_POSTGRES_PORT` points to a disposable localhost PostgreSQL instance initialized with the `public.careos_cloud_staff` structure from the deployed `workspace.sql`. The test writes and compares fictional records and must use a fresh test database. See [Supabase setup](docs/SUPABASE.md) for launching the actual service and packaging the desktop for its URL.

## Earlier releases

## Dashboard and profile refresh (0.6.1)

Patient, pharmacy, and inventory lists share the same row-opening behavior. A single click selects the row, and a double-click or Enter opens the record. Hospital room tabs retain the branch and room IDs so Refresh reloads the correct bed roster. Startup runs a five-second JavaFX timeline when animations are enabled.

Migration V10 stores a cropped, normalized employee photo and a revision in PostgreSQL. The authenticated employee changes their own photo. A conversation loads photos only for authors whose messages the viewer can see. The chat client caches them by employee and revision so routine refreshes download only changed photos.

The Main Dashboard displays the workstation's local clock and date. The Help guide runs inside JavaFX. Motion follows each employee's workspace setting, with a local preference flag for the pre-sign-in screen. Prescription detail tabs check encounter access and show stock balances only when the employee also has inventory access. Batch tabs use the same medicine image as the prescription and keep receiving and image controls available to authorized staff.

## Workspace refresh (0.6.1)

Migration V9 adds chat replies, edit timestamps, reactions, attachments, per-conversation preferences, and employee notification sound settings. The chat service checks membership and message visibility for searches, replies, reactions, and file access. Editing additionally checks authorship. Moderation requires a separate permission. Attachments use the existing bounded file validation and travel through the authenticated workspace service.

The desktop polls the notification summary every two seconds and the open conversation every three seconds. Both run on a background executor. The workspace search combines page shortcuts with permission-filtered patient and doctor results. The sign-in backdrop can be paused, and chart and search transitions respect the reduced-motion setting.

## STI Global Hospital workspace (0.6)

Migration V8 creates the branch selector's hospital table and preserves room and bed IDs while assigning the facility layout to a nine-level tower. `HospitalLayout` validates room coordinates, overlap, and active stays in SQL transactions. Inpatient admissions separately enforce assignability and the room's operational status.

Patient files and medicine images use bounded local BLOBs. The service checks scope before exposing attachment metadata or bytes. Direct and group messages, membership, moderation and read markers are stored in SQLite. Employee checklists layer explicit allow or deny entries over inherited role scopes.

## Local account workflow (0.5)

Version 7 introduces pending registration and notification tables. Account creation and approval share a single provisioning path. Approval, the administrator audit entry and the applicant's notification are atomic. The app uses a local chat service and no longer contains Firebase client code, keys, or runtime dependencies. Existing local chat and business data remain intact.

## Workspace and Firebase (0.4)

The shell now keeps an Overview tab beside the current module and record tabs. The dashboard uses selectable plot dates and department keys to open scoped worklists. The launch sequence runs while the local store initializes and can be skipped. The profile editor and local chat use migration version 6. The Firestore adapter uses Java HTTPS and Gson for request and response JSON. With no authenticated Firebase session, CareOS uses only its local database and staff room. Operational database replication across clients is outside this release.

## Workspace and data entry update (0.3)

The sidebar now has a persistent logo home control, uniform line icons, consolidated groups and employee-specific compact mode. Patient charts gather permitted data by subject and store coordination memos separately from signed clinical records. Database writes for account registration, departments and inventory receiving run through authorized services. A receipt and stock update commit together. The v5 migration is additive and keeps existing records intact.

## Enterprise release

The redesign starts from the existing source project and keeps clinical and financial relationships. The pre-change assessment and read-only database inspection are in [docs/BASELINE_ASSESSMENT.md](docs/BASELINE_ASSESSMENT.md). The supplied [enterprise brief](ENTERPRISE_SPECIFICATION.txt) was reviewed as a 57-section roadmap. The separate dashboard image arrived during development and informed the final design.

Major changes are the extracted command center, permissions, inpatient and shared design components, plus four ordered database versions. The access editor protects baseline grants and preserves audit history. The dashboard transforms bounded SQL results into native JavaFX plots. The inpatient service applies capacity, transfer, price, discharge and bed cleaning rules within transactions. SQLite dates use local civil time for appointments and UTC instants for inpatient events.

Testing uses Temurin JDK 21 and Maven 3.9.11 on Windows. See [TESTING.md](TESTING.md) for verified checks and [TASKS.md](TASKS.md) for scope remaining. The project uses its existing pinned dependencies and introduced no third-party runtime libraries for this release.

The Windows bundle includes a portable app image. Its database is separate from the previous distribution. Source, screenshots and validation reports can be inspected without running that package. The fictional balances and medicine catalog are for software demonstration. There are no clinical inference engines or real payments.

For future work, keep policy out of JavaFX screen checks, use bound query parameters for input and join through patient and encounter keys. Add a numbered migration when the schema changes. Keep business operations and audit events transactional. Keep fixture expansion opt-in for empty datasets and preserve existing records. Rebuild and reopen a copy of a legacy database before distributing schema changes.


