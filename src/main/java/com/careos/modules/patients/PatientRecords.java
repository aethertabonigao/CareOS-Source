package com.careos.modules.patients;

import com.careos.database.Database;
import com.careos.exception.CareException;
import com.careos.security.*;
import java.time.LocalDate;
import java.util.*;
import static com.careos.repository.Store.*;
import static com.careos.security.Permission.*;

public final class PatientRecords implements com.careos.remote.Workspace.Charts {
    public record Chart(long id,String name,String mrn,LocalDate birthDate,String contact,
                        String allergies,boolean canMemo,Map<String,List<Map<String,String>>> sections) {}
    private final Database db;
    private final AuthenticationService auth;

    public PatientRecords(Database db,AuthenticationService auth){this.db=db;this.auth=auth;}

    public long patientForEncounter(Session session,long encounter){
        Access access=auth.access(session).require(PATIENT_VIEW).require(VISIT_VIEW);
        long patient=db.read(c->number(c,"SELECT p.id FROM appointments a JOIN patients p ON p.id=a.patient_id WHERE a.id=? AND "+access.visits(VISIT_VIEW)+" AND "+access.patients(PATIENT_VIEW),encounter));
        if(patient==0)throw new CareException("This patient record is outside your access scope.");
        return patient;
    }

    public Chart open(Session session,long patient){
        Access access=auth.access(session).require(PATIENT_VIEW);
        return db.transaction(c->{
            var people=rows(c,"SELECT p.* FROM patients p WHERE p.id=? AND "+access.patients(PATIENT_VIEW),patient);
            if(people.isEmpty())throw new CareException("This patient record is outside your access scope.");
            var row=people.getFirst();
            boolean canMemo=number(c,"SELECT count(*) FROM patients p WHERE p.id=? AND "+access.patients(PATIENT_MEMO),patient)>0;
            boolean clinical=number(c,"SELECT count(*) FROM patients p WHERE p.id=? AND "+access.patients(CLINICAL_VIEW),patient)>0;
            Map<String,List<Map<String,String>>> sections=new LinkedHashMap<>();
            if(access.allows(VISIT_VIEW))sections.put("Encounters",rows(c,"""
                    SELECT a.id AS "Visit",a.starts_at AS "Appointment",d.name AS "Department",doc.name AS "Physician",n.name AS "Nurse",a.status AS "Status"
                    FROM appointments a JOIN departments d ON d.id=a.department_id JOIN employees doc ON doc.id=a.doctor_id
                    JOIN employees n ON n.id=a.nurse_id WHERE a.patient_id=? AND
                    """+access.visits(VISIT_VIEW)+" ORDER BY a.starts_at DESC LIMIT 250",patient));
            if(clinical){
                String filter=" WHERE a.patient_id=? AND "+access.visits(CLINICAL_VIEW);
                sections.put("Clinical notes",rows(c,"""
                        SELECT co.created_at AS "Recorded",co.appointment_id AS "Visit",u.username AS "Author",co.symptoms AS "Symptoms",
                        co.diagnosis AS "Diagnosis",co.notes AS "Notes" FROM consultations co JOIN appointments a ON a.id=co.appointment_id
                        JOIN users u ON u.id=co.author_id
                        """+filter+" ORDER BY co.id DESC LIMIT 250",patient));
                sections.put("Vital signs",rows(c,"""
                        SELECT v.created_at AS "Recorded",v.appointment_id AS "Visit",u.username AS "Author",v.heart_rate AS "Heart rate",
                        v.systolic||'/'||v.diastolic AS "Blood pressure",v.temperature AS "Temperature °C",v.respiratory_rate AS "Respiration",
                        v.oxygen AS "Oxygen %",v.weight AS "Weight kg",v.height AS "Height cm"
                        FROM vital_signs v JOIN appointments a ON a.id=v.appointment_id JOIN users u ON u.id=v.author_id
                        """+filter+" ORDER BY v.id DESC LIMIT 250",patient));
                sections.put("Laboratory",rows(c,"""
                        SELECT lr.created_at AS "Requested",lr.appointment_id AS "Visit",t.name AS "Test",lr.status AS "Status",
                        res.result AS "Result",res.created_at AS "Released",u.username AS "Released by" FROM laboratory_requests lr
                        JOIN appointments a ON a.id=lr.appointment_id JOIN laboratory_tests t ON t.id=lr.test_id
                        LEFT JOIN laboratory_results res ON res.request_id=lr.id LEFT JOIN users u ON u.id=res.author_id
                        """+filter+" ORDER BY lr.id DESC LIMIT 250",patient));
                sections.put("Prescriptions",rows(c,"""
                        SELECT pr.created_at AS "Recorded",pr.appointment_id AS "Visit",m.name AS "Medicine",pr.quantity AS "Quantity",
                        pr.instructions AS "Instructions",pr.status AS "Status",u.username AS "Author" FROM prescriptions pr
                        JOIN appointments a ON a.id=pr.appointment_id JOIN medicines m ON m.id=pr.medicine_id
                        JOIN users u ON u.id=pr.author_id
                        """+filter+" ORDER BY pr.id DESC LIMIT 250",patient));
            }
            if(access.allows(ADMISSION_VIEW))sections.put("Admissions",rows(c,"""
                    SELECT ad.id AS "Admission",a.id AS "Visit",ad.admitted_at AS "Admitted",ad.discharged_at AS "Discharged",
                    ad.status AS "Status",doc.name AS "Physician",r.name AS "Room",b.label AS "Bed"
                    FROM admissions ad JOIN appointments a ON a.id=ad.source_visit_id JOIN employees doc ON doc.id=ad.doctor_id
                    LEFT JOIN room_stays st ON st.admission_id=ad.id AND st.end_at IS NULL
                    LEFT JOIN beds b ON b.id=st.bed_id LEFT JOIN rooms r ON r.id=b.room_id WHERE ad.patient_id=? AND
                    """+access.visits(ADMISSION_VIEW)+" ORDER BY ad.id DESC LIMIT 250",patient));
            if(access.allows(BILL_VIEW))sections.put("Billing",rows(c,"""
                    SELECT i.id AS "Invoice",a.id AS "Visit",a.starts_at AS "Appointment",
                    printf('PHP %.2f',COALESCE((SELECT sum(amount_cents) FROM invoice_items WHERE invoice_id=i.id),0)/100.0) AS "Charges",
                    printf('PHP %.2f',COALESCE((SELECT sum(amount_cents) FROM payments WHERE invoice_id=i.id),0)/100.0) AS "Paid"
                    FROM invoices i JOIN appointments a ON a.id=i.appointment_id WHERE a.patient_id=? AND
                    """+access.visits(BILL_VIEW)+" ORDER BY i.id DESC LIMIT 250",patient));
            if(canMemo)sections.put("Memos",rows(c,"""
                    SELECT m.created_at AS "Recorded",e.name AS "Author",m.body AS "Memo" FROM patient_memos m
                    JOIN employees e ON e.id=m.author_id WHERE m.patient_id=? ORDER BY m.id DESC LIMIT 250
                    """,patient));
            audit(c,session.userId(),"READ_PATIENT_CHART",patient);
            return new Chart(patient,row.get("name"),row.get("mrn"),LocalDate.parse(row.get("dob")),row.get("contact"),clinical?row.get("allergies"):null,canMemo,Collections.unmodifiableMap(sections));
        });
    }

    public long addMemo(Session session,long patient,String text){
        Access access=auth.access(session).require(PATIENT_VIEW).require(PATIENT_MEMO);
        String memo=text==null?"":text.strip();
        if(memo.isBlank()||memo.length()>2000)throw new CareException("Enter a memo between 1 and 2,000 characters.");
        return db.transaction(c->{
            if(number(c,"SELECT count(*) FROM patients p WHERE p.id=? AND "+access.patients(PATIENT_VIEW)+" AND "+access.patients(PATIENT_MEMO),patient)==0)
                throw new CareException("You do not have permission to leave a memo on this patient record.");
            long memoId=insert(c,"INSERT INTO patient_memos(patient_id,author_id,body) VALUES(?,?,?)",patient,session.userId(),memo);
            audit(c,session.userId(),"ADD_PATIENT_MEMO",patient);
            return memoId;
        });
    }
}
