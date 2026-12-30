# Staff walkthrough

Use synthetic identities and the documented employee credentials. For an open visit to rehearse, use a seeded waiting record or register a new fictional patient. The demo dataset also includes one active inpatient admission for inspecting occupancy.

## Workspace

- Use **Ctrl+K** to find an allowed module or a patient by name or MRN.
- In **Patient directory**, click a row to open its chart. Open a second record to switch between tabs. Select **Memos** to leave a coordination note with its author and timestamp.
- Click the CareOS logo to return to Overview. Use the star button to pin a module. Open **Settings** for theme, motion, sidebar mode, password change or sign-out.
- Use the Overview date selector to change the window. Select a KPI or priority queue entry to drill down to visits.

## Outpatient encounter

1. Sign in as **receptionist**. Register, book a free half-hour slot and check in. Use priority 3 to bring your practice visit ahead of lower-priority fixtures. See **Open public queue display** for the anonymous screen.
2. Sign in as **nurse** and record the eight observations. Use plausible synthetic values such as 80 bpm, 120/80, 36.7 °C, 16 breaths/min, 98%, 60 kg and 165 cm.
3. Sign in as **doctor**, call next, review the clinical timeline and save fictional consultation findings. Select the lab panel, enable the simulated prescription and select two units of the demo medicine.
4. Sign in as **lab** and record a fictional result. Sign in as **pharmacist** and dispense. Review the reduction in inventory.
5. Sign in as **cashier**. Review the PHP 900.00 bill, record a simulated payment, and complete the visit. An unpaid balance or unfinished order blocks completion.
6. Sign in as **administrator** to review the audit log and updated dashboard.

## Inpatient and facilities

1. As **administrator**, open **Visits** and select a consulted or completed encounter. Choose **Admit patient** and select an available bed.
2. Open **Admissions** and optionally transfer the patient to another available bed. The old stay creates a room charge and a cleaning job.
3. As the assigned **doctor**, select the admission and **Prepare discharge**. Sign a fictional summary. Room rates are fixed per stay and charged in started 24-hour units with a minimum of one day for each stay. Charges freeze when the doctor prepares clearance.
4. As **cashier**, open the room statement and record simulated payment. Partial payments are supported. Complete the original outpatient encounter if it still has orders or balances.
5. As **administrator**, discharge the patient after clearance. Open **Hospital building**, select the room and the bed awaiting cleaning, and choose **Mark clean**. The bed becomes available again.

## Hospital building and staff tools

1. As **administrator**, open **Hospital operations → Hospital building**. The cutaway shows Floors 8 through 1 and Basement B1. Select any room to see its status and its individual beds. Use the floor selector to focus one level.
2. Turn on **Edit layout**. Drag a room onto a vacant block, click a vacant block to add a room, or use **Edit room** to set a different floor, size, type, department, or status. Use **Add bed** in the inspector for a newly configured ward. Occupancy and cleaning follow the inpatient workflow.
3. In **Patient directory**, open a fictional chart and use **Files → Upload patient file** with a synthetic document. Select it and choose **Save selected file as…** to export a copy.
4. In **Doctor directory**, select a physician and open their profile. A physician can edit their own professional details. An administrator can edit any active physician's professional details.
5. Click the chat icon and choose **New → Direct message** or **Group chat**. Select employees, send a fictional message, and sign in as a participant to check their unread count. **Monitor** is available to authorized moderators.

## Roles and permissions

To register a new employee from the login screen, choose **Request an employee account**. Submit the name, username, work email and password. An administrator can open the notification bell or **Administration → Registration requests**, select the request, set a department and role, and approve it. The employee can then sign in. The top-right account menu lets both users sign out directly.

Sign in as **administrator**. Open **Roles and permissions**, choose an employee, and open **Employee checklist**. Set or clear individual actions by scope and save. **Reset to role permissions** removes the employee's overrides. For a shared checklist, duplicate a baseline role, choose **Role checklist**, edit its checks, and assign the custom role. Service permissions take effect on the next operation. Employees can sign in again to refresh their menu.

## Add employee and inventory records

1. As **administrator**, open **Accounts**. Add the department if needed, then enter the employee's name, username, email, department and primary role. Set and confirm a password of at least 12 characters.
2. As **pharmacist** or **administrator**, select **Inventory → Add medicine or receive stock**. Choose an existing medicine or type a new name. Enter a batch number, expiration date, received units and price per unit in PHP.
3. To replenish a saved batch, select its row and **Receive selected batch**. The batch keeps its saved price and expiration. Its details show manual stock receipts. Select **Medicine image** to view, add, replace or remove the optional catalog image.
