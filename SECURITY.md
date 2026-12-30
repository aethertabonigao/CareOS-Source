# Security

CareOS is a fictional hospital simulation. Use synthetic patients, simulated payments and fictional uploads.

- The desktop calls named service operations and authenticates with an opaque session held in memory. Shared installations use HTTPS. Loopback HTTP connects a desktop to the service on the same machine.
- The Java service checks identity, permissions, record scope and workflow state. The desktop cannot send SQL or choose the acting employee. PostgreSQL connections use TLS with certificate and hostname verification.
- Existing demo users authenticate with Supabase Auth. The service maps the verified identity to the original CareOS staff record. Employee approvals created in the application retain the 0.6 server-side salted-hash workflow.
- Database credentials stay on the host running the Java service. The schema is private and sits outside the Supabase Data API. The desktop package contains neither database credentials nor a Supabase secret key.
- Approval, role changes, clinical operations and attachment access continue to use the original audit paths. Chat conversations use the original membership checks. Attachment bytes are separately size- and format-checked on the server.
- This build is for a single trusted service instance. Account recovery, distributed sessions, and production audit protections are outside this release.
