# HCI principles

| Heuristic | Evidence |
|---|---|
| Visibility of status | Busy feedback, live stored counts, queue status, inpatient clearance and bed labels |
| Match with the real world | MRN, hospital departments, physician, admission and Philippine peso labels |
| User control | Cancel/reschedule scheduled encounters, collapse the rail, pin routes and retain multiple records |
| Consistency | Shared field, table, dialog and navigation styles across modules |
| Error prevention | Duplicate warnings, booking constraints, transfer denial, stock guards and confirmation for sensitive changes |
| Recognition | Text with symbols, breadcrumbs, protected search and contextual actions |
| Efficiency | Ctrl+K, recent modules, fixed-slot schedules and selected-visit drill-down |
| Minimalist design | Compact chart components, clear hierarchy, and visible routes with working destinations |
| Recovery | Specific errors, preserved input and transaction rollback |
| Help | Staff walkthrough, clear tooltip descriptions and system scope documentation |

Manual acceptance should ask unfamiliar users to book and reschedule, find a record by MRN, open two patient tabs, follow the outpatient and inpatient workflows, and identify a cleaning job. Include keyboard-only navigation, display scaling and screen-reader tests. The JavaFX smoke test and manual visual inspection provide initial evidence. Formal usability sessions and assistive technology validation remain open.
