package com.careos.modules.inpatient;

import com.careos.database.Database;
import com.careos.exception.CareException;
import com.careos.model.Charges;
import com.careos.security.*;
import java.math.BigDecimal;
import java.sql.Connection;
import java.time.*;
import java.util.*;
import static com.careos.repository.Store.*;
import static com.careos.security.Permission.*;

public final class InpatientService implements com.careos.remote.Workspace.Inpatient {
    public record Bed(long id,String building,String floor,String room,String kind,String label,String status,int x,int y,long rateCents,boolean roomOpen) {
        public boolean assignable(){return roomOpen&&status.equals("AVAILABLE");}
        @Override public String toString(){return room+" / "+label+"  ·  "+status;}
    }
    public record Statement(BigDecimal total,BigDecimal paid,BigDecimal outstanding,List<Map<String,String>> items,List<Map<String,String>> payments) {}
    private final Database db;
    private final AuthenticationService auth;
    private final Clock clock;
    public InpatientService(Database db,AuthenticationService auth){this(db,auth,Clock.systemUTC());}
    public InpatientService(Database db,AuthenticationService auth,Clock clock){this.db=db;this.auth=auth;this.clock=clock;}

    public List<Bed> beds(Session session){
        auth.access(session).requireHospital(BED_VIEW);
        return db.read(c->readBeds(c,null).values().stream().flatMap(List::stream).toList());
    }

    static Map<Long,List<Bed>> readBeds(Connection c,Long branch)throws Exception{
        Map<Long,List<Bed>> byRoom=new LinkedHashMap<>();
        for(var r:rows(c,"""
                SELECT b.id,r.id AS room_id,bl.name AS building,f.name AS floor,r.name AS room,r.kind,b.label,r.x,r.y,
                    b.rate_cents,r.operational_status,
                    CASE WHEN rs.id IS NOT NULL THEN 'OCCUPIED' ELSE b.availability END AS status
                FROM beds b JOIN rooms r ON r.id=b.room_id JOIN floors f ON f.id=r.floor_id JOIN buildings bl ON bl.id=f.building_id
                LEFT JOIN room_stays rs ON rs.bed_id=b.id AND rs.end_at IS NULL
                WHERE (CAST(? AS INTEGER) IS NULL OR bl.branch_id=?) ORDER BY bl.id,f.level,r.name,b.label
                """,branch,branch)){
            var bed=new Bed(Long.parseLong(r.get("id")),r.get("building"),r.get("floor"),r.get("room"),r.get("kind"),r.get("label"),
                r.get("status"),Integer.parseInt(r.get("x")),Integer.parseInt(r.get("y")),Long.parseLong(r.get("rate_cents")),r.get("operational_status").equals("OPEN"));
            byRoom.computeIfAbsent(Long.parseLong(r.get("room_id")),key->new ArrayList<>()).add(bed);
        }
        byRoom.replaceAll((id,beds)->List.copyOf(beds));
        return byRoom;
    }

    public List<Map<String,String>> admissions(Session session){
        Access access=auth.access(session).require(ADMISSION_VIEW);
        return db.read(c->rows(c,"""
                SELECT ad.id AS "Admission",p.mrn AS MRN,p.name AS "Patient",r.name AS "Room",b.label AS "Bed",ad.status AS "Status",ad.source_visit_id AS "Encounter"
                FROM admissions ad JOIN patients p ON p.id=ad.patient_id JOIN appointments a ON a.id=ad.source_visit_id
                LEFT JOIN room_stays rs ON rs.admission_id=ad.id AND rs.end_at IS NULL LEFT JOIN beds b ON b.id=rs.bed_id
                LEFT JOIN rooms r ON r.id=b.room_id WHERE
                """+access.visits(ADMISSION_VIEW)+" ORDER BY ad.id DESC LIMIT 250"));
    }

    private Map<String,String> admission(Connection c,Access access,Permission permission,long id) throws Exception {
        var records=rows(c,"SELECT ad.*,a.status AS encounter_status FROM admissions ad JOIN appointments a ON a.id=ad.source_visit_id WHERE ad.id=? AND "+access.visits(permission),id);
        if(records.isEmpty())throw new CareException("Admission is outside your access scope.");
        return records.getFirst();
    }

