package com.careos.modules.patients;

import com.careos.database.Database;
import com.careos.exception.CareException;
import com.careos.modules.files.LocalFiles;
import com.careos.security.*;

import java.nio.file.Path;
import java.sql.Connection;
import java.util.List;
import java.util.Map;

import static com.careos.repository.Store.*;
import static com.careos.security.Permission.*;

public final class PatientFiles implements com.careos.remote.Workspace.Files {
    public record Listing(boolean canUpload,List<Map<String,String>> files) {}
    private final Database db;
    private final AuthenticationService auth;

    public PatientFiles(Database db,AuthenticationService auth){this.db=db;this.auth=auth;}

    public Listing list(Session session,long patient){
        Access access=auth.access(session);
        if(!access.allows(PATIENT_FILE_VIEW))return null;
        return db.read(c->{
            if(!hasAccess(c,access,patient,PATIENT_FILE_VIEW))return null;
            return new Listing(hasAccess(c,access,patient,PATIENT_FILE_UPLOAD),rows(c,"""
                SELECT f.id AS "File",f.name AS "Name",printf('%,d',length(f.content)) AS "Bytes",
                    e.name AS "Uploaded by",f.uploaded_at AS "Uploaded (UTC)"
                FROM patient_files f JOIN employees e ON e.id=f.uploader_id WHERE f.patient_id=? ORDER BY f.id DESC
                """,patient));
        });
    }

    public long upload(Session session,long patient,Path source){
        return uploadContent(session,patient,LocalFiles.read(source,false));
    }

    @Override public long uploadContent(Session session,long patient,LocalFiles.Payload content){
        Access access=auth.access(session).require(PATIENT_VIEW).require(PATIENT_FILE_VIEW).require(PATIENT_FILE_UPLOAD);
        var payload=LocalFiles.validate(content,false);
        return db.transaction(c->{
            if(!hasAccess(c,access,patient,PATIENT_FILE_VIEW)||!hasAccess(c,access,patient,PATIENT_FILE_UPLOAD))
                throw new CareException("This chart is outside your attachment access.");
            long file=insert(c,"INSERT INTO patient_files(patient_id,uploader_id,name,content) VALUES(?,?,?,?)",
                patient,session.userId(),payload.name(),payload.bytes());
            audit(c,session.userId(),"UPLOAD_PATIENT_FILE",file);
            return file;
        });
    }

    public void export(Session session,long patient,long file,Path destination){
        LocalFiles.save(destination,download(session,patient,file));
    }

    @Override public byte[] download(Session session,long patient,long file){
        Access access=auth.access(session).require(PATIENT_VIEW).require(PATIENT_FILE_VIEW);
        return db.transaction(c->{
            if(!hasAccess(c,access,patient,PATIENT_FILE_VIEW))throw new CareException("This chart is outside your attachment access.");
            try(var query=statement(c,"SELECT content FROM patient_files WHERE id=? AND patient_id=?",file,patient);
                var result=query.executeQuery()){
                if(!result.next())throw new CareException("The attachment is unavailable.");
                byte[] content=result.getBytes(1);
                audit(c,session.userId(),"READ_PATIENT_FILE_FOR_EXPORT",file);
                return content;
            }
        });
    }

    private static boolean hasAccess(Connection c,Access access,long patient,Permission permission)throws Exception{
        return number(c,"SELECT count(*) FROM patients p WHERE p.id=? AND "+access.patients(PATIENT_VIEW)+" AND "+access.patients(permission),patient)>0;
    }
}
