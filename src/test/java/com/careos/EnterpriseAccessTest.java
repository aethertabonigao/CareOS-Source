package com.careos;

import com.careos.database.Database;
import com.careos.exception.CareException;
import com.careos.modules.administration.AccessAdministration;
import com.careos.modules.dashboard.DashboardService;
import com.careos.modules.dashboard.WorkspacePreferences;
import com.careos.security.*;
import com.careos.service.CareService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;
import static com.careos.repository.Store.*;
import static com.careos.security.Permission.*;
import static org.junit.jupiter.api.Assertions.*;

class EnterpriseAccessTest {
    @TempDir Path folder;
    private Session login(AuthenticationService auth,String account){return auth.login(account,"CareOS-Demo!2026".toCharArray());}

    @Test void migratesVersionOneWithoutChangingClinicalOrFinancialRecords()throws Exception {
        Database db=new TestDatabase(folder.resolve("legacy.db"));
        try(var c=db.open();var sql=c.createStatement();var resource=getClass().getResourceAsStream("/db/schema.sql")){
            for(String statement:new String(resource.readAllBytes(),StandardCharsets.UTF_8).split(";"))if(!statement.isBlank())sql.execute(statement);
            sql.execute("INSERT INTO departments VALUES(1,'General Medicine')");
            sql.execute("INSERT INTO patients(id,name,dob) VALUES(120,'Fictional Migration','1980-05-10')");
            String hash=Passwords.hash("CareOS-Demo!2026".toCharArray());
            execute(c,"INSERT INTO users(id,username,email,password_hash,role,patient_id) VALUES(70,'patient','patient@careos.example',?,'PATIENT',120)",hash);
            execute(c,"INSERT INTO users(id,username,email,password_hash,role) VALUES(40,'doctor','doctor@careos.example',?,'DOCTOR')",hash);
            sql.execute("INSERT INTO employees VALUES(40,'Dr. Migration',1)");
            sql.execute("INSERT INTO appointments VALUES(400,120,40,40,1,'2020-01-01T08:00','COMPLETED')");
            sql.execute("INSERT INTO consultations(appointment_id,author_id,symptoms,diagnosis,notes) VALUES(400,40,'Synthetic','Synthetic','Original signed notes')");
            sql.execute("INSERT INTO invoices VALUES(11,400)");
            sql.execute("INSERT INTO payments(invoice_id,actor_id,amount_cents,reference) VALUES(11,40,50000,'SIM-ORIGINAL')");
            audit(c,70,"LOGIN",70);
        }
        db.initialize(true);db.initialize(true);
        db.read(c->{
            assertEquals(10,number(c,"SELECT max(version) FROM schema_version"));
            assertEquals(120,number(c,"SELECT id FROM patients WHERE mrn='MRN-000120'"));
            assertEquals(0,number(c,"SELECT active FROM users WHERE id=70"));
            assertEquals(1,number(c,"SELECT count(*) FROM audit_logs WHERE actor_id=70"));
            assertEquals(1,number(c,"SELECT count(*) FROM consultations WHERE notes='Original signed notes'"));
            assertEquals(50000,number(c,"SELECT amount_cents FROM payments WHERE reference='SIM-ORIGINAL'"));
            assertTrue(rows(c,"PRAGMA foreign_key_check").isEmpty());return null;
        });
        AuthenticationService auth=new AuthenticationService(db);
        assertThrows(CareException.class,()->login(auth,"patient"));
        assertTrue(auth.access(login(auth,"doctor")).allows(CLINICAL_VIEW));
    }

    @Test void oneSessionGainsAndLosesSecondRoleAndActionScopesStaySeparate(){
        Database db=new TestDatabase(folder.resolve("permissions.db"));db.initialize();
        AuthenticationService auth=new AuthenticationService(db);CareService care=new CareService(db,auth);
        AccessAdministration admin=new AccessAdministration(db,auth);
        Session manager=login(auth,"administrator"),doctor=login(auth,"doctor"),clerk=login(auth,"receptionist");
        long cashier=admin.catalog(manager).roles().stream().filter(r->r.code().equals("CASHIER")).findFirst().orElseThrow().id();
        long privateVisit=care.book(clerk,1,2,LocalDate.now().plusDays(3).atTime(8,0));
        db.transaction(c->{execute(c,"UPDATE appointments SET doctor_id=1,nurse_id=1 WHERE id=?",privateVisit);return null;});
        assertThrows(CareException.class,()->care.bill(doctor,privateVisit));
        assertThrows(CareException.class,()->admin.assign(doctor,doctor.userId(),cashier,true));
        admin.assign(manager,doctor.userId(),cashier,true);
        assertTrue(care.bill(doctor,privateVisit).contains("Outstanding"));
        assertThrows(CareException.class,()->care.timeline(doctor,privateVisit));
        admin.assign(manager,doctor.userId(),cashier,false);
        assertThrows(CareException.class,()->care.bill(doctor,privateVisit));
        admin.duplicate(manager,cashier,"Billing reviewer");
        var reviewer=admin.catalog(manager).roles().stream().filter(r->r.name().equals("Billing reviewer")).findFirst().orElseThrow();
        admin.grant(manager,reviewer.id(),PAYMENT_RECORD,Access.Scope.HOSPITAL,false);
        admin.assign(manager,doctor.userId(),reviewer.id(),true);
        assertTrue(auth.access(doctor).allows(BILL_VIEW));
        assertFalse(auth.access(doctor).allows(PAYMENT_RECORD));
    }

