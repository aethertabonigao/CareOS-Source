package com.careos.service;

import com.careos.modules.notifications.NotificationInbox;

import com.careos.database.Database;
import com.careos.exception.CareException;
import com.careos.model.*;
import com.careos.model.Contracts.Billable;
import com.careos.security.*;
import static com.careos.security.Permission.*;
import static com.careos.repository.Store.*;
import java.math.BigDecimal;
import java.sql.Connection;
import java.time.*;
import java.util.*;

/** The application's authorization and transactional workflow boundary. */
public final class CareService implements com.careos.remote.Workspace.Care {
    private final Database db;
    private final AuthenticationService auth;
    public CareService(Database db,AuthenticationService auth){this.db=db;this.auth=auth;}
    private static String required(String text,String label){
        if(text==null || text.isBlank() || text.length()>4000) throw new CareException(label+" is required (maximum 4,000 characters).");
        return text.strip();
    }
    public long register(Session s,String name,LocalDate dob,String contact,String allergies){
        auth.access(s).requireHospital(PATIENT_CREATE);
        String cleanName=required(name,"Name");
        if(dob==null || dob.isAfter(LocalDate.now()) || dob.isBefore(LocalDate.now().minusYears(130))) throw new CareException("Enter a valid date of birth.");
        return db.transaction(c->{
            if(number(c,"SELECT count(*) FROM patients WHERE lower(name)=lower(?) AND dob=?",cleanName,dob.toString())>0) throw new CareException("A patient with this name and birth date already exists. Search before registering again.");
            long id=insert(c,"INSERT INTO patients(name,dob,contact,allergies) VALUES(?,?,?,?)",cleanName,dob.toString(),required(contact,"Fictional contact"),required(allergies,"Allergy notes"));
            audit(c,s.userId(),"REGISTER_PATIENT",id);return id;
        });
    }
    private Map<String,String> visit(Connection c,Access access,Permission permission,long id) throws Exception {
        var list=rows(c,"SELECT a.* FROM appointments a WHERE a.id=? AND "+access.visits(permission),id);
        if(list.isEmpty()) throw new CareException("Encounter not found or outside your access scope.");
        return list.getFirst();
    }

    public List<Patient> patients(Session s,String query){return patients(s,query,100);}
    public List<Patient> patients(Session s,String query,int limit){
        Access access=auth.access(s).require(PATIENT_VIEW);
        String term="%"+(query==null?"":query.strip())+"%";
        return db.read(c->rows(c,"SELECT p.* FROM patients p WHERE (lower(p.name) LIKE lower(?) OR lower(p.mrn) LIKE lower(?)) AND "+access.patients(PATIENT_VIEW)+" ORDER BY p.id DESC LIMIT ?",term,term,Math.max(1,Math.min(limit,500))).stream().map(r->new Patient(Long.parseLong(r.get("id")),r.get("name"),LocalDate.parse(r.get("dob")))).toList());
    }

