package com.careos;

import com.careos.database.Database;
import com.careos.exception.CareException;
import com.careos.modules.administration.AccessAdministration;
import com.careos.modules.administration.DoctorDirectory;
import com.careos.modules.chat.StaffChat;
import com.careos.modules.inpatient.HospitalLayout;
import com.careos.modules.inpatient.InpatientService;
import com.careos.modules.notifications.NotificationInbox;
import com.careos.modules.patients.PatientFiles;
import com.careos.modules.pharmacy.InventoryService;
import com.careos.security.AuthenticationService;
import com.careos.security.Session;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.image.BufferedImage;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.imageio.ImageIO;

import static com.careos.repository.Store.*;
import static com.careos.security.Permission.*;
import static org.junit.jupiter.api.Assertions.*;

class HospitalWorkspaceTest {
    @TempDir Path folder;
    Database db;
    AuthenticationService auth;
    Session admin;

    @BeforeEach void initialize(){
        db=new TestDatabase(folder.resolve("workspace.db"));db.initialize();
        auth=new AuthenticationService(db);admin=login("administrator");
    }

    @Test void nineLevelsRoomLayoutAndBedRestrictionsPersist(){
        var layout=new HospitalLayout(db,auth);
        var branch=layout.branches(admin).getFirst();
        var plan=layout.load(admin,branch.id());
        assertEquals("STI Global Hospital",branch.name());
        assertEquals(List.of(8,7,6,5,4,3,2,1,-1),plan.floors().stream().map(HospitalLayout.Floor::level).toList());
        assertEquals(14,plan.rooms().stream().mapToInt(room->room.beds().size()).sum());
        var floor=plan.floors().getFirst();
        var draft=new HospitalLayout.Draft(floor.id(),1,"Demo flexible ward","Ward",0,1,3,2,HospitalLayout.Status.OPEN);
        Session nurse=login("nurse");
        assertThrows(CareException.class,()->layout.save(nurse,branch.id(),0,draft));
        long room=layout.save(admin,branch.id(),0,draft);
        assertThrows(CareException.class,()->layout.save(admin,branch.id(),0,new HospitalLayout.Draft(
            floor.id(),1,"Overlapping simulation room","Ward",1,2,1,1,HospitalLayout.Status.OPEN)));
        layout.saveBed(admin,branch.id(),room,0,"A",120000,HospitalLayout.BedStatus.AVAILABLE);
        var inpatient=new InpatientService(db,auth);
        long bed=inpatient.beds(admin).stream().filter(b->b.room().equals("Demo flexible ward")).findFirst().orElseThrow().id();
        db.transaction(c->{execute(c,"UPDATE appointments SET status='COMPLETED' WHERE id=1");return null;});
        var restricted=new HospitalLayout.Draft(floor.id(),1,draft.name(),draft.kind(),0,1,3,2,HospitalLayout.Status.MAINTENANCE);
        layout.save(admin,branch.id(),room,restricted);
        assertThrows(CareException.class,()->inpatient.admit(admin,1,bed));
        var moved=new HospitalLayout.Draft(floor.id(),1,draft.name(),draft.kind(),1,1,2,1,HospitalLayout.Status.OPEN);
        layout.save(admin,branch.id(),room,moved);
        inpatient.admit(admin,1,bed);
        assertThrows(CareException.class,()->layout.save(admin,branch.id(),room,restricted));
        assertThrows(CareException.class,()->layout.removeBed(admin,branch.id(),room,bed));
        var reopened=new HospitalLayout(new TestDatabase(folder.resolve("workspace.db")),auth);
        var saved=reopened.load(admin,branch.id()).rooms().stream().filter(r->r.id()==room).findFirst().orElseThrow();
        assertEquals(moved,saved.draft());assertEquals("OCCUPIED",saved.status());
    }

    @Test void attachmentsAndMedicineImagesRespectPermissionsAndPersistAsBytes()throws Exception{
        var files=new PatientFiles(db,auth);
        Path source=Files.writeString(folder.resolve("demo.txt"),"Synthetic attachment");
        long id=files.upload(admin,1,source);
        assertEquals("demo.txt",files.list(admin,1).files().getFirst().get("Name"));
        Path exported=folder.resolve("copied.txt");
        files.export(admin,1,id,exported);
        assertEquals("Synthetic attachment",Files.readString(exported));
        assertThrows(CareException.class,()->files.export(admin,1,id,exported));
        assertThrows(CareException.class,()->files.export(admin,2,id,folder.resolve("wrong.txt")));
        Session cashier=login("cashier");
        assertNull(files.list(cashier,1));
        assertThrows(CareException.class,()->files.upload(cashier,1,source));

        var inventory=new InventoryService(db,auth);
        Path png=folder.resolve("medicine.png");
        assertTrue(ImageIO.write(new BufferedImage(20,20,BufferedImage.TYPE_INT_RGB),"png",png.toFile()));
        Session pharmacist=login("pharmacist");
        inventory.receive(pharmacist,"Simulated medication","IMAGE-DEMO",LocalDate.now().plusYears(1),5,BigDecimal.TEN,png);
        assertArrayEquals(Files.readAllBytes(png),inventory.image(admin,"IMAGE-DEMO").bytes());
        assertThrows(CareException.class,()->inventory.changeImage(pharmacist,"IMAGE-DEMO",source));
        assertThrows(CareException.class,()->inventory.changeImage(cashier,"IMAGE-DEMO",png));
        inventory.changeImage(pharmacist,"IMAGE-DEMO",null);
        assertNull(inventory.image(admin,"IMAGE-DEMO"));
    }

