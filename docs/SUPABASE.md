# Connect CareOS to Supabase

## First run on Windows

1. Extract the full Windows ZIP. Keep its **CareOS** and **Service** folders together.
2. Open **CareOS.exe** inside **CareOS**.
3. Enter your CareOS username and staff password. On a new Windows account, enter the project’s Supabase database password in **Database password** below the staff password.
4. Click **Sign in**. The desktop starts its bundled Java service in the background, then opens the usual CareOS workspace.

After a successful database connection, Windows encrypts the database password for the current account and CareOS reuses it on later launches. If the database password changes, close and reopen CareOS and enter the new value when the database field returns.

## Shared data and demo accounts

Each desktop keeps its own background service on a local connection, and the services share the same Supabase database. Sign in with your existing individual CareOS account. The Windows package contains the public PostgreSQL trust certificate and the connection address. The database password is supplied on each new Windows account.

Use fictional records and simulated payments. Search **Patient directory** for **Demo** to find the sample visits, laboratory records and billing. Demo inventory, admissions and doctor profiles are available through their existing menus.
