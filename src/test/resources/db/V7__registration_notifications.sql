CREATE TABLE account_requests(
    id INTEGER PRIMARY KEY,
    full_name TEXT NOT NULL,
    username TEXT NOT NULL COLLATE NOCASE,
    email TEXT NOT NULL COLLATE NOCASE,
    password_hash TEXT,
    requested_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    status TEXT NOT NULL DEFAULT 'PENDING' CHECK(status IN ('PENDING','APPROVED','DECLINED')),
    reviewer_id INTEGER REFERENCES employees(id),
    reviewed_at TEXT,
    employee_id INTEGER REFERENCES employees(id),
    CHECK((status='PENDING' AND password_hash IS NOT NULL AND reviewer_id IS NULL AND reviewed_at IS NULL AND employee_id IS NULL)
      OR (status='APPROVED' AND password_hash IS NULL AND reviewer_id IS NOT NULL AND reviewed_at IS NOT NULL AND employee_id IS NOT NULL)
      OR (status='DECLINED' AND password_hash IS NULL AND reviewer_id IS NOT NULL AND reviewed_at IS NOT NULL AND employee_id IS NULL))
);
CREATE UNIQUE INDEX account_pending_username ON account_requests(username) WHERE status='PENDING';
CREATE UNIQUE INDEX account_pending_email ON account_requests(email) WHERE status='PENDING';
CREATE INDEX account_request_queue ON account_requests(status,id);
CREATE TABLE inbox_notifications(
    id INTEGER PRIMARY KEY,
    employee_id INTEGER NOT NULL REFERENCES employees(id),
    kind TEXT NOT NULL CHECK(kind IN ('REGISTRATION','ACCOUNT','VISIT','LAB')),
    entity_id INTEGER,
    title TEXT NOT NULL,
    detail TEXT NOT NULL,
    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    read_at TEXT
);
CREATE INDEX inbox_employee_recent ON inbox_notifications(employee_id,id DESC);
CREATE INDEX inbox_employee_unread ON inbox_notifications(employee_id) WHERE read_at IS NULL;
CREATE TABLE staff_chat_reads(employee_id INTEGER PRIMARY KEY REFERENCES employees(id),last_message INTEGER NOT NULL CHECK(last_message>=0));
INSERT INTO staff_chat_reads SELECT id,COALESCE((SELECT MAX(id) FROM staff_messages),0) FROM employees;
INSERT INTO schema_version VALUES(7);