    @Test void dashboardReflectsAuthorizedRecordsAndAppointmentChanges(){
        Database db=new TestDatabase(folder.resolve("dashboard.db"));db.initialize();
        AuthenticationService auth=new AuthenticationService(db);CareService care=new CareService(db,auth);
        DashboardService dashboard=new DashboardService(db,auth);
        Session clerk=login(auth,"receptionist"),lab=login(auth,"lab");
        assertEquals(1,dashboard.load(clerk,7).waiting());
        assertEquals(0,dashboard.load(lab,7).waiting());
        assertThrows(CareException.class,()->care.reschedule(clerk,1,LocalDate.now().plusDays(2).atTime(9,0)));
        care.reschedule(clerk,2,LocalDate.now().plusDays(2).atTime(10,0));
        care.checkIn(clerk,2,3);
        var updated=dashboard.load(clerk,7);
        assertEquals(2,updated.waiting());
        assertEquals("2",updated.queue().getFirst().get("Visit"));
        var anonymous=care.publicQueue(clerk);
        assertEquals(java.util.Set.of("Queue","Department","Status"),anonymous.getFirst().keySet());
        assertTrue(care.publicQueue(lab).isEmpty());
    }

    @Test void workspacePreferencesPersistAndRemainEmployeeSpecific(){
        Path path=folder.resolve("preferences.db");Database first=new TestDatabase(path);first.initialize();
        AuthenticationService auth=new AuthenticationService(first);
        WorkspacePreferences Settings=new WorkspacePreferences(first,auth);
        Settings.save(login(auth,"receptionist"),new WorkspacePreferences.Settings(false,true,java.util.Set.of("Visits"),java.util.List.of("Overview"),true));
        Database reopened=new TestDatabase(path);reopened.initialize();AuthenticationService newAuth=new AuthenticationService(reopened);
        WorkspacePreferences loaded=new WorkspacePreferences(reopened,newAuth);
        var saved=loaded.load(login(newAuth,"receptionist"));
        assertFalse(saved.dark());assertTrue(saved.reducedMotion());assertTrue(saved.compactNav());assertEquals(java.util.Set.of("Visits"),saved.pinned());
        assertTrue(loaded.load(login(newAuth,"doctor")).pinned().isEmpty());
    }

    @Test void boundedQueriesAgainstLargeSyntheticDataset(){
        Database db=new TestDatabase(folder.resolve("scale.db"));db.initialize();
        db.transaction(c->{
            execute(c,"""
                    WITH RECURSIVE n(i) AS (VALUES(1) UNION ALL SELECT i+1 FROM n WHERE i<12000)
                    INSERT INTO patients(id,name,dob) SELECT i+10,'Synthetic Patient '||i,'1990-01-01' FROM n
                    """);
            execute(c,"""
                    INSERT INTO appointments(patient_id,doctor_id,nurse_id,department_id,starts_at,status)
                    SELECT p.id,2,3,1,strftime('%Y-%m-%dT%H:%M',?,printf('+%d minutes',p.id*30)),'SCHEDULED'
                    FROM patients p WHERE p.id>=11
                    """,LocalDate.now().minusDays(250).toString());
            execute(c,"INSERT INTO invoices(appointment_id) SELECT id FROM appointments WHERE id>2");return null;
        });
        AuthenticationService auth=new AuthenticationService(db);CareService care=new CareService(db,auth);
        DashboardService dashboard=new DashboardService(db,auth);Session administrator=login(auth,"administrator");
        long start=System.nanoTime();
        assertEquals(100,care.patients(administrator,"Synthetic").size());
        assertEquals(250,care.visits(administrator).size());
        assertEquals(30,dashboard.load(administrator,30).days().size());
        System.out.println("12,000-patient/encounter fixture, directory + visits + dashboard: "+java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)+" ms");
    }
}
