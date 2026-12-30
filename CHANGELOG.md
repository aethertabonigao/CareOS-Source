# Release notes

## 0.6.1

- Added shadow to the sign-in cards and moved doctor profiles and their editor into workspace tabs.

- Single-click selects table rows and hospital rooms. Double-click opens their detail tabs. Added a five-second opening sequence and a compact sign-in Help button.

- Added Main Dashboard with a live clock, in-app Help, and a new animated sign-in background controlled from Settings.
- Added profile photos in chat and detailed medicine tabs for Pharmacy and Inventory.
- Refreshed the workspace with floating search, animated sign-in, readable dashboard charts, and a bed roster for each hospital room.
- Added notification banners and an optional chime. Staff chat gained replies, edits, reactions, files, search, pinning, and muting.
- Added first-use Supabase database setup to the staff sign-in screen. CareOS.exe starts its bundled service in the background and remembers the password using Windows encryption.

- Reused verified Supabase database connections, shortened the startup animation, and let the dashboard load before the first notification refresh.
- Added a transactional, repeatable import of linked fictional patients, doctors, appointments, lab results, pharmacy stock, payments, admissions, chart files, and staff messages.
- Ported the original 0.6 workspace to Supabase PostgreSQL behind a Java service.
- Kept the standard sign-in screen and linked the existing Supabase Auth demo accounts.
- Retained the hospital map, clinical workflows, chat, files, medicine images, permission checklists, and employee approvals.


## 0.6.0

- Added the STI Global Hospital cutaway with eight floors, one basement, room and bed editing, and an active room inspector.
- Added scoped patient attachments, optional medicine images, and professional physician profiles.
- Added employee and custom-role permission checklists.
- Added local group and direct messages, membership, and per-conversation unread counts. The original staff chat appears in **General**.

## 0.5.0

- Returned staff chat to local SQLite storage and removed the Firebase connector and settings.
- Added employee registration from the sign-in screen with an administrator approval queue.
- Added a notification bell, local inbox, and unread chat tracking.
- Moved Sign out to the top-right account menu, kept the sidebar toggle in its header across layouts, and centered startup branding and line icons.

## 0.4.0

- Added a persistent Overview tab, high-contrast workspace tabs, open-tab picker, action menu and refresh command.
- Added interactive plot selection, series toggles, day and department drill-down, and animated dashboard loading.
- Added a skippable branded launch, employee profiles and a monitored staff chat dock.
- Integrated Firebase-authenticated shared chat and encrypted database backups, with project rules and setup instructions. SQLite remains the live record store.

## 0.3.0

- Rebuilt the sidebar with line icons, simpler groups, a clickable CareOS logo, compact mode and Settings.
- Added patient chart tabs, author-stamped staff memos and table row inspectors.
- Added employee account registration and department entry for administrators. Employees can change their own password.
- Added medicine catalog entry, stock receipts and batch replenishment. Clinicians can select a catalog medicine for simulated prescriptions.
- Added version 5 migration for memos, stock receipts and saved sidebar mode.

## 0.2.0

- Introduced the dark-first enterprise workspace, original CareOS logo and Windows icon, command center, grouped routes, patient tabs, palette and saved preferences.
- Replaced single-role authorization with database-backed employee roles and per-action scopes. Added an administrator editor and retired legacy patient sign-in.
- Added automatic migrations from v1, an indexed MRN, date-filtered operational charts and a privacy-safe public queue.
- Preserved the outpatient journey and added conflict-checked rescheduling.
- Added actual facility records and operating workflows for admission, bed transfer, room charges, discharge clearance and cleaning. The floor plan reflects current bed assignments.
- Updated the demo fixtures, source handoff, documentation and portable Windows build.

## 0.1.0

Initial outpatient foundation with registration, appointment, queue, clinical, laboratory, pharmacy, billing and payment workflows.



