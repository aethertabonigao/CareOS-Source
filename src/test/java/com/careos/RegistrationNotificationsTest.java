package com.careos;

import com.careos.database.Database;
import com.careos.exception.CareException;
import com.careos.model.Role;
import com.careos.modules.administration.EmployeeRegistration;
import com.careos.modules.chat.StaffChat;
import com.careos.modules.notifications.NotificationInbox;
import com.careos.security.AuthenticationService;
import com.careos.security.Session;
import com.careos.service.CareService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import static com.careos.repository.Store.*;
import static com.careos.security.Permission.*;
import static org.junit.jupiter.api.Assertions.*;

class RegistrationNotificationsTest {
    @TempDir Path temp;

    @Test void signupRequiresStaffApprovalAndClearsRequestPasswordAfterReview(){
        Path path=temp.resolve("registration.db");Database db=new TestDatabase(path);db.initialize();
        AuthenticationService auth=new AuthenticationService(db);var registration=new EmployeeRegistration(db,auth);var inbox=new NotificationInbox(db,auth);
        Session admin=demo(auth,"administrator"),reception=demo(auth,"receptionist");
        String password="CareOS-Applicant!2026";
        long request=registration.request("Fictional Staff", "fictional.staff", "fictional.staff@example.org",password.toCharArray());
        db.read(c->{
            assertEquals(0,number(c,"SELECT count(*) FROM users WHERE username='fictional.staff'"));
            String hash=rows(c,"SELECT password_hash FROM account_requests WHERE id=?",request).getFirst().get("password_hash");
            assertFalse(hash.contains(password));return null;
        });
        assertTrue(assertThrows(CareException.class,()->auth.login("fictional.staff",password.toCharArray())).getMessage().contains("waiting"));
        assertThrows(CareException.class,()->registration.request("Duplicate", "FICTIONAL.STAFF", "different@example.org",password.toCharArray()));
        assertThrows(CareException.class,()->registration.approve(reception,request,1,Role.NURSE));
        assertThrows(CareException.class,()->registration.approve(admin,request,1,Role.ADMINISTRATOR));
        var notice=inbox.open(admin).notices().getFirst();assertEquals(NotificationInbox.Kind.REGISTRATION,notice.kind());
        inbox.readNotice(reception,notice.id());assertEquals(1,inbox.summary(admin).notices());
        long employee=registration.approve(admin,request,1,Role.NURSE);
        assertEquals(0,inbox.summary(admin).notices());
        assertThrows(CareException.class,()->registration.approve(admin,request,1,Role.NURSE));
        assertNull(db.read(c->rows(c,"SELECT password_hash FROM account_requests WHERE id=?",request).getFirst().get("password_hash")));
        Database reloaded=new TestDatabase(path);reloaded.initialize();AuthenticationService next=new AuthenticationService(reloaded);
        Session approved=next.login("fictional.staff@example.org",password.toCharArray());assertEquals(employee,approved.userId());
        assertTrue(next.access(approved).allows(VITALS_RECORD));assertFalse(next.access(approved).allows(ACCESS_MANAGE));
        assertEquals(NotificationInbox.Kind.ACCOUNT,new NotificationInbox(reloaded,next).open(approved).notices().getFirst().kind());
    }

    @Test void decliningLeavesNoAccountAndReadStateBelongsToEachEmployee(){
        Database db=new TestDatabase(temp.resolve("inbox.db"));db.initialize();AuthenticationService auth=new AuthenticationService(db);
        var registration=new EmployeeRegistration(db,auth);var inbox=new NotificationInbox(db,auth);var chat=new StaffChat(db,auth);var care=new CareService(db,auth);
        var admin=demo(auth,"administrator");var nurse=demo(auth,"nurse");var reception=demo(auth,"receptionist");
        String password="CareOS-Declined!2026";
        long request=registration.request("Fictional Request", "fictional.request", "fictional.request@example.org",password.toCharArray());
        registration.decline(admin,request);
        assertThrows(CareException.class,()->auth.login("fictional.request",password.toCharArray()));
        assertNull(db.read(c->rows(c,"SELECT password_hash FROM account_requests WHERE id=?",request).getFirst().get("password_hash")));
        long again=registration.request("Fictional Request", "fictional.request", "fictional.request@example.org",password.toCharArray());
        assertNotEquals(request,again);
        care.checkIn(reception,2,0);
        assertEquals(NotificationInbox.Kind.VISIT,inbox.open(nurse).notices().getFirst().kind());
        chat.send(admin,"Synthetic coordination notice");
        assertEquals(1,inbox.summary(nurse).chat());assertEquals(0,inbox.summary(admin).chat());
        long message=Long.parseLong(chat.history(nurse,false).getFirst().id());
        inbox.readChatThrough(nurse,message);
        assertEquals(0,inbox.summary(nurse).chat());assertEquals(1,inbox.summary(reception).chat());
        inbox.readAll(nurse);assertEquals(0,inbox.summary(nurse).total());assertEquals(1,inbox.summary(reception).chat());
        chat.hide(admin,Long.toString(message));assertEquals(0,inbox.summary(reception).chat());
    }

    private static Session demo(AuthenticationService auth,String account){return auth.login(account,"CareOS-Demo!2026".toCharArray());}
}
