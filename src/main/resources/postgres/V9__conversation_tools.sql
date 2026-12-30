ALTER TABLE staff_messages ADD COLUMN reply_to INTEGER REFERENCES staff_messages(id);
ALTER TABLE staff_messages ADD COLUMN edited_at TEXT;
CREATE TABLE chat_message_reactions(message_id INTEGER NOT NULL REFERENCES staff_messages(id),
 employee_id INTEGER NOT NULL REFERENCES employees(id), reaction TEXT NOT NULL CHECK(reaction IN ('Like','Thanks','Seen')),
 PRIMARY KEY(message_id,employee_id,reaction));
CREATE TABLE chat_channel_preferences(channel_id INTEGER NOT NULL REFERENCES chat_channels(id),
 employee_id INTEGER NOT NULL REFERENCES employees(id), pinned INTEGER NOT NULL DEFAULT 0 CHECK(pinned IN (0,1)),
 muted INTEGER NOT NULL DEFAULT 0 CHECK(muted IN (0,1)), PRIMARY KEY(channel_id,employee_id));
CREATE TABLE chat_attachments(message_id INTEGER PRIMARY KEY REFERENCES staff_messages(id),
 name TEXT NOT NULL, content BYTEA NOT NULL CHECK(length(content) BETWEEN 1 AND 10485760));
ALTER TABLE workspace_preferences ADD COLUMN notification_sound INTEGER NOT NULL DEFAULT 1 CHECK(notification_sound IN (0,1));
INSERT INTO schema_version VALUES(9);
