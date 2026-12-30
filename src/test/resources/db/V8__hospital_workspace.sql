CREATE TABLE hospital_branches(id INTEGER PRIMARY KEY, name TEXT NOT NULL UNIQUE, code TEXT NOT NULL UNIQUE);
INSERT INTO hospital_branches VALUES(1,'STI Global Hospital','STI GLOBAL');
ALTER TABLE buildings ADD COLUMN branch_id INTEGER REFERENCES hospital_branches(id);
UPDATE buildings SET branch_id=1;
UPDATE buildings SET name='Main tower' WHERE id=1;
UPDATE buildings SET name='Annex' WHERE id=2;
UPDATE floors SET name=CASE level WHEN 0 THEN 'Floor 1' ELSE 'Floor 2' END,level=CASE level WHEN 0 THEN 1 ELSE 2 END WHERE building_id=1;
UPDATE rooms SET y=y/2;
INSERT INTO floors(building_id,name,level) VALUES(1,'Basement',-1),(1,'Floor 3',3),(1,'Floor 4',4),(1,'Floor 5',5),(1,'Floor 6',6),(1,'Floor 7',7),(1,'Floor 8',8);
ALTER TABLE rooms ADD COLUMN width INTEGER NOT NULL DEFAULT 2 CHECK(width BETWEEN 1 AND 12);
ALTER TABLE rooms ADD COLUMN height INTEGER NOT NULL DEFAULT 1 CHECK(height BETWEEN 1 AND 3);
ALTER TABLE rooms ADD COLUMN operational_status TEXT NOT NULL DEFAULT 'OPEN' CHECK(operational_status IN ('OPEN','RESTRICTED','MAINTENANCE','CLOSED'));
UPDATE floors SET name='Floor 3',level=3 WHERE building_id=2;
UPDATE rooms SET floor_id=(SELECT id FROM floors WHERE building_id=1 AND level=3) WHERE floor_id IN (SELECT id FROM floors WHERE building_id=2);
DELETE FROM floors WHERE building_id=2;
DELETE FROM buildings WHERE id=2;
INSERT INTO rooms(floor_id,department_id,name,kind,x,y,width,height,operational_status)
SELECT f.id,CASE plan.department WHEN 'Laboratory' THEN COALESCE((SELECT id FROM departments WHERE name='Laboratory'),(SELECT min(id) FROM departments))
 WHEN 'Pharmacy' THEN COALESCE((SELECT id FROM departments WHERE name='Pharmacy'),(SELECT min(id) FROM departments))
 ELSE (SELECT min(id) FROM departments) END,plan.name,plan.kind,plan.x,0,plan.width,1,plan.status
FROM floors f JOIN (
 SELECT -1 AS level,0 AS x,4 AS width,'Materials receiving' AS name,'Supply' AS kind,'General' AS department,'OPEN' AS status
 UNION ALL SELECT -1,4,3,'Engineering plant','Facilities','General','RESTRICTED'
 UNION ALL SELECT -1,7,3,'Central stores','Supply','General','OPEN'
 UNION ALL SELECT 1,4,4,'Main reception','Reception','General','OPEN'
 UNION ALL SELECT 1,8,4,'Outpatient pharmacy','Pharmacy','Pharmacy','OPEN'
 UNION ALL SELECT 2,4,4,'Pathology laboratory','Diagnostics','Laboratory','OPEN'
 UNION ALL SELECT 2,8,4,'Imaging suite','Diagnostics','General','MAINTENANCE'
 UNION ALL SELECT 3,4,4,'Recovery lounge','Patient services','General','OPEN'
 UNION ALL SELECT 3,8,3,'Family consult','Consultation','General','OPEN'
 UNION ALL SELECT 4,0,5,'Operating suite','Theatre','General','RESTRICTED'
 UNION ALL SELECT 4,5,4,'Sterile services','Supply','General','OPEN'
 UNION ALL SELECT 5,1,4,'Medical ward east','General ward','General','OPEN'
 UNION ALL SELECT 5,5,4,'Medical ward west','General ward','General','OPEN'
 UNION ALL SELECT 6,0,4,'Therapy studio','Rehabilitation','General','OPEN'
 UNION ALL SELECT 6,4,4,'Rehabilitation gym','Rehabilitation','General','OPEN'
 UNION ALL SELECT 7,2,4,'Education centre','Training','General','OPEN'
 UNION ALL SELECT 7,6,4,'Staff lounge','Staff services','General','OPEN'
 UNION ALL SELECT 8,2,4,'Hospital administration','Administration','General','OPEN'
 UNION ALL SELECT 8,6,4,'Meeting rooms','Administration','General','OPEN'
) plan ON f.level=plan.level WHERE f.building_id=1;
CREATE INDEX room_floor_grid ON rooms(floor_id,x,y);

