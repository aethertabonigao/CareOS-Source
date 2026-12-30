package com.careos;

import com.careos.database.Database;
import com.careos.exception.CareException;
import com.careos.model.Role;
import com.careos.modules.files.LocalFiles;
import com.careos.modules.inpatient.HospitalLayout;
import com.careos.remote.*;
import com.careos.security.*;
import com.careos.service.CareService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import java.net.*;
import java.net.http.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.time.LocalDate;
import java.util.Set;
import static com.careos.repository.Store.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="CAREOS_TEST_POSTGRES_PORT",matches="[0-9]+")
class PostgresWorkspaceTest {
    private static final String PASS="Fictional-CareOS!2026";

    @Test void originalWorkflowsSharePostgresAcrossClientsAndSurviveServiceRestart()throws Exception{
        var url="jdbc:postgresql://127.0.0.1:"+System.getenv("CAREOS_TEST_POSTGRES_PORT")+
            "/postgres?sslmode=disable&currentSchema=careos_v06&stringtype=unspecified&preferQueryMode=simple&connectTimeout=5&socketTimeout=10";
        var db=new Database(()->DriverManager.getConnection(url,"postgres",""),true){};
        db.initialize();
        assertTrue(db.read(c->number(c,"SELECT count(*) FROM information_schema.tables WHERE table_schema='public' AND table_name IN ('users','patients','staff_messages')"))==0);
        db.transaction(c->{execute(c,"UPDATE users SET password_hash=?",Passwords.hash(PASS.toCharArray()));return null;});
        long patient,room;
        try(var server=start(db)){
            var first=client(server);
            var second=client(server);
            var staff=first.service(Workspace.Accounts.class);
            var reception=staff.login("receptionist",PASS.toCharArray());
            var nurse=staff.login("nurse",PASS.toCharArray());
            var doctor=staff.login("doctor",PASS.toCharArray());
            var pharmacist=staff.login("pharmacist",PASS.toCharArray());
            var cashier=staff.login("cashier",PASS.toCharArray());
            var lab=staff.login("lab",PASS.toCharArray());
            var otherStaff=second.service(Workspace.Accounts.class);
            var admin=otherStaff.login("administrator",PASS.toCharArray());
            var care=first.service(Workspace.Care.class);
            var otherCare=second.service(Workspace.Care.class);
            assertEquals(2,care.doctors(reception).getFirst().id());
            patient=care.register(reception,"Fictional Cloud Patient",LocalDate.of(2000,1,2),"Synthetic","Fictional");
            assertEquals(patient,otherCare.patients(admin,"Fictional Cloud Patient").getFirst().id());
            assertThrows(CareException.class,()->care.patients(admin,""));
            var raw=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+server.port()+"/v1/workspace/Care/patients/2"))
                .POST(HttpRequest.BodyPublishers.ofString("[]")).build();
            assertEquals(401,HttpClient.newHttpClient().send(raw,HttpResponse.BodyHandlers.discarding()).statusCode());
            var slot=LocalDate.now().plusDays(2).atTime(10,0);
            long visit=care.book(reception,patient,2,slot);
            assertThrows(CareException.class,()->care.book(reception,patient,2,slot));
            assertTrue(care.checkIn(reception,visit,3)>0);
            care.recordVitals(nurse,visit,new CareService.Vitals(80,120,80,new BigDecimal("36.7"),16,98,new BigDecimal("60"),new BigDecimal("165")));
            assertEquals(visit,care.callNext(doctor));
            care.consult(doctor,visit,"Synthetic symptoms","Synthetic finding","Fictional note",true,true);
            care.releaseLab(lab,visit,"Synthetic lab result");
            care.dispense(pharmacist,visit);
            var medicationPicture=ProfileChatTest.fixturePhoto();
            var rxInventory=first.service(Workspace.Inventory.class);
            rxInventory.changeImageContent(pharmacist,"DEMO-001",medicationPicture);
            var rxRow=care.worklist(pharmacist,Permission.PHARMACY_VIEW).stream()
                .filter(row->Long.toString(visit).equals(row.get("Visit"))).findFirst().orElseThrow();
            long rxId=Long.parseLong(rxRow.get("Prescription"));
            var rx=rxInventory.prescriptionDetails(pharmacist,rxId);
            assertEquals("DISPENSED",rx.prescription().get("Status"));
            assertEquals("DEMO-001",rx.dispensing().getFirst().get("Batch"));
            assertArrayEquals(medicationPicture.bytes(),rx.image().bytes());
            assertArrayEquals(medicationPicture.bytes(),rxInventory.batchDetails(pharmacist,"DEMO-001").image().bytes());
            assertThrows(CareException.class,()->rxInventory.prescriptionDetails(reception,rxId));
            assertThrows(CareException.class,()->rxInventory.batchDetails(reception,"DEMO-001"));
            assertTrue(care.bill(cashier,visit).contains("900.00"));
            care.pay(cashier,visit,new BigDecimal("900.00"));
            care.completeVisit(cashier,visit);
            assertEquals("COMPLETED",care.visits(cashier).stream().filter(row->Long.toString(visit).equals(row.get("Visit"))).findFirst().orElseThrow().get("Status"));
            assertFalse(second.service(Workspace.Dashboard.class).load(admin,7).days().isEmpty());

