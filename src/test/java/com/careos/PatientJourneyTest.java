package com.careos;

import com.careos.database.Database;
import com.careos.exception.CareException;
import com.careos.model.*;
import com.careos.security.*;
import com.careos.service.CareService;
import static com.careos.repository.Store.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import java.math.BigDecimal;
import java.nio.file.*;
import java.time.*;
import java.util.*;

class PatientJourneyTest {
    @TempDir static Path root;
    static Path seeded;
    Database db;AuthenticationService auth;CareService care;
    @BeforeAll static void seed() { seeded=root.resolve("seed.db");new TestDatabase(seeded).initialize(); }
    @BeforeEach void setup() throws Exception {
        Path file=root.resolve(UUID.randomUUID()+".db");Files.copy(seeded,file);
        db=new TestDatabase(file);auth=new AuthenticationService(db);care=new CareService(db,auth);
    }
    Session login(String user){return auth.login(user,"CareOS-Demo!2026".toCharArray());}
    long value(String sql){return db.read(c->number(c,sql));}
    void assess(){care.recordVitals(login("nurse"),1,new CareService.Vitals(80,120,80,new BigDecimal("36.7"),16,98,new BigDecimal("60.2"),new BigDecimal("165")));}
    void consult(boolean orders){assess();Session doctor=login("doctor");assertEquals(1,care.callNext(doctor));care.consult(doctor,1,"Fictional symptom","Fictional finding","Educational notes",orders,orders);}
    @Test void completePatientJourneySurvivesRestart(){
        Session receptionist=login("receptionist");
        long patient=care.register(receptionist,"Rina Demo Rivera",LocalDate.of(2001,4,2),"Fictional contact","None known, fictional");
        long visit=care.book(receptionist,patient,2,LocalDate.now().plusDays(2).atTime(10,0));
        assertTrue(care.checkIn(receptionist,visit,3)>0);
        care.recordVitals(login("nurse"),visit,new CareService.Vitals(80,120,80,new BigDecimal("36.7"),16,98,new BigDecimal("60"),new BigDecimal("165")));
        Session doctor=login("doctor");assertEquals(visit,care.callNext(doctor));care.consult(doctor,visit,"Demo symptoms","Demo diagnosis","Demo plan",true,true);
        care.releaseLab(login("lab"),visit,"Fictional result: educational demonstration");
        care.dispense(login("pharmacist"),visit);
        assertEquals(98,value("SELECT stock FROM medicine_batches WHERE id=1"));
        Session cashier=login("cashier");assertTrue(care.bill(cashier,visit).contains("900.00"));
        assertTrue(care.pay(cashier,visit,new BigDecimal("400.00")).contains("SIM-"));
        assertThrows(CareException.class,()->care.completeVisit(cashier,visit));
        care.pay(cashier,visit,new BigDecimal("500.00"));care.completeVisit(cashier,visit);
        db.initialize();AuthenticationService freshAuth=new AuthenticationService(db);CareService fresh=new CareService(db,freshAuth);
        Session newDoctor=freshAuth.login("doctor","CareOS-Demo!2026".toCharArray());
        assertEquals("COMPLETED",fresh.visits(newDoctor).stream().filter(r->r.get("Visit").equals(Long.toString(visit))).findFirst().orElseThrow().get("Status"));
        assertTrue(fresh.timeline(newDoctor,visit).stream().anyMatch(r->r.get("Event").equals("Released laboratory result")));
        assertEquals(2,value("SELECT count(*) FROM payments"));
        assertEquals(3,value("SELECT count(*) FROM patients"));
    }
    @Test void allEmployeeRolesAuthenticate(){for(Role role:Role.values()){if(role==Role.PATIENT)continue;String name=role==Role.LABORATORY_TECHNICIAN?"lab":role.name().toLowerCase();assertEquals(role,login(name).role());}}
    @Test void emailLoginWorks(){assertEquals(Role.DOCTOR,login("doctor@careos.example").role());}
    @Test void passwordHashUsesRandomSaltAndRejectsIncorrectPassword(){String a=Passwords.hash("test".toCharArray()),b=Passwords.hash("test".toCharArray());assertNotEquals(a,b);assertTrue(Passwords.verify("test".toCharArray(),a));assertFalse(Passwords.verify("wrong".toCharArray(),a));assertFalse(a.contains("test"));}
    @Test void loginRejectsSqlInjection(){assertThrows(CareException.class,()->auth.login("' OR 1=1 --","wrong".toCharArray()));}
    @Test void failuresArePersistedAndLockAccount(){for(int i=0;i<5;i++)assertThrows(CareException.class,()->auth.login("doctor","wrong".toCharArray()));assertThrows(CareException.class,()->login("doctor"));assertEquals(5,value("SELECT failed_attempts FROM users WHERE username='doctor'"));}
    @Test void expiredAndLoggedOutSessionsAreRejected(){
        Session s=login("doctor");auth.logout(s);assertThrows(CareException.class,()->care.visits(s));
        final Instant[] now={Instant.now()};Clock clock=new Clock(){public java.time.ZoneId getZone(){return ZoneOffset.UTC;}public Clock withZone(java.time.ZoneId z){return this;}public Instant instant(){return now[0];}};
        AuthenticationService timed=new AuthenticationService(db,clock);Session exp=timed.login("doctor","CareOS-Demo!2026".toCharArray());now[0]=now[0].plusSeconds(901);assertThrows(CareException.class,()->timed.require(exp));
    }
    @Test void disabledAccountInvalidatesSession(){Session s=login("doctor");db.transaction(c->{execute(c,"UPDATE users SET active=0 WHERE id=2");return null;});assertThrows(CareException.class,()->care.visits(s));}
    @Test void patientAccountsAreNotSeededOrAllowedToSignIn(){assertEquals(0,value("SELECT count(*) FROM users WHERE role='PATIENT'"));assertThrows(CareException.class,()->login("patient"));}
    @Test void rolesCannotBypassNavigation(){Session receptionist=login("receptionist"),admin=login("administrator");assertThrows(CareException.class,()->care.dispense(receptionist,1));assertThrows(CareException.class,()->care.pay(receptionist,1,BigDecimal.ONE));assertThrows(CareException.class,()->care.timeline(admin,1));assertThrows(CareException.class,()->care.timeline(receptionist,1));}
    @Test void clinicianAssignmentRestrictsRecords(){db.transaction(c->{execute(c,"UPDATE appointments SET doctor_id=1 WHERE id=1");return null;});assertThrows(CareException.class,()->care.timeline(login("doctor"),1));}
    @Test void duplicatePatientAndDoctorSlotAreRejected(){Session r=login("receptionist");assertThrows(CareException.class,()->care.register(r,"maya demo santos",LocalDate.of(2000,5,14),"Fictional","None"));assertThrows(CareException.class,()->care.book(r,2,2,LocalDate.now().plusDays(1).atTime(9,0)));assertThrows(CareException.class,()->care.book(r,2,2,LocalDate.now().plusDays(2).atTime(9,15)));}
    @Test void cancellationReleasesBookingSlot(){Session r=login("receptionist");care.cancel(r,2);assertTrue(care.book(r,2,2,LocalDate.now().plusDays(1).atTime(9,30))>2);assertThrows(CareException.class,()->care.checkIn(r,2,0));}
    @Test void duplicateCheckInAndInvalidStateAreRejected(){Session r=login("receptionist");assertThrows(CareException.class,()->care.checkIn(r,1,0));Session d=login("doctor");assertThrows(CareException.class,()->care.consult(d,1,"x","y","z",false,false));assertEquals(0,value("SELECT count(*) FROM consultations"));}
    @Test void consultationRequiresNurseAssessment(){Session d=login("doctor");care.callNext(d);assertThrows(CareException.class,()->care.consult(d,1,"x","y","z",true,true));assertEquals(0,value("SELECT count(*) FROM invoice_items"));}
    @Test void dispensingIsAtomicAndCannotBeRepeated(){consult(true);Session p=login("pharmacist");care.dispense(p,1);assertThrows(CareException.class,()->care.dispense(p,1));assertEquals(98,value("SELECT stock FROM medicine_batches"));assertEquals(1,value("SELECT count(*) FROM inventory_transactions"));assertEquals(3,value("SELECT count(*) FROM invoice_items"));}
    @Test void expiredStockDoesNotChangeInventoryOrBill(){consult(true);db.transaction(c->{execute(c,"UPDATE medicine_batches SET expires_on='2000-01-01'");return null;});assertThrows(CareException.class,()->care.dispense(login("pharmacist"),1));assertEquals(100,value("SELECT stock FROM medicine_batches"));assertEquals(0,value("SELECT count(*) FROM inventory_transactions"));assertEquals(2,value("SELECT count(*) FROM invoice_items"));}
    @Test void insufficientStockRollsBack(){consult(true);db.transaction(c->{execute(c,"UPDATE medicine_batches SET stock=1");return null;});assertThrows(CareException.class,()->care.dispense(login("pharmacist"),1));assertEquals(1,value("SELECT stock FROM medicine_batches"));assertEquals(0,value("SELECT count(*) FROM inventory_transactions"));}
    @Test void paymentsRejectOverpaymentFractionsAndDuplicatesAfterSettlement(){consult(false);Session c=login("cashier");assertThrows(CareException.class,()->care.pay(c,1,new BigDecimal("501")));assertThrows(CareException.class,()->care.pay(c,1,new BigDecimal("0.001")));assertThrows(CareException.class,()->care.pay(c,1,new BigDecimal("-1")));care.pay(c,1,new BigDecimal("500"));assertThrows(CareException.class,()->care.pay(c,1,BigDecimal.ONE));care.completeVisit(c,1);assertThrows(CareException.class,()->care.completeVisit(c,1));}
    @Test void cannotCloseVisitWithPendingOrders(){consult(true);Session c=login("cashier");care.pay(c,1,new BigDecimal("850"));assertThrows(CareException.class,()->care.completeVisit(c,1));}
    @Test void foreignKeysAndStockConstraintsAreEnforced(){assertThrows(CareException.class,()->db.transaction(c->{execute(c,"INSERT INTO invoices(appointment_id) VALUES(99999)");return null;}));assertThrows(CareException.class,()->db.transaction(c->{execute(c,"UPDATE medicine_batches SET stock=-1");return null;}));}
    @Test void polymorphicChargesUseDecimalMoney(){List<Contracts.Billable> items=List.of(new Charges.Consultation(),new Charges.Laboratory(new BigDecimal("350.00")),new Charges.Medicine(new BigDecimal("25.00"),2),new Charges.Room(new BigDecimal("1000.00"),2));assertEquals(new BigDecimal("2900.00"),items.stream().map(Contracts.Billable::charge).reduce(BigDecimal.ZERO,BigDecimal::add));}
}
