package com.careos;

import com.careos.modules.files.LocalFiles;
import com.careos.database.Database;
import com.careos.exception.CareException;
import com.careos.modules.chat.StaffChat;
import com.careos.modules.dashboard.EmployeeProfiles;
import com.careos.security.AuthenticationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.io.ByteArrayOutputStream;
import java.awt.image.BufferedImage;
import java.awt.Color;
import javax.imageio.ImageIO;
import static com.careos.repository.Store.*;
import static org.junit.jupiter.api.Assertions.*;

class ProfileChatTest {
    @TempDir Path folder;
    static LocalFiles.Payload fixturePhoto()throws Exception{
        var source=new BufferedImage(180,120,BufferedImage.TYPE_INT_RGB);
        var brush=source.createGraphics();
        try{
            brush.setColor(new Color(32,63,86));brush.fillRect(0,0,180,120);
            brush.setColor(new Color(128,222,185));brush.fillRoundRect(65,20,50,79,14,14);
            brush.setColor(new Color(219,246,235));brush.fillRoundRect(74,36,32,36,9,9);
        }finally{brush.dispose();}
        var bytes=new ByteArrayOutputStream();ImageIO.write(source,"png",bytes);
        return new LocalFiles.Payload("fictional-preview.png",bytes.toByteArray());
    }
    @Test void profileIsPrivateToTheEditorAndModerationKeepsAnAuditRecord()throws Exception{
        Path file=folder.resolve("staff.db");Database db=new TestDatabase(file);db.initialize();
        AuthenticationService auth=new AuthenticationService(db);
        var doctor=auth.login("doctor","CareOS-Demo!2026".toCharArray());
        var admin=auth.login("administrator","CareOS-Demo!2026".toCharArray());
        EmployeeProfiles profiles=new EmployeeProfiles(db,auth);StaffChat chat=new StaffChat(db,auth);
        profiles.save(doctor,"Avery Demo","Consultation team","Blue");
        assertNotEquals("Avery Demo",profiles.load(admin).name());
        assertThrows(CareException.class,()->profiles.save(doctor,"","","Mint"));
        assertThrows(CareException.class,()->profiles.changePhoto(doctor,new LocalFiles.Payload("broken.png",new byte[]{1,2})));
        byte[] avatar=profiles.changePhoto(doctor,fixturePhoto()).photo();
        assertNotNull(avatar);assertNull(profiles.load(admin).photo());
        assertArrayEquals(avatar,profiles.save(doctor,"Avery Demo","Consultation team","Blue").photo());
        chat.send(doctor,"Fictional scheduling notice.");
        var message=chat.history(admin,false).getFirst();assertEquals("Avery Demo",message.author());
        var shared=chat.avatars(admin,1,false,java.util.Set.of(doctor.userId())).getFirst();
        assertEquals(message.avatarRevision(),shared.revision());assertArrayEquals(avatar,shared.image());
        assertThrows(CareException.class,()->chat.hide(doctor,message.id()));
        assertThrows(CareException.class,()->chat.history(doctor,true));
        chat.hide(admin,message.id());assertTrue(chat.history(doctor,false).isEmpty());
        assertTrue(chat.avatars(admin,1,false,java.util.Set.of(doctor.userId())).isEmpty());
        assertTrue(chat.history(admin,true).getFirst().hidden());
        assertEquals(1L,db.read(c->number(c,"SELECT count(*) FROM audit_logs WHERE action='HIDE_STAFF_MESSAGE'")).longValue());
        Database reopened=new TestDatabase(file);reopened.initialize();AuthenticationService next=new AuthenticationService(reopened);
        var nextDoctor=next.login("doctor","CareOS-Demo!2026".toCharArray());
        var nextProfiles=new EmployeeProfiles(reopened,next);
        assertEquals("Blue",nextProfiles.load(nextDoctor).accent());
        assertArrayEquals(avatar,nextProfiles.load(nextDoctor).photo());
        assertNull(nextProfiles.changePhoto(nextDoctor,null).photo());
        assertTrue(new StaffChat(reopened,next).history(nextDoctor,false).isEmpty());
    }
}
