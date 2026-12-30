# Permissions

An employee may hold multiple database roles. The permission editor shows assigned roles and all granted action and scope pairs. It supports assigning and revoking employee roles and duplicating a baseline role into a customizable role. Only the protected administrator role grants access administration. The baseline administrator cannot be assigned or removed through this screen.

| Default employee role | Active scopes and actions |
|---|---|
| Administrator | Hospital-wide administration, directory and encounter review, read-only billing and diagnostics, admissions, transfer, discharge and facilities |
| Receptionist | Hospital-wide directory, registration, booking, rescheduling/cancellation, check-in and public display |
| Doctor | Assigned encounter and clinical reads, own consultation queue/signing, assigned admissions and discharge preparation |
| Nurse | Assigned encounters, vital-sign recording, admission transfers, hospital-wide facilities view and cleaning |
| Laboratory technician | Encounters associated with lab orders, test worklist and result release |
| Pharmacist | Encounters with prescriptions, dispensing and hospital inventory read |
| Cashier | Hospital-wide encounter billing, simulated payment, completion and inpatient room clearance |

The effective grant is the union of assigned roles for that specific permission. A cashier role can permit billing for an encounter while another assigned-clinical role still restricts that encounter's clinical history. Each timeline query applies the clinical scope. Pending lab and pharmacy worklists stay linked to the originating visit. The public display selects queue number, department and status only.

Employee account and department creation require hospital-wide access administration. Medicine receiving requires hospital-wide `inventory.receive`. It is granted to administrators and pharmacists. Patient memo access requires both patient visibility and the `patient.memo` scope. Administrators and receptionists have hospital-wide memo access, while assignment limits doctors and nurses to their patients. Clinical and billing tabs use their own grants.

Implemented scopes are hospital, primary department, assignment, laboratory worklist and pharmacy worklist. The custom role editor checks valid action and scope combinations. Institution branch and ward scopes require location mappings and separate access-policy work. Workflow prerequisites such as a consultation before admission are checked independently of role membership.

Service calls reload the effective grants. The navigation reflects the permissions loaded at sign-in. Close or switch the session to refresh already displayed workspace content after changing its roles.
