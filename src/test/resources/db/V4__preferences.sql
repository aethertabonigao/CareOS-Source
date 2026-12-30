CREATE TABLE workspace_preferences(user_id INTEGER PRIMARY KEY REFERENCES employees(id),dark INTEGER NOT NULL CHECK(dark IN (0,1)),reduced_motion INTEGER NOT NULL CHECK(reduced_motion IN (0,1)),pinned TEXT NOT NULL,recent TEXT NOT NULL);
INSERT INTO schema_version VALUES(4);
