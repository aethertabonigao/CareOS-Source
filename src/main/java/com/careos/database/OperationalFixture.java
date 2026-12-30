package com.careos.database;

import java.sql.Connection;
import java.time.LocalDate;
import static com.careos.repository.Store.*;

/** Linked synthetic records for a new workstation. Existing databases bypass this fixture. */
final class OperationalFixture {
    private static final String[] PEOPLE={"Alina Marquez","Nico Rosales","Inez Pascual","Marco Velasco",
        "Tessa Soriano","Rafael Gamboa","Celia Navarro","Luca Villanueva","Dara Manalo","Enzo Reyes"};
    private OperationalFixture(){}

    static void seedInpatient(Connection c)throws Exception {
        String admitted=java.time.Instant.now().minusSeconds(3600*7).toString();
        long id=insert(c,"""
                INSERT INTO admissions(patient_id,source_visit_id,doctor_id,status,admitted_at)
                SELECT patient_id,id,doctor_id,'ADMITTED',? FROM appointments WHERE status='COMPLETED' ORDER BY id DESC LIMIT 1
                """,admitted);
        execute(c,"INSERT INTO room_stays(admission_id,bed_id,start_at,rate_cents) SELECT ?,id,?,rate_cents FROM beds WHERE id=11",id,admitted);
    }

    static void seed(Connection c) throws Exception {
        execute(c,"INSERT INTO departments VALUES(4,'Ambulatory Care'),(5,'Family Medicine')");
        for(int i=0;i<PEOPLE.length;i++)execute(c,"INSERT INTO patients(id,name,dob,contact,allergies) VALUES(?,?,?,?,?)",
                i+3,PEOPLE[i],LocalDate.of(1972+i*3,1+i%12,8+i).toString(),"Synthetic contact","No allergy recorded");
        LocalDate today=LocalDate.now();
        int[] daily={5,8,4,9,7,6,5};
        for(int day=0;day<daily.length;day++){
            LocalDate date=today.minusDays(daily.length-day-1L);
            for(int slot=0;slot<daily[day];slot++){
                boolean historical=day<daily.length-1;
                boolean completed=historical&&slot<daily[day]-2;
                boolean consulted=historical&&slot==daily[day]-2&&day%3!=2;
                boolean waiting=day==daily.length-1&&slot<3;
                String state=completed?"COMPLETED":consulted?"CONSULTED":waiting?"WAITING":historical?"CANCELLED":"SCHEDULED";
                int department=slot%4==0?4:slot%3==0?5:1;
                long visit=insert(c,"INSERT INTO appointments(patient_id,doctor_id,nurse_id,department_id,starts_at,status) VALUES(?,2,3,?,?,?)",
                        3+(day+slot)%PEOPLE.length,department,date.atTime(8,0).plusMinutes(slot*30L).toString(),state);
                long invoice=insert(c,"INSERT INTO invoices(appointment_id) VALUES(?)",visit);
                if(waiting||completed||consulted)execute(c,"INSERT INTO queues(appointment_id,priority,status,created_at) VALUES(?,?,?,?)",visit,waiting?slot:0,waiting?"WAITING":"DONE",date+" 08:00:00");
                if(completed||consulted){
                    execute(c,"INSERT INTO vital_signs(appointment_id,author_id,heart_rate,systolic,diastolic,temperature,respiratory_rate,oxygen,weight,height,created_at) VALUES(?,3,76,118,78,'36.6',16,98,'61','167',?)",visit,date+" 08:15:00");
                    execute(c,"INSERT INTO consultations(appointment_id,author_id,symptoms,diagnosis,notes,created_at) VALUES(?,2,'Synthetic follow-up','Synthetic follow-up record','Completed fictional outpatient encounter',?)",visit,date+" 08:45:00");
                    execute(c,"INSERT INTO invoice_items(invoice_id,description,amount_cents,source_key) VALUES(?,'Consultation',50000,?)",invoice,"consultation:"+visit);
                    if(completed)execute(c,"INSERT INTO payments(invoice_id,actor_id,amount_cents,reference,created_at) VALUES(?,6,50000,?,?)",invoice,"SIM-FIXTURE-"+visit,date+" 09:00:00");
                }
            }
        }
    }
}
