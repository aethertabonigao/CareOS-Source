-- This fixture only links rows created in its own transaction. All people and records are fictional.
CREATE TEMP TABLE demo_people ON COMMIT DROP AS
SELECT n,format('Demo %s %s [%s]',
    (ARRAY['Maya','Leo','Alina','Nico','Inez','Marco','Tessa','Rafael','Celia','Luca'])[(n-1)%10+1],
    (ARRAY['Rivera','Santos','Cruz','Navarro','Castillo','Ramos'])[(n-1)/10+1],
    lpad(n::text,2,'0')) AS name,
    (date '1969-01-01'+(n*251))::text AS dob
FROM generate_series(1,60) AS n;

INSERT INTO patients(name,dob,contact,allergies)
SELECT name,dob,'Fictional demo contact',
       CASE n%5 WHEN 0 THEN 'Fictional chart allergy flag' ELSE 'No fictional allergy recorded' END
FROM demo_people ON CONFLICT(name,dob) DO NOTHING;

CREATE TEMP TABLE demo_patient_ids ON COMMIT DROP AS
SELECT d.n,p.id FROM demo_people d JOIN patients p ON p.name=d.name AND p.dob=d.dob;

INSERT INTO departments(name) VALUES('Demo Family Medicine'),('Demo Outpatient Care'),('Demo Diagnostics')
ON CONFLICT(name) DO NOTHING;

CREATE TEMP TABLE demo_doctors ON COMMIT DROP AS
SELECT n,'demo.directory.'||n AS username,'Dr. '||d.name||' (Demo)' AS name,specialty,dep.id AS department
FROM (VALUES
    (1,'Elisa Tan','Family medicine','Demo Family Medicine'),
    (2,'Mateo Reyes','General medicine','Demo Outpatient Care'),
    (3,'Sofia Lim','Internal medicine','Demo Outpatient Care'),
    (4,'Joaquin Flores','Preventive care','Demo Family Medicine'),
    (5,'Isabela Ramos','Diagnostic medicine','Demo Diagnostics'),
    (6,'Gabriel Castro','Ambulatory care','Demo Outpatient Care')
) AS d(n,name,specialty,department_name)
JOIN departments dep ON dep.name=d.department_name;

-- Fictional directory identities have no usable password and are never provisioned in Supabase Auth.
INSERT INTO users(username,email,password_hash,role)
SELECT username,username||'@careos.example','demo-directory-no-login','DOCTOR' FROM demo_doctors
ON CONFLICT(username) DO NOTHING;

INSERT INTO employees(id,name,department_id)
SELECT u.id,d.name,d.department FROM demo_doctors d JOIN users u ON u.username=d.username
ON CONFLICT(id) DO NOTHING;

INSERT INTO doctor_details(doctor_id,specialty,credentials,clinic_hours,bio)
SELECT u.id,d.specialty,'Fictional CareOS teaching profile','Demo clinic hours: weekdays, 08:00 to 17:00',
       'Synthetic professional profile for scheduled visits and the staff directory.'
FROM demo_doctors d JOIN users u ON u.username=d.username
ON CONFLICT(doctor_id) DO NOTHING;

INSERT INTO medicines(name)
SELECT name FROM (VALUES ('Demo medicine B'),('Demo medicine C'),('Demo topical supply'),
 ('Demo capsule stock'),('Demo liquid stock'),('Demo supply pack'),('Demo reserve pack'),('Demo tablet stock')
) AS m(name) ON CONFLICT(name) DO NOTHING;

CREATE TEMP TABLE demo_batches ON COMMIT DROP AS
WITH products AS (
  SELECT id,row_number() OVER(ORDER BY name)::int AS product
  FROM medicines WHERE name IN ('Demo medicine B','Demo medicine C','Demo topical supply',
   'Demo capsule stock','Demo liquid stock','Demo supply pack','Demo reserve pack','Demo tablet stock')
)
SELECT p.id AS medicine_id,p.product,n,format('DEMO-WORK-%s-%s',p.product,n) AS batch,
       CASE n WHEN 1 THEN (current_date+90+p.product*5)::text ELSE (current_date+365+p.product*7)::text END AS expires,
       CASE n WHEN 1 THEN CASE p.product%4 WHEN 0 THEN 12 ELSE 60+p.product*7 END ELSE 80+p.product*10 END AS stock,
       1200+p.product*450 AS price
FROM products p CROSS JOIN generate_series(1,2) n;

INSERT INTO medicine_batches(medicine_id,batch_number,expires_on,stock,price_cents)
SELECT medicine_id,batch,expires,stock,price FROM demo_batches ON CONFLICT(batch_number) DO NOTHING;

