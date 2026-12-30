# OOP concepts and UML

```mermaid
classDiagram
    Person <|-- Patient
    Person <|-- Employee
    Employee <|-- Doctor
    Schedulable <|.. Doctor
    Prescribable <|.. Doctor
    Billable <|.. Consultation
    Billable <|.. Medicine
    Billable <|.. Laboratory
    Billable <|.. Room
    AuthenticationService --> Session : issues
    AuthenticationService --> Access : loads
    Access --> Permission : evaluates
    CareService --> Access : checks
    DashboardService --> Access : checks
    InpatientService --> Access : checks
    InpatientService --> Room : calculates
    CareView --> WorkspaceNav : composes
    CareView --> DashboardView : composes
    CareView --> FloorPlanView : composes
```

- **Encapsulation and constructor chaining.** Patient and Doctor initialize identity through Person. Session identity is immutable and issued through AuthenticationService.
- **Abstraction, inheritance and overriding.** Patient overrides display identity, while Doctor specializes the Employee role label and provider capabilities. Accounts compose multiple responsibilities through persisted grants.
- **Interfaces and polymorphism.** Consultation, medicine, laboratory and room policies implement Billable and calculate different charges through the same contract.
- **Overloading.** CareService supports patient search with a default or explicit limit. Database supports initialization with optional operational fixtures.
- **Collections and generics.** PriorityQueue orders staff-assigned arrivals. EnumMap aggregates action grants. Generic database work functions and typed dashboard and admission records pass data through service boundaries.
- **Events, threads and exceptions.** JavaFX handlers coordinate user actions. An executor does I/O and returns UI updates to the FX thread. CareException translates workflow failures into actionable feedback. Transactions roll back when a dependent step fails.
