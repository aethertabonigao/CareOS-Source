package com.careos.modules.dashboard;

import com.careos.database.Database;
import com.careos.exception.CareException;
import com.careos.modules.files.LocalFiles;
import com.careos.security.*;
import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.sql.Connection;
import java.util.List;
import java.util.UUID;
import javax.imageio.ImageIO;
import static com.careos.repository.Store.*;

public final class EmployeeProfiles implements com.careos.remote.Workspace.Profiles {
    public static final List<String> ACCENTS=List.of("Mint","Blue","Violet","Amber");
    public record Profile(String name,String headline,String accent,byte[] photo) {
        public Profile(String name,String headline,String accent){this(name,headline,accent,null);}
        public String initials(){
            return java.util.Arrays.stream(name.split("\\s+")).limit(2)
                .map(part->part.substring(0,part.offsetByCodePoints(0,1)).toUpperCase(java.util.Locale.ROOT))
                .reduce("",String::concat);
        }
    }
    private final Database db;
    private final AuthenticationService auth;
    public EmployeeProfiles(Database db,AuthenticationService auth){this.db=db;this.auth=auth;}
    public Profile load(Session session){
        auth.require(session);
        return db.read(c->readProfile(c,session.userId()));
    }
    public Profile save(Session session,String name,String headline,String accent){
        auth.require(session);
        String display=name==null?"":name.strip(),subtitle=headline==null?"":headline.strip();
        if(display.isBlank()||display.length()>60||subtitle.length()>90||!ACCENTS.contains(accent)||display.chars().anyMatch(Character::isISOControl)||subtitle.chars().anyMatch(Character::isISOControl))
            throw new CareException("Enter a display name up to 60 characters, a headline up to 90, and a listed avatar color.");
        return db.transaction(c->{
            execute(c,"""
                INSERT INTO employee_profiles(user_id,display_name,headline,accent) VALUES(?,?,?,?)
                ON CONFLICT(user_id) DO UPDATE SET display_name=excluded.display_name, headline=excluded.headline,accent=excluded.accent
                """,session.userId(),display,subtitle,accent);
            return readProfile(c,session.userId());
        });
    }

    public Profile changePhoto(Session session,LocalFiles.Payload source){
        auth.require(session);
        byte[] photo=source==null?null:thumbnail(LocalFiles.validate(source,true).bytes());
        return db.transaction(c->{
            if(photo==null)execute(c,"DELETE FROM employee_avatars WHERE user_id=?",session.userId());
            else execute(c,"""
                INSERT INTO employee_avatars(user_id,revision,content) VALUES(?,?,?)
                ON CONFLICT(user_id) DO UPDATE SET revision=excluded.revision,content=excluded.content
                """,session.userId(),UUID.randomUUID().toString(),photo);
            return readProfile(c,session.userId());
        });
    }

    private static Profile readProfile(Connection c,long user)throws Exception{
        try(var query=statement(c,"""
                SELECT COALESCE(p.display_name,e.name),COALESCE(p.headline,d.name),COALESCE(p.accent,'Mint'),a.content
                FROM employees e JOIN departments d ON d.id=e.department_id
                LEFT JOIN employee_profiles p ON p.user_id=e.id LEFT JOIN employee_avatars a ON a.user_id=e.id
                WHERE e.id=?
                """,user);var result=query.executeQuery()){
            if(!result.next())throw new CareException("This employee profile is unavailable.");
            return new Profile(result.getString(1),result.getString(2),result.getString(3),result.getBytes(4));
        }
    }

    private static byte[] thumbnail(byte[] validated){
        try{
            var source=ImageIO.read(new ByteArrayInputStream(validated));
            int size=Math.min(source.getWidth(),source.getHeight());
            int x=(source.getWidth()-size)/2,y=(source.getHeight()-size)/2;
            var output=new BufferedImage(128,128,BufferedImage.TYPE_INT_RGB);
            var brush=output.createGraphics();
            try{
                brush.setColor(new Color(20,41,48));brush.fillRect(0,0,128,128);
                brush.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                brush.drawImage(source,0,0,128,128,x,y,x+size,y+size,null);
            }finally{brush.dispose();}
            var encoded=new ByteArrayOutputStream();
            if(!ImageIO.write(output,"jpeg",encoded))throw new IOException("JPEG encoder unavailable");
            return encoded.toByteArray();
        }catch(IOException invalid){
            throw new CareException("Could not prepare the profile photo.",invalid);
        }
    }
}
