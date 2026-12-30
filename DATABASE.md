# Database and ERD

The shared store is the private `careos_v06` PostgreSQL schema in Supabase. The Java service runs ordered migrations in a transaction during startup. PostgreSQL migration resources are in `src/main/resources/postgres`. The desktop has no database connection.

| Version | Changes |
|---|---|
| 1 | Patients, users, employees, appointments, queue, clinical, stock, outpatient billing and audit |
| 2 | Roles, permissions and employee memberships, unique computed MRN, query indexes, legacy patient sign-in disabled |
| 3 | Buildings, floors, rooms, beds, admissions, stays, room charges and payments, cleaning work and grants |
| 4 | Employee-owned workspace preferences |
| 5 | Scoped patient memos, stock receipts, persisted sidebar density and new permissions |
| 6 | Custom employee profiles, local staff messages, moderation history and chat grants |
| 7 | Employee registration requests and reviewer history, per-user notifications and chat read positions |
| 8 | STI Global Hospital branch and tower, room dimensions and status, patient file and medicine image BLOBs, physician details, access overrides, and chat channels, membership and unread tracking |

The MRN is derived from a stable patient ID and indexed uniquely. Appointments identify outpatient encounters. Admissions reference the originating encounter and patient. A partial unique index prevents a second active admission for a patient. Other partial unique indexes prevent two open stays for a bed or admission and duplicate open cleaning jobs. Occupied status comes from an open stay. A room stay snapshots its rate. All money is stored in integer centavos, converted to BigDecimal at calculation and display boundaries.

```mermaid
erDiagram
    users ||--o| employees : employee_profile
    employees ||--o{ user_roles : holds
    roles ||--o{ user_roles : assigned
    roles ||--o{ role_permissions : grants
    permissions ||--o{ role_permissions : defines
    employees ||--o{ employee_permission_overrides : overrides
    permissions ||--o{ employee_permission_overrides : limits
    employees ||--o| doctor_details : professional_profile
    patients ||--o{ appointments : outpatient_encounters
    patients ||--o{ patient_memos : coordination
    patients ||--o{ patient_files : attachments
    employees ||--o{ patient_files : uploads
    employees ||--o{ patient_memos : writes
    appointments ||--o| queues : checks_in
    appointments ||--o| consultations : signs
    appointments ||--o{ vital_signs : records
    appointments ||--o{ prescriptions : orders
    prescriptions ||--o| inventory_transactions : dispenses
    medicine_batches ||--o{ stock_receipts : receives
    medicines ||--o| medicine_images : illustration
    employees ||--o{ stock_receipts : records
    appointments ||--o{ laboratory_requests : orders
    laboratory_requests ||--o| laboratory_results : releases
    appointments ||--o| invoices : bills
    invoices ||--o{ invoice_items : itemizes
    invoices ||--o{ payments : settles
    patients ||--o{ admissions : admitted
    appointments ||--o| admissions : source
    hospital_branches ||--o{ buildings : operates
    buildings ||--o{ floors : contains
    floors ||--o{ rooms : contains
    rooms ||--o{ beds : contains
    beds ||--o{ room_stays : assigned
    admissions ||--o{ room_stays : stays
    room_stays ||--o| hospital_charges : posts
    room_stays ||--o| cleaning_jobs : triggers
    admissions ||--o{ hospital_payments : settles
    employees ||--o| workspace_preferences : owns
    chat_channels ||--o{ chat_members : participants
    employees ||--o{ chat_members : participates
    chat_channels ||--o{ staff_messages : contains
    chat_channels ||--o{ chat_channel_reads : tracks
    employees ||--o{ chat_channel_reads : reads
    users ||--o{ audit_logs : acts
```

Legacy user IDs and audit links are preserved. A legacy patient account has no employee profile, its active flag is disabled and authentication requires an employee join. Fresh databases seed only employee login identities and coherent synthetic operations. Existing databases receive required schema and facility master rows. Their patient journey records are preserved. The earlier proposal in `docs/planned-extension.sql` is historical design material and must not be applied.

Inpatient and outpatient charges have separate ledgers linked by the source visit. Clearance checks both ledgers through outpatient completion and outstanding room balance. Rooms moving between floors retain their primary keys. Bed stays retain their original bed IDs. Schema 8 copies the original message IDs into the General conversation and moves employee read positions with them. Only STI Global Hospital is configured.

