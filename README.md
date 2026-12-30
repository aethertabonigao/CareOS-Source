# CareOS — Enterprise Hospital Information System

**One system. Every department.**

CareOS 0.6.1 keeps the original 0.6 Java 21 desktop application for the fictional STI Global Hospital. It includes an interactive building view, patient attachments, medicine images, physician profiles, permission checklists, staff conversations, and outpatient and inpatient workflows. Application data is stored in Supabase PostgreSQL. See [TASKS.md](TASKS.md) for the enterprise roadmap.

## Run on Windows

Extract the entire ZIP and open **CareOS.exe**. Enter your staff sign-in details and, on first use, the **Database password** shown below them. CareOS starts its bundled Java service in the background and Windows remembers the database password after a successful connection. Data is shared in Supabase. See the [Supabase setup guide](docs/SUPABASE.md).

| Employee account | Default work |
|---|---|
| `administrator` | Hospital overview, access editor, workforce, finance review, admissions and beds |
| `receptionist` | Patient directory, registration, booking, rescheduling and queue |
| `nurse` | Assigned visits, observations, transfers and cleaning |
| `doctor` | Assigned encounters, consultation, orders and discharge summary |
| `lab` | Laboratory worklist and release |
| `pharmacist` | Prescription worklist, dispensing and inventory |
| `cashier` | Itemized billing, simulated payment, closure and inpatient clearance |

The fictional accounts use `CareOS-Demo!2026`. Username or `<username>@careos.example` works. Assign additional roles in **Roles and permissions** to combine responsibilities. Service permissions refresh on each operation. Sign in again to refresh the visible navigation after changing your own roles.

Search **Patient directory** for `Demo` to find the linked fictional records. **Laboratory** shows released and pending work, **Patient billing** shows paid and outstanding balances, and **Inventory** includes stocked and low-stock demo batches.

| To do this | Open this part of CareOS |
|---|---|
| Open Main Dashboard | Click the CareOS logo or **Main Dashboard** in the sidebar. The clock shows the workstation's local time |
| Learn how to use CareOS | Click **?** at the bottom right of sign-in, or **Help** in the workspace toolbar. **F1** also opens the guide |
| Jump to a workspace page, patient, or doctor | Press **Ctrl+K**, type your search, and use **↑ / ↓** and **Enter** to open a result |
| Review a patient or leave a memo | Double-click their row in **Patient directory**, then choose **Memos** or another available chart tab |
| Attach or export a patient file | Open the patient's **Files** tab. Authorized users can attach PDF, PNG, JPEG, and UTF-8 text files up to 10 MB |
| Inspect a doctor's profile | Double-click a physician in **Doctor directory** or find them with **Ctrl+K**. The profile opens in a workspace tab |
| Inspect a floor or room | Open **Hospital operations → Hospital building**. Click a room block to preview its status, or double-click to open its bed roster and daily rates in a tab |
| Arrange the hospital | Enable **Edit layout**. Drag rooms to vacant blocks, edit size and status, and add rooms or beds |
| Select a hospital | Open the hospital menu in the top bar. STI Global Hospital is the configured branch |
| Change a person's access | Open **Roles and permissions → Employee checklist**, set the checks and save. Use **Role checklist** to edit a shared custom role |
| Register an employee login or add a department | Sign in as `administrator` and open **Administration → Accounts** |
| Request an employee login | Choose **Request an employee account** on the sign-in screen |
| Approve or decline a registration | **Administration → Registration requests**. Select the request and choose a department and role to approve it |
| Add a medicine or receive another delivery | Open **Inventory → Add medicine or receive stock** as `administrator` or `pharmacist` |
| View a prescription or batch in detail | Select a row in **Pharmacy** or **Inventory** to preview it, or double-click to open its details and medicine image in a tab. Authorized inventory staff can upload or replace the shared image from a batch tab |
| Change theme, sidebar, motion or password | Click **Settings**. **Appearance → Enable animations** controls motion, including the five-second opening sequence. Use **Skip animation** to go straight to sign-in when the app is ready |
| Customize your profile and chat photo | Go to **Settings → Profile**. Choose a PNG or JPEG, or use the initials and avatar color |
| Browse work, patients and linked visit filters | Use **Open tabs**, **Refresh** or **F5**. Select a chart date or department to inspect related visits |
| Open conversations | Click the chat bubble at bottom right. Use **New** for group or direct messages, **Conversation** for pinning, muting, or viewing members, and **Actions** on a message to reply, react, or edit your own message. **Attach** shares a supported file up to 10 MB. Authorized moderators can review and hide messages through **Monitor** |
| Check unread staff messages and workflow alerts | Click the **bell** at the top right. CareOS checks for alerts about every two seconds and shows a banner and plays a chime. Right-click the bell for the sound setting |
| Sign out | Open your profile menu at the top right and choose **Sign out** |

## Build from source

Install JDK 21 and Maven 3.9+. From this project directory run:

```powershell
mvn verify
mvn javafx:run
```

Set `JAVA_HOME` to JDK 21 before building. The first Maven build retrieves dependencies. On Windows, `run-careos.cmd` launches the built jar. After `mvn verify`, run `./package-windows.ps1` to build a portable app image in an empty destination. The Windows app is unsigned.

In Eclipse, select **File → Import → Maven → Existing Maven Projects** and choose this project. Configure JDK 21 in **Installed JREs** and use Maven goals `verify` and `javafx:run`.

## Existing data

This build uses a private PostgreSQL schema in your Supabase project. It links the existing Supabase Auth demo accounts on first service startup. The first connection adds any missing chat and profile photo tables automatically. Records from earlier desktop or cloud releases remain in their original stores and require a separate import.

Use fictional records and simulated payments. See [SECURITY.md](SECURITY.md) for deployment details.