    public List<Doctor> doctors(Session s){
        auth.access(s).requireHospital(APPOINTMENT_BOOK);
        return db.read(c->rows(c,"SELECT e.id,e.name FROM employees e JOIN users u ON u.id=e.id WHERE u.role='DOCTOR' AND u.active=1").stream().map(r->new Doctor(Long.parseLong(r.get("id")),r.get("name"))).toList());
    }
    public long book(Session s,long patient,long doctor,LocalDateTime slot){
        auth.access(s).requireHospital(APPOINTMENT_BOOK);

        if(slot==null || slot.isBefore(LocalDateTime.now()) || !new Doctor(doctor,"Doctor").acceptsSlot(slot) || slot.getNano()!=0)throw new CareException("Choose a future 30-minute slot, for example 09:00 or 09:30.");
        return db.transaction(c->{
            long department=number(c,"SELECT e.department_id FROM employees e JOIN users u ON u.id=e.id WHERE e.id=? AND u.role='DOCTOR' AND u.active=1",doctor);
            long nurse=number(c,"SELECT e.id FROM employees e JOIN users u ON u.id=e.id WHERE u.role='NURSE' AND u.active=1 AND e.department_id=? ORDER BY e.id LIMIT 1",department);
            if(department==0 || nurse==0)throw new CareException("An active doctor and nurse are required.");
            if(number(c,"SELECT count(*) FROM appointments WHERE (doctor_id=? OR patient_id=?) AND starts_at=? AND status<>'CANCELLED'",doctor,patient,slot.toString())>0)throw new CareException("This doctor or patient already has an appointment in that slot.");
            long id=insert(c,"INSERT INTO appointments(patient_id,doctor_id,nurse_id,department_id,starts_at) VALUES(?,?,?,?,?)",patient,doctor,nurse,department,slot.toString());
            execute(c,"INSERT INTO invoices(appointment_id) VALUES(?)",id);audit(c,s.userId(),"BOOK_APPOINTMENT",id);return id;
        });
    }
    public List<Map<String,String>> visits(Session s){
        return visits(s,VISIT_VIEW);
    }
    public List<Map<String,String>> visits(Session s,Permission permission){
        return visits(s,permission,null,null);
    }
    public List<Map<String,String>> visits(Session s,Permission permission,LocalDate date,String department){
        if(permission!=VISIT_VIEW && permission!=BILL_VIEW)throw new CareException("Invalid encounter view.");
        Access access=auth.access(s).require(permission);
        String day=date==null?null:date.toString();
        return db.read(c->rows(c,"""
            SELECT a.id AS "Visit",p.name AS "Patient",a.starts_at AS "Appointment",d.name AS "Department",a.status AS "Status",COALESCE('Q-'||q.id,'—') AS "Queue"
            FROM appointments a JOIN patients p ON p.id=a.patient_id JOIN departments d ON d.id=a.department_id
            LEFT JOIN queues q ON q.appointment_id=a.id
            WHERE (CAST(? AS TEXT) IS NULL OR (a.starts_at>=? AND a.starts_at<?)) AND (CAST(? AS TEXT) IS NULL OR d.name=?) AND
            """+access.visits(permission)+" ORDER BY a.starts_at DESC LIMIT 250",day,day,date==null?null:date.plusDays(1).toString(),department,department));
    }
    public List<Map<String,String>> publicQueue(Session session){
        Access access=auth.access(session).require(VISIT_VIEW);
        return db.read(c->rows(c,"""
                SELECT 'Q-'||q.id AS "Queue",d.name AS "Department",CASE q.status WHEN 'SERVING' THEN 'Now serving' ELSE 'Waiting' END AS "Status"
                FROM queues q JOIN appointments a ON a.id=q.appointment_id JOIN departments d ON d.id=a.department_id
                WHERE q.status IN ('WAITING','SERVING') AND
                """+access.visits(VISIT_VIEW)+" ORDER BY (q.status='SERVING') DESC, q.priority DESC,q.id LIMIT 25"));
    }
    public long checkIn(Session s,long id,int priority){
        Access access=auth.access(s).require(QUEUE_CHECK_IN);
        if(priority<0||priority>3)throw new CareException("Priority must be 0–3, assigned by staff.");
        return db.transaction(c->{
            var current=visit(c,access,QUEUE_CHECK_IN,id);
            if(!current.get("status").equals("SCHEDULED"))throw new CareException("Only scheduled appointments can check in.");
            execute(c,"UPDATE appointments SET status='WAITING' WHERE id=?",id);
            long q=insert(c,"INSERT INTO queues(appointment_id,priority) VALUES(?,?)",id,priority);
            notifyCareTeam(c,current,id,NotificationInbox.Kind.VISIT,"Assigned patient checked in","Open the visit to review the queue and next steps.");
            audit(c,s.userId(),"CHECK_IN",id);return q;
        });
    }
    public void cancel(Session s,long id){
        Access access=auth.access(s).require(APPOINTMENT_CHANGE);
        db.transaction(c->{if(!visit(c,access,APPOINTMENT_CHANGE,id).get("status").equals("SCHEDULED"))throw new CareException("Only a scheduled visit can be cancelled.");
            execute(c,"UPDATE appointments SET status='CANCELLED' WHERE id=?",id);audit(c,s.userId(),"CANCEL_APPOINTMENT",id);return null;});
    }
    public record Vitals(int heartRate,int systolic,int diastolic,BigDecimal temperature,int respiratoryRate,int oxygen,BigDecimal weight,BigDecimal height){
        public Vitals {
            if(heartRate<1||heartRate>350||systolic<1||systolic>350||diastolic<1||diastolic>250||respiratoryRate<1||respiratoryRate>100||oxygen<1||oxygen>100||temperature==null||temperature.compareTo(new BigDecimal("20"))<0||temperature.compareTo(new BigDecimal("50"))>0||weight==null||weight.signum()<=0||weight.compareTo(new BigDecimal("700"))>0||height==null||height.signum()<=0||height.compareTo(new BigDecimal("300"))>0)throw new CareException("Check vital sign units and numeric ranges. No medical interpretation is performed.");
        }
    }
    public void recordVitals(Session s,long id,Vitals v){
        Access access=auth.access(s).require(VITALS_RECORD);
        db.transaction(c->{
            String status=visit(c,access,VITALS_RECORD,id).get("status");if(!Set.of("WAITING","IN_CONSULTATION").contains(status))throw new CareException("Check in the patient before recording vital signs.");
            execute(c,"INSERT INTO vital_signs(appointment_id,author_id,heart_rate,systolic,diastolic,temperature,respiratory_rate,oxygen,weight,height) VALUES(?,?,?,?,?,?,?,?,?,?)",id,s.userId(),v.heartRate(),v.systolic(),v.diastolic(),v.temperature().toPlainString(),v.respiratoryRate(),v.oxygen(),v.weight().toPlainString(),v.height().toPlainString());audit(c,s.userId(),"RECORD_VITALS",id);return null;
        });
    }
    public long callNext(Session s){
        Access access=auth.access(s).require(QUEUE_CALL);
        return db.transaction(c->{
            if(number(c,"SELECT count(*) FROM appointments a WHERE status='IN_CONSULTATION' AND "+access.visits(QUEUE_CALL))>0)throw new CareException("Complete the current consultation first.");
            record Entry(long visit,long queue,int priority){}
            Queue<Entry> waiting=new PriorityQueue<>(Comparator.comparingInt(Entry::priority).reversed().thenComparingLong(Entry::queue));
            rows(c,"SELECT a.id,q.id AS queue,q.priority FROM appointments a JOIN queues q ON q.appointment_id=a.id WHERE a.status='WAITING' AND "+access.visits(QUEUE_CALL)).forEach(r->waiting.add(new Entry(Long.parseLong(r.get("id")),Long.parseLong(r.get("queue")),Integer.parseInt(r.get("priority")))));
            if(waiting.isEmpty())throw new CareException("There are no waiting patients assigned to you.");
            long id=waiting.remove().visit();execute(c,"UPDATE appointments SET status='IN_CONSULTATION' WHERE id=?",id);execute(c,"UPDATE queues SET status='SERVING' WHERE appointment_id=?",id);audit(c,s.userId(),"CALL_NEXT",id);return id;
        });
    }
    private void charge(Connection c,long visit,Billable item,String key)throws Exception{
        long cents=item.charge().movePointRight(2).longValueExact();
        execute(c,"INSERT INTO invoice_items(invoice_id,description,amount_cents,source_key) SELECT id,?,?,? FROM invoices WHERE appointment_id=?",item.description(),cents,key,visit);
    }
    public void consult(Session s,long id,String symptoms,String diagnosis,String notes,boolean medicine,boolean laboratory){
        consult(s,id,symptoms,diagnosis,notes,medicine?1L:null,2,laboratory);
    }
    public void consult(Session s,long id,String symptoms,String diagnosis,String notes,Long medicineId,int units,boolean laboratory){
        Access access=auth.access(s).require(CONSULTATION_SIGN);
        if(medicineId!=null&&(units<1||units>1_000_000))throw new CareException("Enter a positive quantity for the selected medicine.");
        String sy=required(symptoms,"Symptoms"),di=required(diagnosis,"Doctor-entered diagnosis"),no=required(notes,"Notes");
        db.transaction(c->{
            if(!visit(c,access,CONSULTATION_SIGN,id).get("status").equals("IN_CONSULTATION"))throw new CareException("Call this patient before completing the consultation.");
            if(number(c,"SELECT count(*) FROM vital_signs WHERE appointment_id=?",id)==0)throw new CareException("Ask the assigned nurse to record vital signs first.");
            execute(c,"INSERT INTO consultations(appointment_id,author_id,symptoms,diagnosis,notes) VALUES(?,?,?,?,?)",id,s.userId(),sy,di,no);
            charge(c,id,new Charges.Consultation(),"consultation:"+id);
            if(medicineId!=null){
                if(number(c,"SELECT count(*) FROM medicines WHERE id=?",medicineId)!=1)throw new CareException("Select a medicine from the catalog.");
                execute(c,"INSERT INTO prescriptions(appointment_id,author_id,medicine_id,quantity,instructions) VALUES(?,?,?,?,'Educational demonstration only; no clinical dosage')",id,s.userId(),medicineId,units);
            }
            if(laboratory){
                long request=insert(c,"INSERT INTO laboratory_requests(appointment_id,test_id,author_id) VALUES(?,1,?)",id,s.userId());
                charge(c,id,new Charges.Laboratory(BigDecimal.valueOf(number(c,"SELECT price_cents FROM laboratory_tests WHERE id=1"),2)),"laboratory:"+request);
            }
            execute(c,"UPDATE appointments SET status='CONSULTED' WHERE id=?",id);execute(c,"UPDATE queues SET status='DONE' WHERE appointment_id=?",id);audit(c,s.userId(),"COMPLETE_CONSULTATION",id);return null;
        });
    }
    public void releaseLab(Session s,long id,String result){
        Access access=auth.access(s).require(LAB_RELEASE);String value=required(result,"Fictional laboratory result");
        db.transaction(c->{var current=visit(c,access,LAB_RELEASE,id);
            var pending=rows(c,"SELECT id FROM laboratory_requests WHERE appointment_id=? AND status='PENDING'",id);
            if(pending.isEmpty())throw new CareException("No pending laboratory request for this visit.");
            for(var r:pending){long request=Long.parseLong(r.get("id"));execute(c,"INSERT INTO laboratory_results(request_id,author_id,result) VALUES(?,?,?)",request,s.userId(),value);execute(c,"UPDATE laboratory_requests SET status='RELEASED' WHERE id=?",request);}
            notifyCareTeam(c,current,id,NotificationInbox.Kind.LAB,"Laboratory result released","Open the visit or patient chart to review the result.");
            audit(c,s.userId(),"RELEASE_LAB",id);return null;});
    }