INSERT INTO stock_receipts(batch_id,actor_id,units)
SELECT b.id,(SELECT id FROM users WHERE username='pharmacist'),d.stock
FROM demo_batches d JOIN medicine_batches b ON b.batch_number=d.batch;

INSERT INTO laboratory_tests(name,price_cents) VALUES
 ('Demo chemistry panel',42000),('Demo blood count',35000),
 ('Demo specimen review',28000),('Demo screening panel',52000)
ON CONFLICT(name) DO NOTHING;

CREATE TEMP TABLE demo_orders ON COMMIT DROP AS
SELECT id,name,price_cents,row_number() OVER(ORDER BY name)::int AS panel
FROM laboratory_tests WHERE name IN ('Demo chemistry panel','Demo blood count','Demo specimen review','Demo screening panel');

CREATE TEMP TABLE demo_schedule ON COMMIT DROP AS
SELECT s.n,p.id AS patient_id,
       CASE WHEN s.n%7 IN (0,1,2,3) OR s.n BETWEEN 77 AND 84 THEN main_doc.id ELSE synthetic_doc.id END AS doctor_id,
       nurse.id AS nurse_id,CASE WHEN s.n%7 IN (0,1,2,3) OR s.n BETWEEN 77 AND 84 THEN main_emp.department_id ELSE d.department END AS department_id,
       to_char((CASE WHEN s.n<=76 THEN current_date-19+(s.n-1)/4 WHEN s.n<=84 THEN current_date ELSE current_date+1+(s.n-85)/2 END)
               + time '08:30'+((s.n-1)%8)*interval '30 minutes','YYYY-MM-DD"T"HH24:MI') AS starts_at,
       CASE WHEN s.n>84 THEN 'SCHEDULED' WHEN s.n>76 THEN 'WAITING' WHEN s.n%13=0 THEN 'CANCELLED'
            WHEN s.n%5=0 THEN 'CONSULTED' ELSE 'COMPLETED' END AS status
FROM generate_series(1,90) AS s(n)
JOIN demo_patient_ids p ON p.n=(s.n-1)%60+1
JOIN demo_doctors d ON d.n=(s.n-1)%6+1
JOIN users synthetic_doc ON synthetic_doc.username=d.username
JOIN users main_doc ON main_doc.username='doctor'
JOIN employees main_emp ON main_emp.id=main_doc.id
JOIN users nurse ON nurse.username='nurse';

CREATE TEMP TABLE demo_visits ON COMMIT DROP AS
WITH inserted AS (
    INSERT INTO appointments(patient_id,doctor_id,nurse_id,department_id,starts_at,status)
    SELECT patient_id,doctor_id,nurse_id,department_id,starts_at,status FROM demo_schedule ORDER BY n
    ON CONFLICT DO NOTHING
    RETURNING id,patient_id,starts_at
)
SELECT s.*, i.id AS visit FROM inserted i JOIN demo_schedule s USING(patient_id,starts_at);

INSERT INTO invoices(appointment_id) SELECT visit FROM demo_visits;

INSERT INTO queues(appointment_id,priority,status,created_at)
SELECT visit,n%3,CASE status WHEN 'WAITING' THEN 'WAITING' ELSE 'DONE' END,starts_at
FROM demo_visits WHERE status IN ('WAITING','CONSULTED','COMPLETED');

INSERT INTO vital_signs(appointment_id,author_id,heart_rate,systolic,diastolic,temperature,respiratory_rate,oxygen,weight,height,created_at)
SELECT visit,nurse_id,68+n%24,110+n%22,70+n%13,'36.7',14+n%7,96+n%4,
       (52+n%29)::text,(152+n%30)::text,starts_at
FROM demo_visits WHERE status IN ('COMPLETED','CONSULTED') OR (status='WAITING' AND n%2=0);

INSERT INTO consultations(appointment_id,author_id,symptoms,diagnosis,notes,created_at)
SELECT visit,doctor_id,(ARRAY['Fictional routine follow-up','Fictional screening visit','Fictional symptom review'])[n%3+1],
       'Synthetic training encounter','Sample documentation for the CareOS demonstration.',starts_at
FROM demo_visits WHERE status IN ('COMPLETED','CONSULTED');

INSERT INTO laboratory_requests(appointment_id,test_id,author_id,status,created_at)
SELECT v.visit,d.id,v.doctor_id,CASE WHEN v.status='COMPLETED' OR v.n%2=0 THEN 'RELEASED' ELSE 'PENDING' END,v.starts_at
FROM demo_visits v JOIN demo_orders d ON d.panel=v.n%4+1
WHERE v.n%4<>0 AND v.status IN ('COMPLETED','CONSULTED');

