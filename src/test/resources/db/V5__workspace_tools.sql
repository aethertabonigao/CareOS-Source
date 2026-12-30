CREATE TABLE patient_memos(id INTEGER PRIMARY KEY,patient_id INTEGER NOT NULL REFERENCES patients(id),author_id INTEGER NOT NULL REFERENCES employees(id),body TEXT NOT NULL CHECK(length(body) BETWEEN 1 AND 2000),created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP);
CREATE INDEX patient_memos_recent ON patient_memos(patient_id,id DESC);
CREATE TABLE stock_receipts(id INTEGER PRIMARY KEY,batch_id INTEGER NOT NULL REFERENCES medicine_batches(id),actor_id INTEGER NOT NULL REFERENCES employees(id),units INTEGER NOT NULL CHECK(units>0),created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP);
CREATE INDEX stock_receipts_batch ON stock_receipts(batch_id,id DESC);
ALTER TABLE workspace_preferences ADD COLUMN compact_nav INTEGER NOT NULL DEFAULT 0 CHECK(compact_nav IN (0,1));
INSERT INTO schema_version VALUES(5);