CREATE TABLE patient_files(id INTEGER PRIMARY KEY, patient_id INTEGER NOT NULL REFERENCES patients(id),
 uploader_id INTEGER NOT NULL REFERENCES employees(id), name TEXT NOT NULL, content BLOB NOT NULL CHECK(length(content) BETWEEN 1 AND 10485760),
 uploaded_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP);
CREATE INDEX patient_files_chart ON patient_files(patient_id,id DESC);
CREATE TABLE medicine_images(medicine_id INTEGER PRIMARY KEY REFERENCES medicines(id), filename TEXT NOT NULL,
 content BLOB NOT NULL CHECK(length(content) BETWEEN 1 AND 5242880), updated_by INTEGER NOT NULL REFERENCES employees(id));
CREATE TABLE doctor_details(doctor_id INTEGER PRIMARY KEY REFERENCES employees(id), specialty TEXT NOT NULL,
 credentials TEXT NOT NULL, clinic_hours TEXT NOT NULL, bio TEXT NOT NULL);
INSERT INTO doctor_details
SELECT id,'General medicine','Fictional teaching physician','Sample clinic hours: Monday to Friday, 09:00–16:00',
 'Fictional physician for the CareOS patient journey demonstration.' FROM users WHERE username='doctor' AND email='doctor@careos.example';

CREATE TABLE employee_permission_overrides(employee_id INTEGER NOT NULL REFERENCES employees(id),
 permission_code TEXT NOT NULL REFERENCES permissions(code), scope TEXT NOT NULL CHECK(scope IN ('HOSPITAL','DEPARTMENT','ASSIGNED','LAB','PHARMACY')),
 enabled INTEGER NOT NULL CHECK(enabled IN (0,1)), PRIMARY KEY(employee_id,permission_code,scope));

CREATE TABLE chat_channels(id INTEGER PRIMARY KEY, title TEXT NOT NULL, kind TEXT NOT NULL CHECK(kind IN ('PUBLIC','GROUP','DIRECT')),
 creator_id INTEGER REFERENCES employees(id), direct_key TEXT UNIQUE, created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP);
INSERT INTO chat_channels(id,title,kind) VALUES(1,'General','PUBLIC'),(2,'Shift handoff','PUBLIC');
CREATE TABLE chat_members(channel_id INTEGER NOT NULL REFERENCES chat_channels(id),employee_id INTEGER NOT NULL REFERENCES employees(id),
 PRIMARY KEY(channel_id,employee_id));
CREATE INDEX chat_member_employee ON chat_members(employee_id,channel_id);
CREATE TABLE chat_channel_reads(channel_id INTEGER NOT NULL REFERENCES chat_channels(id),employee_id INTEGER NOT NULL REFERENCES employees(id),
 last_message INTEGER NOT NULL CHECK(last_message>=0),PRIMARY KEY(channel_id,employee_id));
INSERT INTO chat_channel_reads SELECT 1,employee_id,last_message FROM staff_chat_reads;
DROP TABLE staff_chat_reads;
CREATE TABLE staff_messages_v8(id INTEGER PRIMARY KEY AUTOINCREMENT, channel_id INTEGER NOT NULL DEFAULT 1 REFERENCES chat_channels(id),
 author_id INTEGER NOT NULL REFERENCES employees(id),body TEXT NOT NULL CHECK(length(body) BETWEEN 1 AND 1000),
 sent_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,hidden_by INTEGER REFERENCES employees(id),hidden_at TEXT);
INSERT INTO staff_messages_v8(id,author_id,body,sent_at,hidden_by,hidden_at) SELECT id,author_id,body,sent_at,hidden_by,hidden_at FROM staff_messages;
DROP TABLE staff_messages;
ALTER TABLE staff_messages_v8 RENAME TO staff_messages;
CREATE INDEX chat_message_history ON staff_messages(channel_id,id DESC);
INSERT INTO schema_version VALUES(8);
