# Enterprise roadmap

## Supabase integration (0.6.1)

- [x] Reuse the original 0.6 workflows through a Java service that stores data in Supabase PostgreSQL.
- [x] Link existing Supabase Auth demo accounts to the original staff roles.
- [x] Start the service against the live Supabase project and verify the existing administrator login on Windows.
- [x] Reduce workstation loading time by pooling Supabase connections and reducing dashboard queries.
- [x] Import and verify the linked fictional demo dataset in the live CareOS workspace.
- [ ] Configure a shared HTTPS service address for multiple computers.
- [ ] Migrate historical datasets if needed.

## STI Global Hospital workspace (0.6)

- [x] Render eight floors and one basement with room blocks, bed states, and an administrator editor.
- [x] Store scoped patient files and optional medicine images locally.
- [x] Add a doctor directory and editable professional profiles.
- [x] Add employee and custom-role checklists with audited saves.
- [x] Add local staff channels, direct messages and invite-only group chats.
- [ ] Add branch provisioning and branch-scoped clinical work when a second branch is introduced.

## Workspace refresh (0.6.1)

- [x] Add a floating keyboard-driven search for navigation and available records.
- [x] Improve chart legibility and add optional motion to sign-in.
- [x] Open a room detail view with bed statuses and rates from the hospital map.
- [x] Add background notification checks, unread counts, banners, and an optional chime.
- [x] Extend chat with replies, edits, reactions, files, history search, and conversation preferences.
- [x] Rename Main Dashboard and add a live clock, in-app Help, and a sign-in animation preference.
- [x] Add employee photos to profile settings and chat.
- [x] Open pharmacy prescriptions and inventory batches in detailed medicine tabs.
- [x] Separate selection and opening for rows and rooms, move sign-in Help to the corner, and stage the five-second opening animation.

## Earlier milestones

CareOS 0.5 uses local staff chat and adds a notification inbox and administrator-approved employee requests. The navigation toggle stays in the sidebar header. Live multi-workstation record synchronization remains outside the current release.

CareOS 0.3 adds employee and department registration, password changes, inventory receiving, patient charts and staff memos. The table below records the earlier 0.2 milestone. Remaining work in those areas includes account recovery and deactivation, stock transfers and returns, and clinical amendments.

The delivered release completes the core redesign and continues into the connected patient and inpatient workflows. Priorities below follow the 57-section enterprise brief.

| Priority and brief sections | Implemented in 0.2 | Remaining |
|---|---|---|
| 0 · identity, visual system, shell, dashboard (§1–8, 43–47, 53, 57) | Logo variants, dark-first shell, responsive cards and charts, grouped routes, patient tabs, pins, recents, theme and motion preferences, scoped dashboard, command search for routes and patients | Notifications, task counters, pinned dashboard widgets, richer chart drill-down, record split views, persistent filters, wider global search, print branding, usability validation |
| 0 · accounts, security, schema (§37–42, 48, 50–52) | Employee-only sessions, database roles, custom grants, action scopes, migration and audit, directories and bounded background reads | Employee enrollment, password change/reset, branch/ward scopes, database backup and restore UI, expanded audit, deployment hardening, true pagination, centralized data server |
| 1 · patient administration and care (§9–12, 15–16, 20–21, 24–25) | Unique indexed MRN, search and encounter tabs, booking/rescheduling, priority and public queue, vital signs, consultation, clinical timeline, lab release, pharmacy, dispensing and stock ledger | Demographic editing and merge approvals, attachments, QR, structured clinical amendments, calendar/rosters, departmental queue transfer and recall, generalized order state machine, laboratory verification, medication administration, inventory receiving and returns |
| 2 · hospital operations (§13–14, 17–19, 22–23, 27–29) | Admission from a consulted visit, room stays, transfers, signed discharge summary, clearance and cleaning, floor map with two buildings and three floors | Admission requests and approval chains, active inpatient chart, time-based bed refresh, emergency, ICU, operating rooms, radiology, blood bank, assets, transport, maintenance and housekeeper assignment |
| 3 · finance and organization (§26, 30–34) | Patient billing, partial simulated collections, separate room-charge ledger and receipts, employee directory, role editor | Procurement, warehouse and supplier workflows, claims/insurance/PhilHealth administrative records, GL/accounting, refunds and reversals, payroll/attendance, tasks/approval engine |
| 4 · analytics and expansion (§35–36, 40, 49, 54–56) | Date windows, appointment chart, activity chart, department breakdown, operational queue, ERD and traceable interconnections | Broader analytics, exports and print, report builder, multi-branch and PostgreSQL deployment, clinical and financial governance validation |

## Next development sequence

1. Complete editable patient demographics, encounter pagination, clinical amendments, account deactivation and recovery, and safe backup/restore.
2. Add a shared order model with a release workflow and role tests. Migrate lab and pharmacy to it before adding radiology.
3. Expand inpatient documentation and discharge checks. Add notification ownership and housekeeping assignments before emergency and ICU.
4. Add procurement/asset ledgers and workforce scheduling before broader finance and report export.
5. Validate installation and migration with richer fixtures, conduct user acceptance, then design centralized service boundaries and PostgreSQL support.

See [ARCHITECTURE.md](ARCHITECTURE.md), [DATABASE.md](DATABASE.md), and [docs/DEMO.md](docs/DEMO.md) for design and user-facing workflows.