INSERT INTO laboratory_results(request_id,author_id,result,created_at)
SELECT l.id,(SELECT id FROM users WHERE username='lab'),
       format('Fictional released result for %s. Demo specimen %s. %s',
              d.name, l.appointment_id,
              CASE v.n%4 WHEN 1 THEN 'Routine review recorded.' WHEN 2 THEN 'Follow-up review noted.' ELSE 'Sample result was verified.' END),
       v.starts_at
FROM laboratory_requests l JOIN demo_visits v ON v.visit=l.appointment_id
JOIN demo_orders d ON d.id=l.test_id WHERE l.status='RELEASED';

INSERT INTO prescriptions(appointment_id,author_id,medicine_id,quantity,instructions,status,created_at)
SELECT v.visit,v.doctor_id,d.medicine_id,1+v.n%3,'Fictional dispense record for training',
       CASE WHEN v.status='COMPLETED' OR v.n%3=0 THEN 'DISPENSED' ELSE 'PENDING' END,v.starts_at
FROM demo_visits v JOIN demo_batches d ON d.product=v.n%8+1 AND d.n=1
WHERE v.n%4<>3 AND v.status IN ('COMPLETED','CONSULTED');

INSERT INTO inventory_transactions(batch_id,prescription_id,actor_id,quantity,created_at)
SELECT b.id,p.id,(SELECT id FROM users WHERE username='pharmacist'),p.quantity,v.starts_at
FROM prescriptions p JOIN demo_visits v ON v.visit=p.appointment_id
JOIN demo_batches d ON d.n=1 AND d.medicine_id=p.medicine_id
JOIN medicine_batches b ON b.batch_number=d.batch WHERE p.status='DISPENSED';

UPDATE medicine_batches b SET stock=b.stock-q.total
FROM (SELECT t.batch_id,sum(t.quantity)::int AS total FROM inventory_transactions t
      JOIN prescriptions p ON p.id=t.prescription_id JOIN demo_visits v ON v.visit=p.appointment_id GROUP BY t.batch_id) q
WHERE q.batch_id=b.id;

INSERT INTO invoice_items(invoice_id,description,amount_cents,source_key)
SELECT i.id,'Consultation',50000,'consultation:'||v.visit FROM demo_visits v JOIN invoices i ON i.appointment_id=v.visit
WHERE v.status IN ('CONSULTED','COMPLETED');

INSERT INTO invoice_items(invoice_id,description,amount_cents,source_key)
SELECT i.id,d.name,d.price_cents,'lab:'||l.id
FROM demo_visits v JOIN invoices i ON i.appointment_id=v.visit JOIN laboratory_requests l ON l.appointment_id=v.visit
JOIN demo_orders d ON d.id=l.test_id WHERE l.status='RELEASED';

INSERT INTO invoice_items(invoice_id,description,amount_cents,source_key)
SELECT i.id,m.name,b.price_cents*t.quantity,'medicine:'||p.id
FROM demo_visits v JOIN invoices i ON i.appointment_id=v.visit JOIN prescriptions p ON p.appointment_id=v.visit
JOIN inventory_transactions t ON t.prescription_id=p.id JOIN medicine_batches b ON b.id=t.batch_id JOIN medicines m ON m.id=p.medicine_id;

INSERT INTO payments(invoice_id,actor_id,amount_cents,reference,created_at)
SELECT i.id,(SELECT id FROM users WHERE username='cashier'),
       CASE v.status WHEN 'COMPLETED' THEN sum(it.amount_cents) ELSE sum(it.amount_cents)/2 END,
       'SIM-DEMO-WORK-'||v.visit,v.starts_at
FROM demo_visits v JOIN invoices i ON i.appointment_id=v.visit JOIN invoice_items it ON it.invoice_id=i.id
WHERE v.status='COMPLETED' OR (v.status='CONSULTED' AND v.n%2=0)
GROUP BY i.id,v.visit,v.status,v.starts_at;

INSERT INTO patient_memos(patient_id,author_id,body)
SELECT p.id,(SELECT id FROM users WHERE username='receptionist'),
       CASE p.n%2 WHEN 0 THEN 'Fictional contact preferences confirmed for the training scenario.'
            ELSE 'Fictional follow-up reminder for the CareOS demonstration.' END
FROM demo_patient_ids p WHERE p.n%3=0;