    @Test void multipleConversationsKeepMembershipUnreadAndModerationSeparate(){
        var chats=new StaffChat(db,auth);var inbox=new NotificationInbox(db,auth);
        Session doctor=login("doctor"),nurse=login("nurse"),lab=login("lab");
        long direct=chats.create(doctor,"",Set.of(nurse.userId()),true);
        assertEquals(direct,chats.create(nurse,"",Set.of(doctor.userId()),true));
        long group=chats.create(doctor,"Fixture group",Set.of(nurse.userId(),lab.userId()),false);
        chats.send(doctor,direct,"Fictional direct message");
        chats.send(doctor,group,"Fictional team message");
        chats.send(doctor,1,"Fictional general message");
        assertEquals(3,inbox.summary(nurse).chat());
        assertEquals(2,inbox.summary(lab).chat());
        assertEquals(1,inbox.summary(admin).chat());
        assertThrows(CareException.class,()->chats.feed(lab,direct,false));
        assertThrows(CareException.class,()->chats.send(admin,direct,"A moderator cannot post outside membership."));
        assertThrows(CareException.class,()->chats.feed(nurse,direct,true));
        var message=chats.feed(admin,direct,true).messages().getFirst();
        inbox.readChatThrough(nurse,direct,Long.parseLong(message.id()));
        assertEquals(2,inbox.summary(nurse).chat());
        chats.hide(admin,message.id());
        assertTrue(chats.feed(nurse,direct,false).messages().isEmpty());
        assertTrue(chats.feed(admin,direct,true).messages().getFirst().hidden());
        inbox.readAll(nurse);assertEquals(0,inbox.summary(nurse).chat());
        assertEquals(2,inbox.summary(lab).chat());
    }

    @Test void employeeChecklistCanDenyInheritedAccessGrantAndReset(){
        var access=new AccessAdministration(db,auth);Session nurse=login("nurse");
        var before=access.checklist(admin,nurse.userId(),true);
        var after=new HashSet<>(before.selected());
        after.remove(new AccessAdministration.Grant(CHAT_USE.code(),"HOSPITAL"));
        after.add(new AccessAdministration.Grant(INVENTORY_VIEW.code(),"HOSPITAL"));
        access.saveChecklist(admin,nurse.userId(),true,before.selected(),after);
        assertFalse(auth.access(nurse).allows(CHAT_USE));
        assertTrue(auth.access(nurse).allows(INVENTORY_VIEW));
        assertThrows(CareException.class,()->access.saveChecklist(admin,nurse.userId(),true,before.selected(),after));
        access.resetEmployeeChecklist(admin,nurse.userId());
        assertEquals(before.selected(),access.checklist(admin,nurse.userId(),true).selected());
        assertFalse(access.checklist(admin,admin.userId(),true).editable());
        after.add(new AccessAdministration.Grant(ACCESS_MANAGE.code(),"HOSPITAL"));
        assertThrows(CareException.class,()->access.saveChecklist(admin,nurse.userId(),true,before.selected(),after));
        assertThrows(CareException.class,()->access.checklist(nurse,admin.userId(),true));
    }

    @Test void doctorsCanUpdateTheirProfessionalProfilesWithoutLeakingPatientNames(){
        var directory=new DoctorDirectory(db,auth);Session doctor=login("doctor"),lab=login("lab");
        var row=directory.list(lab).getFirst();
        assertEquals(doctor.userId(),Long.parseLong(row.get("Doctor")));
        assertTrue(directory.profile(lab,doctor.userId()).schedule().isEmpty());
        var details=new DoctorDirectory.Details("Fictional specialty","Demo credentials","Mon AM","Fictional biography");
        assertThrows(CareException.class,()->directory.update(lab,doctor.userId(),details));
        directory.update(doctor,doctor.userId(),details);
        assertEquals("Fictional specialty",directory.profile(admin,doctor.userId()).identity().get("Specialty"));
        assertFalse(directory.profile(admin,doctor.userId()).schedule().getFirst().containsKey("Patient"));
    }

    private Session login(String username){return auth.login(username,"CareOS-Demo!2026".toCharArray());}
}
