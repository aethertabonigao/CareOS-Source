package com.careos.modules.administration;

import com.careos.database.Database;
import com.careos.exception.CareException;
import com.careos.security.*;

import java.util.List;
import java.util.Map;

import static com.careos.repository.Store.*;
import static com.careos.security.Permission.*;

public final class DoctorDirectory implements com.careos.remote.Workspace.Doctors {
    public record Profile(long id,Map<String,String> identity,List<Map<String,String>> schedule,boolean canSeeSchedule,boolean canEdit) {}
    public record Details(String specialty,String credentials,String hours,String bio) {}
    private final Database db;
    private final AuthenticationService auth;
    public DoctorDirectory(Database db,AuthenticationService auth){this.db=db;this.auth=auth;}

    public List<Map<String,String>> list(Session session){
        auth.access(session).requireHospital(DOCTOR_DIRECTORY);
        return db.read(c->rows(c,"""
            SELECT e.id AS "Doctor",e.name AS "Name",d.name AS "Department",u.email AS "Work email",
              COALESCE(NULLIF(dd.specialty,''),'Unlisted') AS "Specialty"
            FROM employees e JOIN users u ON u.id=e.id JOIN departments d ON d.id=e.department_id
            LEFT JOIN doctor_details dd ON dd.doctor_id=e.id WHERE u.role='DOCTOR' AND u.active=1 ORDER BY e.name
            """));
    }

    public Profile profile(Session session,long doctor){
        Access access=auth.access(session).requireHospital(DOCTOR_DIRECTORY);
        return db.transaction(c->{
            var doctors=rows(c,"""
                SELECT e.name AS "Name",COALESCE(pr.display_name,e.name) AS "Display name",d.name AS "Department",
                  u.email AS "Work email",COALESCE(NULLIF(pr.headline,''),'Physician') AS "Title",
                  COALESCE(dd.specialty,'') AS "Specialty",COALESCE(dd.credentials,'') AS "Credentials",
                  COALESCE(dd.clinic_hours,'') AS "Clinic hours",COALESCE(dd.bio,'') AS "Professional bio"
                FROM employees e JOIN users u ON u.id=e.id JOIN departments d ON d.id=e.department_id
                LEFT JOIN employee_profiles pr ON pr.user_id=e.id LEFT JOIN doctor_details dd ON dd.doctor_id=e.id
                WHERE u.role='DOCTOR' AND u.active=1 AND e.id=?
                """,doctor);
            if(doctors.isEmpty())throw new CareException("The selected physician is unavailable.");
            boolean show=access.allows(VISIT_VIEW);
            var schedule=show?rows(c,"""
                SELECT a.id AS "Visit",a.starts_at AS "Appointment",d.name AS "Department",a.status AS "Status"
                FROM appointments a JOIN departments d ON d.id=a.department_id WHERE a.doctor_id=? AND
                """+access.visits(VISIT_VIEW)+" ORDER BY a.starts_at DESC LIMIT 80",doctor):List.<Map<String,String>>of();
            return new Profile(doctor,doctors.getFirst(),schedule,show,doctor==session.userId()||access.hospital(ACCESS_MANAGE));
        });
    }

    public void update(Session session,long doctor,Details data){
        Access access=auth.access(session).requireHospital(DOCTOR_DIRECTORY);
        if(doctor!=session.userId())access.requireHospital(ACCESS_MANAGE);
        String specialty=optional(data.specialty(),85),credentials=optional(data.credentials(),180),
            hours=optional(data.hours(),140),bio=optional(data.bio(),1200);
        db.transaction(c->{
            if(number(c,"SELECT count(*) FROM users WHERE id=? AND role='DOCTOR' AND active=1",doctor)!=1)
                throw new CareException("The selected physician is unavailable.");
            execute(c,"""
                INSERT INTO doctor_details VALUES(?,?,?,?,?) ON CONFLICT(doctor_id) DO UPDATE SET specialty=excluded.specialty,
                    credentials=excluded.credentials,clinic_hours=excluded.clinic_hours,bio=excluded.bio
                """,doctor,specialty,credentials,hours,bio);
            audit(c,session.userId(),"EDIT_DOCTOR_PROFILE",doctor);
            return null;
        });
    }

    private static String optional(String value,int max){
        String text=value==null?"":value.strip();
        if(text.length()>max)throw new CareException("Limit this profile field to "+max+" characters.");
        return text;
    }
}