    public long admit(Session session,long visit,long bed){
        Access access=auth.access(session).require(ADMISSION_CREATE);
        return db.transaction(c->{
            var candidates=rows(c,"SELECT a.patient_id,a.doctor_id FROM appointments a WHERE a.id=? AND a.status IN ('CONSULTED','COMPLETED') AND "+access.visits(ADMISSION_CREATE),visit);
            if(candidates.isEmpty())throw new CareException("Select an authorized encounter with a completed consultation.");
            var candidate=candidates.getFirst();String patient=candidate.get("patient_id");
            if(number(c,"SELECT count(*) FROM admissions WHERE source_visit_id=? OR (patient_id=? AND status<>'DISCHARGED')",visit,patient)>0)throw new CareException("An admission already exists for this visit or patient.");
            var start=clock.instant();
            long admission=insert(c,"INSERT INTO admissions(patient_id,source_visit_id,doctor_id,status,admitted_at) VALUES(?,?,?,'ADMITTED',?)",patient,visit,candidate.get("doctor_id"),start.toString());
            occupy(c,admission,bed,start);
            audit(c,session.userId(),"ADMIT_PATIENT",admission);
            return admission;
        });
    }

    private static void occupy(Connection c,long admission,long bed,Instant time)throws Exception {
        var free=rows(c,"""
            SELECT b.rate_cents FROM beds b JOIN rooms r ON r.id=b.room_id
            WHERE b.id=? AND b.availability='AVAILABLE' AND r.operational_status='OPEN'
              AND NOT EXISTS(SELECT 1 FROM room_stays WHERE bed_id=b.id AND end_at IS NULL)
            """,bed);
        if(free.isEmpty())throw new CareException("That bed is no longer available. Refresh and select another bed.");
        execute(c,"INSERT INTO room_stays(admission_id,bed_id,start_at,rate_cents) VALUES(?,?,?,?)",admission,bed,time.toString(),free.getFirst().get("rate_cents"));
    }

    private static Map<String,String> activeStay(Connection c,long id)throws Exception {
        var stay=rows(c,"SELECT * FROM room_stays WHERE admission_id=? AND end_at IS NULL",id);
        if(stay.isEmpty())throw new CareException("This admission has no active room stay.");
        return stay.getFirst();
    }

    private static void postRoomCharge(Connection c,Map<String,String> stay,Instant through)throws Exception {
        long hours=Math.max(0,Duration.between(Instant.parse(stay.get("start_at")),through).toSeconds());
        int days=Math.toIntExact(Math.max(1,(hours+86399)/86400));
        BigDecimal price=BigDecimal.valueOf(Long.parseLong(stay.get("rate_cents")),2);
        long charge=new Charges.Room(price,days).charge().movePointRight(2).longValueExact();
        execute(c,"INSERT INTO hospital_charges(stay_id,amount_cents,charge_days) VALUES(?,?,?)",stay.get("id"),charge,days);
    }

    private static void releaseToCleaning(Connection c,Map<String,String> stay,Instant time)throws Exception {
        execute(c,"UPDATE room_stays SET end_at=? WHERE id=? AND end_at IS NULL",time.toString(),stay.get("id"));
        execute(c,"UPDATE beds SET availability='CLEANING' WHERE id=?",stay.get("bed_id"));
        execute(c,"INSERT INTO cleaning_jobs(bed_id,stay_id) VALUES(?,?)",stay.get("bed_id"),stay.get("id"));
    }

    public void transfer(Session session,long id,long destination){
        Access access=auth.access(session).require(ADMISSION_TRANSFER);
        db.transaction(c->{
            if(!admission(c,access,ADMISSION_TRANSFER,id).get("status").equals("ADMITTED"))throw new CareException("Only active admissions can transfer.");
            var old=activeStay(c,id);if(Long.parseLong(old.get("bed_id"))==destination)throw new CareException("Choose a different bed.");
            Instant now=clock.instant();postRoomCharge(c,old,now);releaseToCleaning(c,old,now);occupy(c,id,destination,now);
            audit(c,session.userId(),"TRANSFER_ADMISSION",id);return null;
        });
    }