    private static void notifyCareTeam(Connection c,Map<String,String> visit,long id,NotificationInbox.Kind kind,String title,String detail)throws Exception {
        for(String recipient:new LinkedHashSet<>(List.of(visit.get("doctor_id"),visit.get("nurse_id"))))
            NotificationInbox.add(c,Long.parseLong(recipient),kind,id,title,detail);
    }
    public void dispense(Session s,long id){
        Access access=auth.access(s).require(PHARMACY_DISPENSE);
        db.transaction(c->{visit(c,access,PHARMACY_DISPENSE,id);
            var pending=rows(c,"SELECT * FROM prescriptions WHERE appointment_id=? AND status='PENDING'",id);
            if(pending.isEmpty())throw new CareException("No pending prescription for this visit.");
            for(var p:pending){
                int quantity=Integer.parseInt(p.get("quantity"));long prescription=Long.parseLong(p.get("id"));
                var batches=rows(c,"SELECT * FROM medicine_batches WHERE medicine_id=? AND stock>=? AND expires_on>=? ORDER BY expires_on,id LIMIT 1",p.get("medicine_id"),quantity,LocalDate.now().toString());
                if(batches.isEmpty())throw new CareException("Insufficient unexpired stock. Nothing was dispensed or charged.");
                var batch=batches.getFirst();long batchId=Long.parseLong(batch.get("id"));
                if(execute(c,"UPDATE medicine_batches SET stock=stock-? WHERE id=? AND stock>=?",quantity,batchId,quantity)!=1)throw new CareException("Stock changed. Please refresh and try again.");
                execute(c,"INSERT INTO inventory_transactions(batch_id,prescription_id,actor_id,quantity) VALUES(?,?,?,?)",batchId,prescription,s.userId(),quantity);
                charge(c,id,new Charges.Medicine(BigDecimal.valueOf(Long.parseLong(batch.get("price_cents")),2),quantity),"prescription:"+prescription);
                execute(c,"UPDATE prescriptions SET status='DISPENSED' WHERE id=?",prescription);
            }audit(c,s.userId(),"DISPENSE",id);return null;});
    }
    private long balanceCents(Connection c,long id)throws Exception{
        return number(c,"SELECT COALESCE(sum(amount_cents),0) FROM invoice_items WHERE invoice_id=(SELECT id FROM invoices WHERE appointment_id=?)",id)-number(c,"SELECT COALESCE(sum(amount_cents),0) FROM payments WHERE invoice_id=(SELECT id FROM invoices WHERE appointment_id=?)",id);
    }
    public String pay(Session s,long id,BigDecimal amount){
        Access access=auth.access(s).require(PAYMENT_RECORD);
        final long cents;try{cents=amount.movePointRight(2).longValueExact();}catch(Exception e){throw new CareException("Enter a peso amount with at most two decimal places.");}
        return db.transaction(c->{
            if(!visit(c,access,PAYMENT_RECORD,id).get("status").equals("CONSULTED"))throw new CareException("Complete the consultation before payment.");
            if(cents<=0||cents>balanceCents(c,id))throw new CareException("Payment must be positive and cannot exceed the balance.");
            String reference="SIM-"+UUID.randomUUID();
            long payment=insert(c,"INSERT INTO payments(invoice_id,actor_id,amount_cents,reference) SELECT id,?,?,? FROM invoices WHERE appointment_id=?",s.userId(),cents,reference,id);
            audit(c,s.userId(),"SIMULATED_PAYMENT",id);return receipt(c,payment);
        });
    }
    private String receipt(Connection c,long payment)throws Exception{
        var r=rows(c,"SELECT p.*,i.appointment_id FROM payments p JOIN invoices i ON i.id=p.invoice_id WHERE p.id=?",payment).getFirst();
        return "CareOS — SIMULATED PAYMENT RECEIPT\nNot valid for real payment\nReceipt: "+r.get("reference")+"\nVisit: "+r.get("appointment_id")+"\nPaid: PHP "+BigDecimal.valueOf(Long.parseLong(r.get("amount_cents")),2)+"\nRecorded (UTC): "+r.get("created_at")+"\nCashier account: "+r.get("actor_id");
    }
    public void completeVisit(Session s,long id){
        Access access=auth.access(s).require(VISIT_CLOSE);
        db.transaction(c->{
            if(!visit(c,access,VISIT_CLOSE,id).get("status").equals("CONSULTED"))throw new CareException("Only a consulted visit can be completed.");
            if(balanceCents(c,id)!=0 || number(c,"SELECT count(*) FROM prescriptions WHERE appointment_id=? AND status='PENDING'",id)>0 || number(c,"SELECT count(*) FROM laboratory_requests WHERE appointment_id=? AND status='PENDING'",id)>0)throw new CareException("Resolve pending prescriptions, laboratory tests, and the balance before completing the visit.");
            execute(c,"UPDATE appointments SET status='COMPLETED' WHERE id=?",id);audit(c,s.userId(),"COMPLETE_VISIT",id);return null;
        });
    }
    public String bill(Session s,long id){
        Access access=auth.access(s).require(BILL_VIEW);return db.read(c->{visit(c,access,BILL_VIEW,id);StringBuilder b=new StringBuilder("SIMULATED BILL · Visit "+id+"\n\n");
            rows(c,"SELECT description,amount_cents FROM invoice_items WHERE invoice_id=(SELECT id FROM invoices WHERE appointment_id=?)",id).forEach(r->b.append(r.get("description")).append(" · PHP ").append(BigDecimal.valueOf(Long.parseLong(r.get("amount_cents")),2)).append('\n'));
            b.append("\nOutstanding: PHP ").append(BigDecimal.valueOf(balanceCents(c,id),2)).append("\n\nPayment receipts\n");
            for(var r:rows(c,"SELECT p.id FROM payments p JOIN invoices i ON i.id=p.invoice_id WHERE i.appointment_id=? ORDER BY p.id",id))b.append(receipt(c,Long.parseLong(r.get("id")))).append("\n\n");return b.toString();});
    }
    public List<Map<String,String>> timeline(Session s,long id){
        Access access=auth.access(s).require(CLINICAL_VIEW);
        return db.transaction(c->{var a=visit(c,access,CLINICAL_VIEW,id);audit(c,s.userId(),"READ_CLINICAL",id);long patient=Long.parseLong(a.get("patient_id"));
            List<Map<String,String>> result=new ArrayList<>();
            result.addAll(rows(c,"SELECT created_at AS \"Time\",'Patient profile' AS \"Event\",name||' | DOB '||dob||' | Allergies: '||allergies AS \"Detail\",'Registration' AS \"Author\" FROM patients WHERE id=?",patient));
            String historyScope=" WHERE a.patient_id=? AND "+access.visits(CLINICAL_VIEW);
            result.addAll(rows(c,"SELECT v.created_at AS \"Time\",'Vital signs' AS \"Event\",'HR '||v.heart_rate||' | BP '||v.systolic||'/'||v.diastolic||' | Temp '||v.temperature||' | RR '||v.respiratory_rate||' | SpO2 '||v.oxygen||'% | kg '||v.weight||' | cm '||v.height AS \"Detail\",u.username AS \"Author\" FROM vital_signs v JOIN appointments a ON a.id=v.appointment_id JOIN users u ON u.id=v.author_id"+historyScope,patient));
            result.addAll(rows(c,"SELECT co.created_at AS \"Time\",'Consultation' AS \"Event\",co.symptoms||' | '||co.diagnosis||' | '||co.notes AS \"Detail\",u.username AS \"Author\" FROM consultations co JOIN appointments a ON a.id=co.appointment_id JOIN users u ON u.id=co.author_id"+historyScope,patient));
            result.addAll(rows(c,"SELECT r.created_at AS \"Time\",'Released laboratory result' AS \"Event\",r.result AS \"Detail\",u.username AS \"Author\" FROM laboratory_results r JOIN laboratory_requests lr ON lr.id=r.request_id JOIN appointments a ON a.id=lr.appointment_id JOIN users u ON u.id=r.author_id"+historyScope,patient));
            result.addAll(rows(c,"SELECT pr.created_at AS \"Time\",'Prescription' AS \"Event\",m.name||' | quantity '||pr.quantity||' | '||pr.status||' | '||pr.instructions AS \"Detail\",u.username AS \"Author\" FROM prescriptions pr JOIN medicines m ON m.id=pr.medicine_id JOIN appointments a ON a.id=pr.appointment_id JOIN users u ON u.id=pr.author_id"+historyScope,patient));
            result.sort(Comparator.comparing(r->r.get("Time")));return List.copyOf(result);});
    }
    public List<Map<String,String>> worklist(Session s,Permission permission){
        Access access=auth.access(s).require(permission);
        return db.read(c->switch(permission){
            case PHARMACY_VIEW -> rows(c,"SELECT pr.id AS \"Prescription\",pr.appointment_id AS \"Visit\",m.name AS \"Medicine\",pr.quantity AS \"Quantity\",pr.status AS \"Status\" FROM prescriptions pr JOIN appointments a ON a.id=pr.appointment_id JOIN medicines m ON m.id=pr.medicine_id WHERE "+access.visits(permission)+" ORDER BY pr.id DESC LIMIT 250");
            case LAB_VIEW -> rows(c,"SELECT lr.appointment_id AS \"Visit\",t.name AS \"Test\",lr.status AS \"Status\" FROM laboratory_requests lr JOIN appointments a ON a.id=lr.appointment_id JOIN laboratory_tests t ON t.id=lr.test_id WHERE "+access.visits(permission)+" ORDER BY lr.id DESC LIMIT 250");
            case AUDIT_VIEW -> {access.requireHospital(permission);yield rows(c,"SELECT l.created_at AS \"Time\",u.username AS \"Actor\",l.action AS \"Action\",l.entity_id AS \"Entity\" FROM audit_logs l LEFT JOIN users u ON u.id=l.actor_id ORDER BY l.id DESC LIMIT 200");}
            case WORKFORCE_VIEW -> {access.requireHospital(permission);yield rows(c,"SELECT e.id AS \"Employee\",e.name AS \"Name\",d.name AS \"Department\",u.username AS \"Account\",CASE u.active WHEN 1 THEN 'Active' ELSE 'Inactive' END AS \"Status\" FROM employees e JOIN users u ON u.id=e.id JOIN departments d ON d.id=e.department_id ORDER BY e.name");}
            default -> throw new CareException("This worklist is unavailable.");
        });
    }