            var charts=first.service(Workspace.Charts.class);
            charts.addMemo(reception,patient,"Fictional memo");
            assertFalse(second.service(Workspace.Charts.class).open(admin,patient).sections().get("Memos").isEmpty());
            var files=first.service(Workspace.Files.class);
            var content="Fictional documents only".getBytes(StandardCharsets.UTF_8);
            long file=files.uploadContent(reception,patient,new LocalFiles.Payload("test.txt",content));
            assertArrayEquals(content,second.service(Workspace.Files.class).download(admin,patient,file));
            assertThrows(CareException.class,()->files.download(pharmacist,patient,file));
            assertEquals(1,files.list(reception,patient).files().size());

            var layout=second.service(Workspace.Layout.class);
            var plan=layout.load(admin,layout.branches(admin).getFirst().id());
            assertEquals(9,plan.floors().size());
            long floor=plan.floors().getFirst().id();
            room=layout.save(admin,1,0,new HospitalLayout.Draft(floor,1,"Fictional cloud room","Demonstration",0,2,2,1,HospitalLayout.Status.RESTRICTED));
            assertEquals("RESTRICTED",layout.load(admin,1).rooms().stream().filter(value->value.id()==room).findFirst().orElseThrow().status());
            assertThrows(CareException.class,()->first.service(Workspace.Layout.class).remove(reception,1,room));
            assertFalse(second.service(Workspace.Inpatient.class).beds(admin).isEmpty());

            long direct=second.service(Workspace.Chat.class).create(admin,"Fictional chat",Set.of(nurse.userId()),true);
            second.service(Workspace.Chat.class).send(admin,direct,"Original chat, shared PostgreSQL");
            assertEquals("Original chat, shared PostgreSQL",first.service(Workspace.Chat.class).feed(nurse,direct,false).messages().getFirst().body());
            assertTrue(first.service(Workspace.Notifications.class).summary(nurse).chat()>0);
            first.service(Workspace.Notifications.class).readAll(nurse);
            assertEquals(0,first.service(Workspace.Notifications.class).summary(nurse).chat());
            assertThrows(CareException.class,()->first.service(Workspace.Chat.class).send(reception,direct,"Sender outside this chat"));
            var chatA=first.service(Workspace.Chat.class);
            var chatB=second.service(Workspace.Chat.class);
            byte[] avatar=second.service(Workspace.Profiles.class).changePhoto(admin,medicationPicture).photo();
            assertArrayEquals(avatar,chatA.avatars(nurse,direct,false,Set.of(admin.userId())).getFirst().image());
            assertThrows(CareException.class,()->chatA.avatars(reception,direct,false,Set.of(admin.userId())));
            assertTrue(chatA.avatars(nurse,1,false,Set.of(admin.userId())).isEmpty());
            assertNull(second.service(Workspace.Profiles.class).changePhoto(admin,null).photo());
            assertNull(chatA.feed(nurse,direct,false).messages().getFirst().avatarRevision());
            var notices=first.service(Workspace.Notifications.class);
            long original=Long.parseLong(chatA.feed(nurse,direct,false).messages().getFirst().id());
            assertEquals(original,notices.summary(nurse).latestChat());
            assertThrows(CareException.class,()->chatA.post(nurse,1,"Invalid cross-channel reply",original,null));
            chatB.setConversationFlag(admin,direct,true,true);
            chatB.setConversationFlag(admin,direct,false,true);
            chatA.post(nurse,direct,"Fictional supply note 100%",original,new LocalFiles.Payload("handoff.txt",content));
            assertEquals(0,second.service(Workspace.Notifications.class).summary(admin).chat());
            var exchange=chatB.feed(admin,direct,false);
            assertTrue(exchange.conversations().getFirst().pinned());
            assertTrue(exchange.conversations().getFirst().muted());
            assertEquals(1,exchange.conversations().getFirst().unread());
            var reply=exchange.messages().getLast();
            long replyId=Long.parseLong(reply.id());
            assertEquals("Original chat, shared PostgreSQL",reply.replyBody());
            assertFalse(reply.mine());
            assertEquals("handoff.txt",reply.attachment());
            assertArrayEquals(content,chatB.attachment(admin,direct,replyId).bytes());
            assertThrows(CareException.class,()->chatA.attachment(reception,direct,replyId));
            assertThrows(CareException.class,()->chatB.edit(admin,direct,replyId,"An edit by someone else"));
            chatA.edit(nurse,direct,replyId,"Updated fictional supply note 100%");
            chatB.react(admin,direct,replyId,"Thanks",true);
            reply=chatA.findMessages(nurse,direct,"100%",0,false).getFirst();
            assertTrue(reply.edited());
            assertTrue(reply.mine());
            assertEquals(1L,reply.reactions().get("Thanks"));
            assertTrue(reply.myReactions().isEmpty());
            assertTrue(chatB.feed(admin,direct,false).messages().getLast().myReactions().contains("Thanks"));
            assertEquals(2,chatB.members(admin,direct).size());
            chatB.hide(admin,Long.toString(original));
            assertNull(chatA.feed(nurse,direct,false).messages().getLast().replyBody());

