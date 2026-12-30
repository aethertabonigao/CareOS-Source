CREATE TABLE employee_avatars(
    user_id INTEGER PRIMARY KEY REFERENCES employees(id),
    revision TEXT NOT NULL,
    content BYTEA NOT NULL CHECK(length(content) BETWEEN 1 AND 65536)
);
INSERT INTO schema_version VALUES(10);