    public List<Map<String,String>> inventory(Session s){
        auth.access(s).requireHospital(INVENTORY_VIEW);
        return db.read(c->rows(c,"SELECT m.name AS \"Medicine\",b.batch_number AS \"Batch\",b.expires_on AS \"Expires\",b.stock AS \"Stock\",printf('PHP %.2f',b.price_cents/100.0) AS \"Price\" FROM medicine_batches b JOIN medicines m ON m.id=b.medicine_id ORDER BY m.name LIMIT 250"));
    }

    public List<Map<String,String>> patientEncounters(Session s,long patient){
        Access access=auth.access(s).require(PATIENT_VIEW);
        return db.transaction(c->{
            if(number(c,"SELECT count(*) FROM patients p WHERE p.id=? AND "+access.patients(PATIENT_VIEW),patient)==0) throw new CareException("Patient is outside your access scope.");
            audit(c,s.userId(),"READ_PATIENT",patient);
            return rows(c,"SELECT a.id AS \"Visit\",a.starts_at AS \"Appointment\",d.name AS \"Department\",a.status AS \"Status\" FROM appointments a JOIN departments d ON d.id=a.department_id WHERE a.patient_id=? AND "+access.visits(VISIT_VIEW)+" ORDER BY a.starts_at DESC LIMIT 250",patient);
        });
    }

    public void reschedule(Session session,long id,LocalDateTime slot){
        Access access=auth.access(session).require(APPOINTMENT_CHANGE);
        if(slot==null || slot.isBefore(LocalDateTime.now()) || slot.getMinute()%30!=0 || slot.getSecond()!=0 || slot.getNano()!=0) throw new CareException("Choose a future half-hour slot.");
        db.transaction(c->{
            var appointment=visit(c,access,APPOINTMENT_CHANGE,id);
            if(!"SCHEDULED".equals(appointment.get("status"))) throw new CareException("Only scheduled appointments can be rescheduled.");
            if(number(c,"SELECT count(*) FROM appointments WHERE id<>? AND (doctor_id=? OR patient_id=?) AND starts_at=? AND status<>'CANCELLED'",id,appointment.get("doctor_id"),appointment.get("patient_id"),slot.toString())>0) throw new CareException("This doctor or patient already has an appointment in that slot.");
            execute(c,"UPDATE appointments SET starts_at=? WHERE id=?",slot.toString(),id);
            audit(c,session.userId(),"RESCHEDULE_APPOINTMENT",id);
            return null;
        });
    }
}
