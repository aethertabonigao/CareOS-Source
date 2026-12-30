ALTER TABLE users ADD COLUMN IF NOT EXISTS auth_user_id UUID UNIQUE;
CREATE UNIQUE INDEX IF NOT EXISTS careos_username_ci ON users(lower(username));
CREATE UNIQUE INDEX IF NOT EXISTS careos_employee_email_ci ON users(lower(email));
CREATE UNIQUE INDEX IF NOT EXISTS careos_pending_username_ci ON account_requests(lower(username)) WHERE status='PENDING';
CREATE UNIQUE INDEX IF NOT EXISTS careos_pending_email_ci ON account_requests(lower(email)) WHERE status='PENDING';
REVOKE ALL ON ALL TABLES IN SCHEMA careos_v06 FROM PUBLIC;
REVOKE ALL ON ALL SEQUENCES IN SCHEMA careos_v06 FROM PUBLIC;
