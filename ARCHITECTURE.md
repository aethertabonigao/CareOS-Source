# Architecture

CareOS runs as a modular Java desktop application with a Java service and Supabase PostgreSQL. The JavaFX app composes explicit dependencies, and the view dispatches database work to its executor. Authorization is independent of layout and runs in each protected service. Department worklists reference the same outpatient encounter. Admissions link to that encounter and its patient and add room stays, clearance and cleaning.

```mermaid
flowchart LR
    UI[JavaFX shell] --> View[Routes and views]
    View --> Access[Authentication and Access]
    View --> Dashboard[Dashboard and preferences]
    View --> Care[Outpatient service]
    View --> ADT[Inpatient service]
    View --> Admin[Access administration]
    Dashboard --> Access
    Care --> Access
    ADT --> Access
    Admin --> Access
    Access --> DB[(Supabase PostgreSQL)]
    Dashboard --> DB
    Care --> DB
    ADT --> DB
    Admin --> DB
```

`design` contains branding and navigation. `modules.dashboard`, `modules.administration` and `modules.inpatient` separate reusable screens or services by domain. `CareView` continues to coordinate the shared shell and legacy outpatient forms. `CareService` still owns the outpatient transaction chain. Splitting those two large classes by subdomain is the next structural refinement as workflows grow. `Store` wraps parameterized JDBC operations. `Database` owns connections, migrations and transaction rollback.

A JavaFX worker calls the Java service over HTTPS. The Java service applies access checks, handles passwords and queries PostgreSQL. Dashboard plots are drawn in JavaFX Canvas, native controls handle keyboard focus, and TableView virtualizes rows. The directory bounds results to 100 and the encounter and admission worklists to 250. Search query plans and pagination need further work for large installations.

CareOS 0.5 uses the local SQLite database for profiles, the staff room, per-user notification read state and employee registration requests. Public sign-up records a pending application. Only an administrator authorized to manage access can provision an account from it. Approval and check-in notifications are written in the same transaction as the originating action.

## Module dependency map

| Domain | Depends on | Produces |
|---|---|---|
| Identity and access | Employee and primary department | Sessions, scoped grants and audit events |
| Patient services | Patient identity and employee schedule | MRN, appointment, queue |
| Clinical | Assigned encounter | Signed consultation, vitals, prescription and lab request |
| Diagnostics and pharmacy | Clinical orders | Published results, stock movements, outpatient charges |
| Outpatient finance | Visit and order charges | Simulated receipts and encounter completion |
| Inpatient | Completed consultation, patient, provider, beds | Admission, stays, final room charges, clearance |
| Facilities | Released stays | Cleaning job and availability |
| Intelligence | Permission-scoped outpatient data | Operational charts and queue |
| Administration | Employees, grants, roles | Role membership, custom policies and audit |

## Technical decisions

The cloud build uses Java 21, JavaFX, Maven, Gson, PostgreSQL JDBC and JUnit. SQLite JDBC is test-scoped for legacy regression coverage. Native JavaFX CSS and Canvas meet the redesign needs without an additional widget library. AtlantaFX, ControlsFX, FormsFX and Ikonli are candidates only when existing components no longer suffice. PDFBox and ZXing are candidates for approved report and identification work. PostgreSQL, HikariCP and centralized migration tooling become relevant with a service-owned database. The PostgreSQL migrations retain the 0.6 tables, constraints and role model.

An encounter index and explicit organization keys can support future PostgreSQL work. The current application runs at one branch on a single desktop. Buildings and floors are modeled separately. Cross-branch grants, network clients and deployment isolation require further design and testing.

