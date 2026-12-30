package com.careos.database;

import com.careos.model.Role;
import com.careos.security.Permission;
import java.sql.Connection;
import java.util.List;
import static com.careos.repository.Store.*;
import static com.careos.security.Permission.*;

final class EnterpriseMigration {
    private EnterpriseMigration() {}

    static void upgrade(Connection c) throws Exception {
        long version = number(c, "SELECT max(version) FROM schema_version");
        if (version<1 || version>10) throw new IllegalStateException("Unsupported CareOS database version " + version);
        if(version==1) migrateAccess(c);
        if(version<3) migrateInpatient(c);
        if(version<4) Database.applyScript(c,"/db/V4__preferences.sql");
        if(version<5) migrateWorkspaceTools(c);
        if(version<6){
            Database.applyScript(c,"/db/V6__profiles_chat.sql");
            for(Permission p:List.of(CHAT_USE,CHAT_MONITOR))execute(c,"INSERT INTO permissions VALUES(?) ON CONFLICT DO NOTHING",p.code());
            for(Role role:Role.values())if(role!=Role.PATIENT)grant(c,role,"HOSPITAL",CHAT_USE);
            grant(c,Role.ADMINISTRATOR,"HOSPITAL",CHAT_MONITOR);
        }
        if(version<7)Database.applyScript(c,"/db/V7__registration_notifications.sql");
        if(version<8){
            Database.applyScript(c,"/db/V8__hospital_workspace.sql");
            for(Permission p:List.of(PATIENT_FILE_VIEW,PATIENT_FILE_UPLOAD,MEDICINE_IMAGE_EDIT,DOCTOR_DIRECTORY,HOSPITAL_LAYOUT_EDIT))
                execute(c,"INSERT INTO permissions VALUES(?) ON CONFLICT DO NOTHING",p.code());
            grant(c,Role.ADMINISTRATOR,"HOSPITAL",PATIENT_FILE_VIEW,PATIENT_FILE_UPLOAD,MEDICINE_IMAGE_EDIT,HOSPITAL_LAYOUT_EDIT);
            grant(c,Role.RECEPTIONIST,"HOSPITAL",PATIENT_FILE_VIEW,PATIENT_FILE_UPLOAD);
            grant(c,Role.DOCTOR,"ASSIGNED",PATIENT_FILE_VIEW,PATIENT_FILE_UPLOAD);
            grant(c,Role.NURSE,"ASSIGNED",PATIENT_FILE_VIEW,PATIENT_FILE_UPLOAD);
            grant(c,Role.PHARMACIST,"HOSPITAL",MEDICINE_IMAGE_EDIT);
            for(Role role:Role.values())if(role!=Role.PATIENT)grant(c,role,"HOSPITAL",DOCTOR_DIRECTORY);
        }
        if(version<9)Database.applyScript(c,"/db/V9__conversation_tools.sql");
        if(version<10)Database.applyScript(c,"/db/V10__profile_photos.sql");
    }

    private static void migrateAccess(Connection c)throws Exception {
        Database.applyScript(c, "/db/V2__enterprise.sql");
        for (Permission p : Permission.values()) execute(c,"INSERT INTO permissions VALUES(?)",p.code());
        for (Role role : Role.values()) {
            if (role == Role.PATIENT) continue;
            execute(c,"INSERT INTO roles(code,name) VALUES(?,?)",role.name(),role.label());
        }
        execute(c,"INSERT INTO user_roles SELECT e.id,r.id FROM employees e JOIN users u ON u.id=e.id JOIN roles r ON r.code=u.role");
        for (Role role : Role.values()) if (role != Role.PATIENT) grant(c,role,"HOSPITAL",DASHBOARD_VIEW);
        grant(c,Role.ADMINISTRATOR,"HOSPITAL",PATIENT_VIEW,VISIT_VIEW,AUDIT_VIEW,WORKFORCE_VIEW,ACCESS_MANAGE,BILL_VIEW,INVENTORY_VIEW,LAB_VIEW,PHARMACY_VIEW);
        grant(c,Role.RECEPTIONIST,"HOSPITAL",PATIENT_VIEW,PATIENT_CREATE,VISIT_VIEW,APPOINTMENT_BOOK,APPOINTMENT_CHANGE,QUEUE_CHECK_IN);
        grant(c,Role.DOCTOR,"ASSIGNED",PATIENT_VIEW,VISIT_VIEW,CLINICAL_VIEW,QUEUE_CALL,CONSULTATION_SIGN);
        grant(c,Role.NURSE,"ASSIGNED",PATIENT_VIEW,VISIT_VIEW,CLINICAL_VIEW,VITALS_RECORD);
        grant(c,Role.CASHIER,"HOSPITAL",VISIT_VIEW,BILL_VIEW,PAYMENT_RECORD,VISIT_CLOSE);
        grant(c,Role.LABORATORY_TECHNICIAN,"LAB",VISIT_VIEW,LAB_VIEW,LAB_RELEASE);
        grant(c,Role.PHARMACIST,"PHARMACY",VISIT_VIEW,PHARMACY_VIEW,PHARMACY_DISPENSE);
        grant(c,Role.PHARMACIST,"HOSPITAL",INVENTORY_VIEW);
    }

    private static void migrateInpatient(Connection c)throws Exception {
        Database.applyScript(c,"/db/V3__inpatient.sql");
        for(Permission permission:Permission.values())execute(c,"INSERT INTO permissions VALUES(?) ON CONFLICT DO NOTHING",permission.code());
        grant(c,Role.ADMINISTRATOR,"HOSPITAL",ADMISSION_VIEW,ADMISSION_CREATE,ADMISSION_TRANSFER,ADMISSION_DISCHARGE,ADMISSION_BILL,BED_VIEW,BED_CLEAN);
        grant(c,Role.DOCTOR,"ASSIGNED",ADMISSION_VIEW,ADMISSION_PREPARE);
        grant(c,Role.NURSE,"ASSIGNED",ADMISSION_VIEW,ADMISSION_TRANSFER);
        grant(c,Role.NURSE,"HOSPITAL",BED_VIEW,BED_CLEAN);
        grant(c,Role.CASHIER,"HOSPITAL",ADMISSION_VIEW,ADMISSION_BILL,ADMISSION_PAYMENT);
    }

    private static void grant(Connection c,Role role,String scope,Permission... permissions) throws Exception {
        for (Permission p : permissions) execute(c,"INSERT INTO role_permissions SELECT id,?,? FROM roles WHERE code=?",p.code(),scope,role.name());
    }

    private static void migrateWorkspaceTools(Connection c)throws Exception {
        Database.applyScript(c,"/db/V5__workspace_tools.sql");
        for(Permission permission:List.of(PATIENT_MEMO,INVENTORY_RECEIVE))
            execute(c,"INSERT INTO permissions VALUES(?) ON CONFLICT DO NOTHING",permission.code());
        grant(c,Role.ADMINISTRATOR,"HOSPITAL",PATIENT_MEMO,INVENTORY_RECEIVE);
        grant(c,Role.RECEPTIONIST,"HOSPITAL",PATIENT_MEMO);
        grant(c,Role.DOCTOR,"ASSIGNED",PATIENT_MEMO);
        grant(c,Role.NURSE,"ASSIGNED",PATIENT_MEMO);
        grant(c,Role.PHARMACIST,"HOSPITAL",INVENTORY_RECEIVE);
    }
}