    public void prepareDischarge(Session session,long id,String summary){
        Access access=auth.access(session).require(ADMISSION_PREPARE);
        if(summary==null||summary.isBlank()||summary.length()>4000)throw new CareException("Enter a discharge summary (1–4,000 characters).");
        db.transaction(c->{
            if(!admission(c,access,ADMISSION_PREPARE,id).get("status").equals("ADMITTED"))throw new CareException("Discharge planning is only available for active admissions.");
            postRoomCharge(c,activeStay(c,id),clock.instant());
            execute(c,"UPDATE admissions SET status='CLEARANCE',summary=?,summary_author=? WHERE id=?",summary.strip(),session.userId(),id);
            audit(c,session.userId(),"PREPARE_DISCHARGE",id);return null;
        });
    }

    private static Statement statement(Connection c,long id)throws Exception {
        var items=rows(c,"SELECT r.name AS \"Room\",b.label AS \"Bed\",h.charge_days AS \"Days\",h.amount_cents AS \"Centavos\" FROM hospital_charges h JOIN room_stays s ON s.id=h.stay_id JOIN beds b ON b.id=s.bed_id JOIN rooms r ON r.id=b.room_id WHERE s.admission_id=? ORDER BY s.id",id);
        var payments=rows(c,"SELECT reference AS \"Receipt\",amount_cents AS \"Centavos\",created_at AS \"Recorded\" FROM hospital_payments WHERE admission_id=? ORDER BY id",id);
        BigDecimal total=BigDecimal.valueOf(items.stream().mapToLong(r->Long.parseLong(r.get("Centavos"))).sum(),2);
        BigDecimal paid=BigDecimal.valueOf(payments.stream().mapToLong(r->Long.parseLong(r.get("Centavos"))).sum(),2);
        return new Statement(total,paid,total.subtract(paid),items,payments);
    }

    public Statement bill(Session session,long id){
        Access access=auth.access(session).require(ADMISSION_BILL);
        return db.read(c->{admission(c,access,ADMISSION_BILL,id);return statement(c,id);});
    }

    public String pay(Session session,long id,BigDecimal amount){
        Access access=auth.access(session).require(ADMISSION_PAYMENT);
        final long cents;
        try{cents=amount.movePointRight(2).longValueExact();}catch(ArithmeticException|NullPointerException e){throw new CareException("Enter a peso amount with up to two decimals.");}
        return db.transaction(c->{
            if(!admission(c,access,ADMISSION_PAYMENT,id).get("status").equals("CLEARANCE"))throw new CareException("A physician must prepare discharge before room charges can be settled.");
            if(cents<=0||amount.compareTo(statement(c,id).outstanding())>0)throw new CareException("Payment must be positive and at most the outstanding balance.");
            String receipt="SIM-ROOM-"+UUID.randomUUID();
            execute(c,"INSERT INTO hospital_payments(admission_id,actor_id,amount_cents,reference) VALUES(?,?,?,?)",id,session.userId(),cents,receipt);
            audit(c,session.userId(),"PAY_ADMISSION",id);return receipt;
        });
    }

    public void discharge(Session session,long id){
        Access access=auth.access(session).require(ADMISSION_DISCHARGE);
        db.transaction(c->{
            var record=admission(c,access,ADMISSION_DISCHARGE,id);
            if(!record.get("status").equals("CLEARANCE")||!record.get("encounter_status").equals("COMPLETED")||statement(c,id).outstanding().signum()!=0)throw new CareException("Discharge requires a signed summary, completed source encounter and settled room charges.");
            Instant now=clock.instant();releaseToCleaning(c,activeStay(c,id),now);
            execute(c,"UPDATE admissions SET status='DISCHARGED',discharged_at=? WHERE id=?",now.toString(),id);
            audit(c,session.userId(),"DISCHARGE_ADMISSION",id);return null;
        });
    }

    public void clean(Session session,long bed){
        auth.access(session).requireHospital(BED_CLEAN);
        db.transaction(c->{
            if(execute(c,"UPDATE cleaning_jobs SET completed_at=?,completed_by=? WHERE bed_id=? AND completed_at IS NULL",clock.instant().toString(),session.userId(),bed)!=1)throw new CareException("No open cleaning job exists for this bed.");
            execute(c,"UPDATE beds SET availability='AVAILABLE' WHERE id=? AND availability='CLEANING'",bed);
            audit(c,session.userId(),"CLEAN_BED",bed);return null;
        });
    }
}