INSERT INTO patient_files(patient_id,uploader_id,name,content)
SELECT p.id,(SELECT id FROM users WHERE username='receptionist'),'fictional-visit-summary.txt',
       convert_to('CareOS training document. Fictional record for demo patient '||p.n||'.','UTF8')
FROM demo_patient_ids p WHERE p.n%12=0;

CREATE TEMP TABLE demo_ward ON COMMIT DROP AS
WITH added AS (
    INSERT INTO rooms(floor_id,department_id,name,kind,x,y,width,height,operational_status)
    SELECT f.id,d.id,'Demo Teaching Ward','General ward',0,2,4,1,'OPEN'
    FROM floors f JOIN buildings b ON b.id=f.building_id
    JOIN departments d ON d.name='Demo Outpatient Care'
    WHERE f.level=5 AND b.name='Main tower'
    AND NOT EXISTS(SELECT 1 FROM rooms r WHERE r.floor_id=f.id AND r.x<4 AND r.x+r.width>0 AND r.y<3 AND r.y+r.height>2)
    ON CONFLICT(name) DO NOTHING RETURNING id
)
SELECT id FROM added;

INSERT INTO beds(room_id,label,rate_cents,availability)
SELECT w.id,b.label,b.rate,b.availability FROM demo_ward w CROSS JOIN
(VALUES ('Demo A',120000,'AVAILABLE'),('Demo B',160000,'AVAILABLE'),('Demo C',120000,'MAINTENANCE')) b(label,rate,availability);

CREATE TEMP TABLE demo_stays ON COMMIT DROP AS
WITH cases AS (
    SELECT v.*,b.id AS bed,b.rate_cents,
           CASE WHEN v.n=72 THEN 'ADMITTED' ELSE 'DISCHARGED' END AS ward_status,
           to_char((v.starts_at::timestamp + interval '2 hours'),'YYYY-MM-DD"T"HH24:MI:SS"Z"') AS arrived,
           CASE WHEN v.n=72 THEN NULL ELSE
             to_char((v.starts_at::timestamp + interval '1 day'),'YYYY-MM-DD"T"HH24:MI:SS"Z"') END AS departure
    FROM demo_visits v CROSS JOIN demo_ward w JOIN beds b ON b.room_id=w.id
    WHERE (v.n=72 AND b.label='Demo A') OR (v.n=56 AND b.label='Demo B')
), added AS (
    INSERT INTO admissions(patient_id,source_visit_id,doctor_id,status,admitted_at,discharged_at,summary,summary_author)
    SELECT patient_id,visit,doctor_id,ward_status,arrived,departure,
           CASE WHEN departure IS NOT NULL THEN 'Fictional completed ward stay.' END,
           CASE WHEN departure IS NOT NULL THEN doctor_id END FROM cases
    RETURNING id,source_visit_id
)
SELECT a.id AS admission,c.bed,c.rate_cents,c.arrived,c.departure FROM added a JOIN cases c ON c.visit=a.source_visit_id;

INSERT INTO room_stays(admission_id,bed_id,start_at,end_at,rate_cents)
SELECT admission,bed,arrived,departure,rate_cents FROM demo_stays;

INSERT INTO hospital_charges(stay_id,amount_cents,charge_days)
SELECT r.id,d.rate_cents,1 FROM room_stays r JOIN demo_stays d ON d.admission=r.admission_id WHERE d.departure IS NOT NULL;

INSERT INTO hospital_payments(admission_id,actor_id,amount_cents,reference,created_at)
SELECT admission,(SELECT id FROM users WHERE username='cashier'),rate_cents,
       'SIM-DEMO-WARD-'||admission,departure FROM demo_stays WHERE departure IS NOT NULL;

INSERT INTO chat_channels(title,kind,creator_id)
SELECT 'CareOS Demo Orientation','PUBLIC',id FROM users WHERE username='administrator'
AND NOT EXISTS(SELECT 1 FROM chat_channels WHERE title='CareOS Demo Orientation');

INSERT INTO staff_messages(channel_id,author_id,body)
SELECT (SELECT min(id) FROM chat_channels WHERE title='CareOS Demo Orientation'),u.id,d.body
FROM (VALUES ('administrator','Welcome to the fictional CareOS training workspace.'),
              ('nurse','The training queue has examples ready for check-in and observations.'),
              ('lab','The lab worklist shows pending requests and released fictional reports.')) d(username,body)
JOIN users u USING(username);

INSERT INTO audit_logs(actor_id,action,entity_id)
SELECT (SELECT id FROM users WHERE username='administrator'),'SEED_FICTIONAL_WORKSPACE',min(visit) FROM demo_visits;
