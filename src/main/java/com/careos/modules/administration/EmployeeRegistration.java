package com.careos.modules.administration;

import com.careos.database.Database;
import com.careos.exception.CareException;
import com.careos.model.Role;
import com.careos.modules.notifications.NotificationInbox;
import com.careos.security.*;
import java.sql.Connection;
import java.util.*;
import static com.careos.repository.Store.*;
import static com.careos.security.Permission.ACCESS_MANAGE;

public final class EmployeeRegistration implements com.careos.remote.Workspace.Registration {
    private final Database db;
    private final AuthenticationService auth;
    public EmployeeRegistration(Database db,AuthenticationService auth){this.db=db;this.auth=auth;}

    /** A sign-in screen request does not provision a user, employee or role. */
    public long request(String name,String username,String email,char[] password){
        try{
            var identity=EmployeeAccounts.validate(name,username,email);
            Passwords.validateNew(password);
            String passwordHash=Passwords.hash(password);
            return db.transaction(c->{
                EmployeeAccounts.requireAvailable(c,identity,0);
                long request=insert(c,"INSERT INTO account_requests(full_name,username,email,password_hash) VALUES(?,?,?,?)",
                    identity.name(),identity.username(),identity.email(),passwordHash);
                execute(c,"""
                    INSERT INTO inbox_notifications(employee_id,kind,entity_id,title,detail)
                    SELECT DISTINCT u.id,'REGISTRATION',?,'New staff registration','An employee account request is waiting for review.'
                    FROM users u JOIN user_roles ur ON ur.user_id=u.id JOIN role_permissions rp ON rp.role_id=ur.role_id
                    WHERE u.active=1 AND rp.permission_code=? AND rp.scope='HOSPITAL'
                    """,request,ACCESS_MANAGE.code());
                execute(c,"INSERT INTO audit_logs(actor_id,action,entity_id) VALUES(NULL,'SUBMIT_ACCOUNT_REQUEST',?)",request);return request;
            });
        }finally{if(password!=null)Arrays.fill(password,'\0');}
    }

    public List<Map<String,String>> requests(Session session){
        auth.access(session).requireHospital(ACCESS_MANAGE);
        return db.read(c->rows(c,"""
            SELECT q.id AS "Request",q.full_name AS "Name",q.username AS "Username",q.email AS "Email",q.requested_at AS "Submitted",
                   q.status AS "Status",e.name AS "Reviewer",q.reviewed_at AS "Reviewed"
            FROM account_requests q LEFT JOIN employees e ON e.id=q.reviewer_id
            ORDER BY (q.status='PENDING') DESC,q.id DESC LIMIT 500
            """));
    }

    public long approve(Session session,long id,long department,Role role){
        auth.access(session).requireHospital(ACCESS_MANAGE);
        return db.transaction(c->{
            var pending=rows(c,"SELECT full_name,username,email,password_hash FROM account_requests WHERE id=? AND status='PENDING'",id);
            if(pending.isEmpty())throw new CareException("This registration has already been reviewed or is unavailable.");
            var applicant=pending.getFirst();
            var identity=new EmployeeAccounts.Identity(applicant.get("full_name"),applicant.get("username"),applicant.get("email"));
            long employee=EmployeeAccounts.provision(c,identity,department,role,applicant.get("password_hash"),id);
            review(c,session,id,"APPROVED",employee);
            NotificationInbox.add(c,employee,NotificationInbox.Kind.ACCOUNT,id,"Your account was approved","Welcome to CareOS. Open Settings to customize your profile.");
            return employee;
        });
    }

    public void decline(Session session,long id){
        auth.access(session).requireHospital(ACCESS_MANAGE);
        db.transaction(c->{review(c,session,id,"DECLINED",null);return null;});
    }

    private static void review(Connection c,Session session,long request,String status,Long employee)throws Exception {
        int changed=execute(c,"""
            UPDATE account_requests SET status=?,reviewer_id=?,reviewed_at=CURRENT_TIMESTAMP,password_hash=NULL,employee_id=?
            WHERE id=? AND status='PENDING'
            """,status,session.userId(),employee,request);
        if(changed!=1)throw new CareException("This registration has already been reviewed or is unavailable.");
        execute(c,"UPDATE inbox_notifications SET read_at=CURRENT_TIMESTAMP WHERE kind='REGISTRATION' AND entity_id=? AND read_at IS NULL",request);
        audit(c,session.userId(),status.equals("APPROVED")?"APPROVE_ACCOUNT_REQUEST":"DECLINE_ACCOUNT_REQUEST",request);
    }
}
