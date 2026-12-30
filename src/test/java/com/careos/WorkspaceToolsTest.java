package com.careos;

import com.careos.database.Database;
import com.careos.exception.CareException;
import com.careos.model.Role;
import com.careos.modules.administration.AccessAdministration;
import com.careos.modules.patients.PatientRecords;
import com.careos.modules.pharmacy.InventoryService;
import com.careos.security.*;
import com.careos.service.CareService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import static com.careos.repository.Store.*;
import static com.careos.security.Permission.*;
import static org.junit.jupiter.api.Assertions.*;

class WorkspaceToolsTest {
    @TempDir Path folder;
    private Session login(AuthenticationService auth,String username){return auth.login(username,"CareOS-Demo!2026".toCharArray());}

    @Test void chartRespectsSectionsAndPersistedMemoScope(){
        Database db=new TestDatabase(folder.resolve("chart.db"));db.initialize();
        AuthenticationService auth=new AuthenticationService(db);PatientRecords charts=new PatientRecords(db,auth);
        Session receptionist=login(auth,"receptionist"),doctor=login(auth,"doctor"),cashier=login(auth,"cashier");
        assertNull(charts.open(receptionist,1).allergies());
        assertFalse(charts.open(receptionist,1).sections().containsKey("Clinical notes"));
        assertTrue(charts.open(doctor,1).sections().containsKey("Laboratory"));
        assertEquals(1,charts.patientForEncounter(doctor,1));
        charts.addMemo(receptionist,1,"Please confirm contact information at the next visit.");
        db.transaction(c->{execute(c,"UPDATE appointments SET doctor_id=1,nurse_id=1 WHERE id=2");return null;});
        assertThrows(CareException.class,()->charts.open(doctor,2));
        assertThrows(CareException.class,()->charts.addMemo(doctor,2,"Unauthorized memo"));
        assertThrows(CareException.class,()->charts.addMemo(cashier,1,"Unauthorized memo"));
        assertThrows(CareException.class,()->charts.addMemo(receptionist,1,"   "));
        db.initialize();AuthenticationService reopened=new AuthenticationService(db);
        var saved=new PatientRecords(db,reopened).open(login(reopened,"doctor"),1).sections().get("Memos");
        assertEquals(1,saved.size());assertTrue(saved.getFirst().get("Memo").startsWith("Please confirm"));
        assertTrue(saved.getFirst().get("Author").contains("receptionist"));
    }

    @Test void provisionedEmployeeCanSignInAndChangeOnlyTheirPassword(){
        Database db=new TestDatabase(folder.resolve("accounts.db"));db.initialize();
        AuthenticationService auth=new AuthenticationService(db);AccessAdministration admin=new AccessAdministration(db,auth);
        Session manager=login(auth,"administrator"),nurse=login(auth,"nurse");
        long dept=admin.createDepartment(manager,"Synthetic Day Ward");
        assertThrows(CareException.class,()->admin.createAccount(nurse,"Synthetic User","test.user","test@careos.example",dept,Role.RECEPTIONIST,"Fictional-Entry!88".toCharArray()));
        assertThrows(CareException.class,()->admin.createAccount(manager,"Synthetic User","patient.demo","patient@careos.example",dept,Role.PATIENT,"Fictional-Entry!88".toCharArray()));
        long id=admin.createAccount(manager,"Synthetic User","test.user","test@careos.example",dept,Role.RECEPTIONIST,"Fictional-Entry!88".toCharArray());
        assertThrows(CareException.class,()->admin.createAccount(manager,"Duplicate User","TEST.USER","duplicate@careos.example",dept,Role.CASHIER,"Another-Entry!88".toCharArray()));
        Session created=auth.login("test@careos.example","Fictional-Entry!88".toCharArray());
        Session previous=auth.login("test.user","Fictional-Entry!88".toCharArray());
        assertEquals(id,created.userId());assertTrue(auth.access(created).allows(QUEUE_CHECK_IN));assertFalse(auth.access(created).allows(ACCESS_MANAGE));
        auth.changePassword(created,"Fictional-Entry!88".toCharArray(),"Changed-Fictional!88".toCharArray());
        assertThrows(CareException.class,()->auth.require(previous));
        assertThrows(CareException.class,()->auth.login("test.user","Fictional-Entry!88".toCharArray()));
        assertEquals(id,auth.login("test.user","Changed-Fictional!88".toCharArray()).userId());
    }

    @Test void newlyReceivedMedicineFlowsThroughPrescriptionAndBilling(){
        Database db=new TestDatabase(folder.resolve("inventory.db"));db.initialize();
        AuthenticationService auth=new AuthenticationService(db);InventoryService inventory=new InventoryService(db,auth);CareService care=new CareService(db,auth);
        Session pharmacist=login(auth,"pharmacist"),doctor=login(auth,"doctor"),nurse=login(auth,"nurse"),cashier=login(auth,"cashier");
        LocalDate expiry=LocalDate.now().plusYears(1);BigDecimal price=new BigDecimal("12.55");
        assertThrows(CareException.class,()->inventory.receive(nurse,"Fictional Medicine","F001",expiry,8,price));
        inventory.receive(pharmacist,"Fictional Medicine","F001",expiry,8,price);
        inventory.receive(pharmacist,"fictional medicine","f001",expiry,4,price);
        assertThrows(CareException.class,()->inventory.receive(pharmacist,"Mismatched Medicine","F001",expiry,1,price));
        assertThrows(CareException.class,()->inventory.receive(pharmacist,"Expired Fictional Medicine","F002",expiry.minusYears(2),1,price));
        long medicine=inventory.catalog(doctor).stream().filter(item->item.name().equals("Fictional Medicine")).findFirst().orElseThrow().id();
        care.recordVitals(nurse,1,new CareService.Vitals(75,115,75,new BigDecimal("36.7"),16,98,new BigDecimal("61"),new BigDecimal("167")));
        care.callNext(doctor);
        care.consult(doctor,1,"Synthetic symptom","Synthetic finding","Fictional notes",medicine,3,false);
        care.dispense(pharmacist,1);
        assertEquals(9L,db.read(c->number(c,"SELECT stock FROM medicine_batches WHERE batch_number='F001'")).longValue());
        assertEquals(2,inventory.receipts(pharmacist,"F001").size());
        assertTrue(care.bill(cashier,1).contains("537.65"));
    }
}
