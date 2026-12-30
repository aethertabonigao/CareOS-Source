package com.careos;

import com.careos.database.Database;
import com.careos.exception.CareException;
import com.careos.modules.inpatient.InpatientService;
import com.careos.security.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.*;
import static com.careos.repository.Store.*;
import static org.junit.jupiter.api.Assertions.*;

class InpatientJourneyTest {
    @TempDir Path folder;
    @Test void occupiedBedRollbackTransferClearancePaymentAndCleaningSurviveRestart(){
        Path path=folder.resolve("inpatient.db");Database db=new TestDatabase(path);db.initialize();
        db.transaction(c->{execute(c,"UPDATE appointments SET status='COMPLETED' WHERE id IN (1,2)");return null;});
        AuthenticationService auth=new AuthenticationService(db);
        Session admin=login(auth,"administrator"),doctor=login(auth,"doctor"),nurse=login(auth,"nurse"),cashier=login(auth,"cashier");
        Clock clock=Clock.fixed(Instant.parse("2026-12-06T01:00:00Z"),ZoneOffset.UTC);
        InpatientService service=new InpatientService(db,auth,clock);
        assertThrows(CareException.class,()->service.admit(nurse,1,1));
        long first=service.admit(admin,1,1);
        assertThrows(CareException.class,()->service.admit(admin,1,2));
        assertThrows(CareException.class,()->service.admit(admin,2,1));
        assertEquals(1,service.admissions(admin).size());
        assertEquals("OCCUPIED",bed(service,admin,1));
        assertThrows(CareException.class,()->service.transfer(nurse,first,4));
        assertEquals("OCCUPIED",bed(service,admin,1));
        assertEquals(0,service.bill(cashier,first).total().signum());
        service.transfer(nurse,first,3);
        assertEquals("CLEANING",bed(service,admin,1));
        assertEquals("OCCUPIED",bed(service,admin,3));
        assertThrows(CareException.class,()->service.clean(cashier,1));
        service.clean(nurse,1);assertEquals("AVAILABLE",bed(service,admin,1));
        service.prepareDischarge(doctor,first,"Synthetic discharge summary for verification");
        assertThrows(CareException.class,()->service.prepareDischarge(doctor,first,"Replacing a signed record"));
        assertEquals(new BigDecimal("2700.00"),service.bill(cashier,first).outstanding());
        assertThrows(CareException.class,()->service.discharge(admin,first));
        assertThrows(CareException.class,()->service.pay(cashier,first,new BigDecimal("2700.01")));
        service.pay(cashier,first,new BigDecimal("700.00"));
        assertThrows(CareException.class,()->service.discharge(admin,first));
        service.pay(cashier,first,new BigDecimal("2000.00"));service.discharge(admin,first);
        assertEquals("CLEANING",bed(service,nurse,3));
        Database reopened=new TestDatabase(path);reopened.initialize();AuthenticationService current=new AuthenticationService(reopened);
        InpatientService reloaded=new InpatientService(reopened,current,clock);
        Session actor=login(current,"administrator");
        assertEquals("DISCHARGED",reloaded.admissions(actor).getFirst().get("Status"));
        assertEquals(2,reloaded.bill(actor,first).payments().size());
        reloaded.clean(actor,3);assertEquals("AVAILABLE",bed(reloaded,actor,3));
    }
    private Session login(AuthenticationService auth,String account){return auth.login(account,"CareOS-Demo!2026".toCharArray());}
    private String bed(InpatientService service,Session session,long id){return service.beds(session).stream().filter(b->b.id()==id).findFirst().orElseThrow().status();}
}