            var registration=first.service(Workspace.Registration.class);
            long request=registration.request("Fictional Applicant","postgres.applicant","postgres.applicant@example.org",PASS.toCharArray());
            assertTrue(assertThrows(CareException.class,()->staff.login("postgres.applicant",PASS.toCharArray())).getMessage().contains("approval"));
            long employee=second.service(Workspace.Registration.class).approve(admin,request,1,Role.NURSE);
            assertEquals(employee,staff.login("postgres.applicant",PASS.toCharArray()).userId());
            var administration=second.service(Workspace.Administration.class);
            assertFalse(administration.catalog(admin).employees().isEmpty());
            var checklist=administration.checklist(admin,employee,true);
            assertTrue(checklist.editable());
            administration.saveChecklist(admin,employee,true,checklist.selected(),Set.of(new com.careos.modules.administration.AccessAdministration.Grant("inventory.view","HOSPITAL")));
            assertTrue(staff.permissions(staff.login("postgres.applicant",PASS.toCharArray())).contains(Permission.INVENTORY_VIEW));
            assertFalse(second.service(Workspace.Doctors.class).list(admin).isEmpty());
            var inventory=first.service(Workspace.Inventory.class);
            inventory.receive(pharmacist,"Fictional cloud medicine","DEMO-CLOUD",LocalDate.now().plusYears(1),17,new BigDecimal("15.00"));
            assertEquals(1,inventory.receipts(pharmacist,"DEMO-CLOUD").size());
            assertTrue(care.inventory(pharmacist).stream().anyMatch(row->"PHP 15.00".equals(row.get("Price"))));
            otherStaff.logout(admin);
            assertThrows(CareException.class,()->layout.load(admin,1));
        }
        db.initialize();
        try(var restarted=start(db)){
            var client=client(restarted);
            var admin=client.service(Workspace.Accounts.class).login("administrator",PASS.toCharArray());
            assertEquals(patient,client.service(Workspace.Care.class).patients(admin,"Fictional Cloud Patient").getFirst().id());
            assertTrue(client.service(Workspace.Layout.class).load(admin,1).rooms().stream().anyMatch(value->value.id()==room));
        }
        String existingAuthId=System.getenv("CAREOS_TEST_SUPABASE_UID");
        String existingPassword=System.getenv("CAREOS_TEST_SUPABASE_DEMO_PASSWORD");
        if(existingAuthId!=null&&existingPassword!=null){
            db.transaction(c->{
                execute(c,"INSERT INTO public.careos_cloud_staff(user_id,username,role,is_active) VALUES(?,'administrator','ADMINISTRATOR',true)",java.util.UUID.fromString(existingAuthId));
                return null;
            });
            db.initialize();
            try(var linked=start(db)){
                var client=client(linked);
                var admin=client.service(Workspace.Accounts.class).login("administrator",existingPassword.toCharArray());
                assertEquals(Role.ADMINISTRATOR,admin.role());
                assertEquals(9,client.service(Workspace.Layout.class).load(admin,1).floors().size());
                System.out.println("Existing live Supabase demo identity signed into the original 0.6 workspace.");
            }
        }
        assertTrue(db.seedDemo());
        assertFalse(db.seedDemo());
        db.read(c->{
            assertEquals(60,number(c,"SELECT count(*) FROM patients WHERE name LIKE 'Demo % [%]'"));
            assertEquals(90,number(c,"SELECT count(*) FROM appointments a JOIN patients p ON p.id=a.patient_id WHERE p.name LIKE 'Demo % [%]'"));
            assertEquals(6,number(c,"SELECT count(*) FROM users WHERE username LIKE 'demo.directory.%'"));
            assertEquals(16,number(c,"SELECT count(*) FROM medicine_batches WHERE batch_number LIKE 'DEMO-WORK-%'"));
            assertTrue(number(c,"SELECT count(*) FROM laboratory_results WHERE result LIKE 'Fictional released result%'")>40);
            assertTrue(number(c,"SELECT count(*) FROM payments WHERE reference LIKE 'SIM-DEMO-WORK-%'")>50);
            assertEquals(2,number(c,"SELECT count(*) FROM admissions a JOIN patients p ON p.id=a.patient_id WHERE p.name LIKE 'Demo % [%]'"));
            assertEquals(patient,number(c,"SELECT id FROM patients WHERE name='Fictional Cloud Patient'"));
            return null;
        });
    }

    private static WorkspaceServer start(Database db)throws Exception{
        var service=new WorkspaceServer(new InetSocketAddress("127.0.0.1",0),db,new AuthenticationService(db));
        service.start();
        return service;
    }

    private static WorkspaceClient client(WorkspaceServer service){
        return new WorkspaceClient(URI.create("http://127.0.0.1:"+service.port()));
    }
}

