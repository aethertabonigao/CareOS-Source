# CareOS 0.1 baseline assessment

The existing Java 21 project provides a working outpatient transaction chain from reception through nurse assessment, consultation, lab, pharmacy and simulated payment. It uses JDBC, SQLite foreign keys, unique booking and charge constraints, an off-thread executor, and salted password hashing. The distributions and source directory are present. The existing portable database was inspected read-only. SQLite quick check returned `ok`, the foreign key check had no rows, and the schema was version 1. It contains two fictional patients, two appointments, two invoices, eight accounts including one patient account, and no payments.

| Area | Findings before redesign | Implementation decision |
|---|---|---|
| Interface | Login and shell use a teal demo layout, large cards, flat navigation, a single content area and repeated presentation patterns. The palette only searches pages. The existing feature buttons examined route to handlers. | Build a dark-first shell, modular dashboard, shared controls and tabbed records. Route only to working destinations. |
| Architecture | CareView handles all layout and task orchestration. CareService combines many domains. Store centralizes JDBC mechanics. | Extract shell, design and command center modules first. Preserve transaction boundaries. |
| Authorization | Role is fixed on each account and used by the UI and services. Several query scopes are selected from role. | Add persistent many-to-many grants and use action-specific row scopes. Retire patient login while preserving historical IDs and audit FKs. |
| Database | Version marker exists without successive migrations. Patient ID is distinct from appointment ID. | Add transactional migrations and a unique MRN, preserve existing records, and use appointment IDs for existing outpatient encounters. |
| Performance | UI already performs SQL off the FX thread. Lists are capped; the old dashboard performs independent counts and table search is limited. | Query indexed, bounded dashboard and directory datasets. Keep JavaFX auto-virtualized tables. |
| Missing capabilities | No inpatient, floor plan, equipment, claims, workforce, reports, permission editor or centralized deployment. | Sequence these after the enterprise foundation and connected patient operations. |

The initial attachment contained the written brief. The dashboard image arrived separately during design and informed the final four-tile overview, narrow rail, paired charts and queue panel.
