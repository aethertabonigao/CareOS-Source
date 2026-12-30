package com.careos.modules.administration;

import com.careos.database.Database;
import com.careos.exception.CareException;
import com.careos.model.Role;
import com.careos.security.*;
import java.util.*;
import static com.careos.repository.Store.*;
import static com.careos.security.Permission.*;
import static com.careos.modules.administration.EmployeeAccounts.required;

public final class AccessAdministration implements com.careos.remote.Workspace.Administration {
    public record EmployeeAccount(long id,String username) {public String toString(){return username;}}
    public record RoleEntry(long id,String code,String name) {public String toString(){return name;}}
    public record Grant(String permission,String scope) {}
    public record Catalog(List<EmployeeAccount> employees,List<RoleEntry> roles) {}
    public record Membership(List<RoleEntry> assigned,List<Grant> effective) {}
    public record Checklist(boolean editable,String hint,Set<Grant> selected) {}
    public record Department(long id,String name){@Override public String toString(){return name;}}
    public record AccountDirectory(List<Department> departments,List<Role> registrableRoles,List<Map<String,String>> accounts) {}
    private final Database db;
    private final AuthenticationService auth;
    public AccessAdministration(Database db,AuthenticationService auth){this.db=db;this.auth=auth;}
    private void authorize(Session session){auth.access(session).requireHospital(ACCESS_MANAGE);}

    public Catalog catalog(Session session){
        authorize(session);
        return db.read(c->new Catalog(rows(c,"SELECT u.id,u.username FROM users u JOIN employees e ON u.id=e.id ORDER BY u.username").stream().map(r->new EmployeeAccount(Long.parseLong(r.get("id")),r.get("username"))).toList(),
            rows(c,"SELECT * FROM roles ORDER BY name").stream().map(AccessAdministration::role).toList()));
    }

    public Membership membership(Session session,long employee){
        authorize(session);
        return db.read(c->new Membership(
            rows(c,"SELECT r.* FROM roles r JOIN user_roles ur ON ur.role_id=r.id WHERE ur.user_id=? ORDER BY r.name",employee).stream().map(AccessAdministration::role).toList(),
            List.copyOf(effective(c,employee))));
    }

    public AccountDirectory accounts(Session session){
        authorize(session);
        return db.read(c->new AccountDirectory(
            rows(c,"SELECT id,name FROM departments ORDER BY lower(name)").stream()
                .map(d->new Department(Long.parseLong(d.get("id")),d.get("name"))).toList(),
            Arrays.stream(Role.values()).filter(r->r!=Role.ADMINISTRATOR&&r!=Role.PATIENT).toList(),
            rows(c,"""
                    SELECT u.id AS "Employee",e.name AS "Name",u.username AS "Username",u.email AS "Email",d.name AS "Department",
                    u.role AS "Primary role",CASE u.active WHEN 1 THEN 'Active' ELSE 'Inactive' END AS "Status"
                    FROM users u JOIN employees e ON e.id=u.id JOIN departments d ON d.id=e.department_id
                    ORDER BY lower(e.name)
                    """)));
    }

    public long createDepartment(Session session,String name){
        authorize(session);
        String cleaned=required(name,80,"a department name");
        return db.transaction(c->{
            if(number(c,"SELECT count(*) FROM departments WHERE lower(name)=lower(?)",cleaned)>0)
                throw new CareException("A department with that name already exists.");
            long id=insert(c,"INSERT INTO departments(name) VALUES(?)",cleaned);
            audit(c,session.userId(),"CREATE_DEPARTMENT",id);return id;
        });
    }

    public long createAccount(Session session,String name,String username,String email,long department,Role role,char[] password){
        try{
            authorize(session);
            var identity=EmployeeAccounts.validate(name,username,email);
            Passwords.validateNew(password);
            String passwordHash=Passwords.hash(password);
            return db.transaction(c->{
                long account=EmployeeAccounts.provision(c,identity,department,role,passwordHash,0);
                audit(c,session.userId(),"CREATE_EMPLOYEE_ACCOUNT",account);
                return account;
            });
        }finally{if(password!=null)Arrays.fill(password,'\0');}
    }

    private static RoleEntry role(java.util.Map<String,String> row){return new RoleEntry(Long.parseLong(row.get("id")),row.get("code"),row.get("name"));}

    public void assign(Session session,long employee,long role,boolean add){
        authorize(session);
        db.transaction(c->{
            if(number(c,"SELECT count(*) FROM roles WHERE id=? AND code='ADMINISTRATOR'",role)>0) throw new CareException("The baseline administrator role is protected.");
            if(number(c,"SELECT count(*) FROM roles WHERE id=?",role)==0 || number(c,"SELECT count(*) FROM employees WHERE id=?",employee)==0) throw new CareException("Select a valid role and employee.");
            int changed=add?execute(c,"INSERT INTO user_roles VALUES(?,?) ON CONFLICT DO NOTHING",employee,role):execute(c,"DELETE FROM user_roles WHERE user_id=? AND role_id=?",employee,role);
            if(changed>0) audit(c,session.userId(),(add?"ASSIGN_ROLE_":"REVOKE_ROLE_")+role,employee);
            return null;
        });
    }

    public void duplicate(Session session,long base,String name){
        authorize(session);
        String clean=name==null?"":name.strip();
        if(clean.length()<3||clean.length()>55) throw new CareException("Enter a role name between 3 and 55 characters.");
        db.transaction(c->{
            if(number(c,"SELECT count(*) FROM roles WHERE id=?",base)==0) throw new CareException("Select a valid source role.");
            if(number(c,"SELECT count(*) FROM roles WHERE lower(name)=lower(?)",clean)>0) throw new CareException("A role with that name already exists.");
            long role=insert(c,"INSERT INTO roles(code,name) VALUES(?,?)","CUSTOM_"+java.util.UUID.randomUUID(),clean);
            execute(c,"INSERT INTO role_permissions SELECT ?,permission_code,scope FROM role_permissions WHERE role_id=? AND permission_code<>?",role,base,ACCESS_MANAGE.code());
            audit(c,session.userId(),"CREATE_ROLE",role);return null;
        });
    }

    public List<Grant> grants(Session session,long role){
        authorize(session);
        return db.read(c->rows(c,"SELECT permission_code,scope FROM role_permissions WHERE role_id=? ORDER BY permission_code,scope",role).stream().map(r->new Grant(r.get("permission_code"),r.get("scope"))).toList());
    }

    public void grant(Session session,long role,Permission permission,Access.Scope scope,boolean add){
        authorize(session);
        db.transaction(c->{
            if(number(c,"SELECT count(*) FROM roles WHERE id=? AND substr(code,1,7)='CUSTOM_'",role)==0 || permission==ACCESS_MANAGE) throw new CareException("Baseline roles and access administration are protected.");
            if(!scopes(permission).contains(scope)) throw new CareException("This scope is unavailable for the selected permission.");
            int changed=add?execute(c,"INSERT INTO role_permissions VALUES(?,?,?) ON CONFLICT DO NOTHING",role,permission.code(),scope.name()):execute(c,"DELETE FROM role_permissions WHERE role_id=? AND permission_code=? AND scope=?",role,permission.code(),scope.name());
            if(changed>0) audit(c,session.userId(),(add?"GRANT_":"REVOKE_")+permission.code()+"_"+scope.name(),role);
            return null;
        });
    }

    public static Set<Access.Scope> scopes(Permission permission){
        return switch(permission){
            case DASHBOARD_VIEW,PATIENT_CREATE,APPOINTMENT_BOOK,INVENTORY_VIEW,INVENTORY_RECEIVE,WORKFORCE_VIEW,AUDIT_VIEW,
                 BED_VIEW,BED_CLEAN,CHAT_USE,CHAT_MONITOR,DOCTOR_DIRECTORY,HOSPITAL_LAYOUT_EDIT,MEDICINE_IMAGE_EDIT,ACCESS_MANAGE
                -> EnumSet.of(Access.Scope.HOSPITAL);
            case LAB_VIEW,LAB_RELEASE -> EnumSet.of(Access.Scope.LAB,Access.Scope.HOSPITAL,Access.Scope.DEPARTMENT);
            case PHARMACY_VIEW,PHARMACY_DISPENSE -> EnumSet.of(Access.Scope.PHARMACY,Access.Scope.HOSPITAL,Access.Scope.DEPARTMENT);
            case VISIT_VIEW -> EnumSet.allOf(Access.Scope.class);
            default -> EnumSet.of(Access.Scope.HOSPITAL,Access.Scope.DEPARTMENT,Access.Scope.ASSIGNED);
        };
    }

    public Checklist checklist(Session session,long id,boolean employee){
        authorize(session);
        return db.read(c->checklist(c,id,employee));
    }

    public void saveChecklist(Session session,long id,boolean employee,Set<Grant> before,Set<Grant> after){
        authorize(session);
        if(!allowedChanges(before,after))throw new CareException("The checklist includes a protected or invalid permission.");
        db.transaction(c->{
            Checklist current=checklist(c,id,employee);
            if(!current.editable())throw new CareException("This access checklist is protected.");
            if(!current.selected().equals(before))throw new CareException("Access changed while this checklist was open. Reload it and try again.");
            Set<Grant> changes=new HashSet<>(before);changes.addAll(after);
            if(employee){
                Set<Grant> inherited=inherited(c,id);
                for(Grant grant:changes){
                    boolean enabled=after.contains(grant);
                    if(enabled==before.contains(grant))continue;
                    if(enabled==inherited.contains(grant))execute(c,"DELETE FROM employee_permission_overrides WHERE employee_id=? AND permission_code=? AND scope=?",id,grant.permission(),grant.scope());
                    else execute(c,"""
                        INSERT INTO employee_permission_overrides VALUES(?,?,?,?)
                        ON CONFLICT(employee_id,permission_code,scope) DO UPDATE SET enabled=excluded.enabled
                        """,id,grant.permission(),grant.scope(),enabled?1:0);
                }
            }else{
                for(Grant grant:changes){
                    if(after.contains(grant)&&!before.contains(grant))execute(c,"INSERT INTO role_permissions VALUES(?,?,?)",id,grant.permission(),grant.scope());
                    if(!after.contains(grant)&&before.contains(grant))execute(c,"DELETE FROM role_permissions WHERE role_id=? AND permission_code=? AND scope=?",id,grant.permission(),grant.scope());
                }
            }
            if(!before.equals(after))audit(c,session.userId(),employee?"EDIT_EMPLOYEE_PERMISSION_CHECKLIST":"EDIT_ROLE_PERMISSION_CHECKLIST",id);
            return null;
        });
    }

    public void resetEmployeeChecklist(Session session,long id){
        authorize(session);
        db.transaction(c->{
            if(!checklist(c,id,true).editable())throw new CareException("The administrator account is protected.");
            if(execute(c,"DELETE FROM employee_permission_overrides WHERE employee_id=?",id)>0)
                audit(c,session.userId(),"RESET_EMPLOYEE_PERMISSION_CHECKLIST",id);
            return null;
        });
    }

    private static Checklist checklist(java.sql.Connection c,long id,boolean employee)throws Exception{
        if(employee){
            var found=rows(c,"SELECT u.role,u.active FROM users u JOIN employees e ON e.id=u.id WHERE u.id=?",id);
            if(found.isEmpty())throw new CareException("Select an employee.");
            var account=found.getFirst();
            boolean editable=!account.get("role").equals("ADMINISTRATOR")&&account.get("active").equals("1");
            return new Checklist(editable,editable?"Changes apply to this employee. Reset to inherit their role permissions.":"This employee's checklist is protected.",effective(c,id));
        }
        var role=rows(c,"SELECT code FROM roles WHERE id=?",id);
        if(role.isEmpty())throw new CareException("Select a role.");
        boolean editable=role.getFirst().get("code").startsWith("CUSTOM_");
        return new Checklist(editable,editable?"Changes apply to everyone assigned to this custom role.":"Duplicate this baseline role to edit a shared checklist.",
            grantSet(rows(c,"SELECT permission_code,scope FROM role_permissions WHERE role_id=?",id)));
    }

    private static Set<Grant> effective(java.sql.Connection c,long employee)throws Exception{
        Access access=Access.load(c,employee);
        Set<Grant> checks=new LinkedHashSet<>();
        for(Permission p:Permission.values())for(Access.Scope scope:Access.Scope.values())
            if(access.scopes(p).contains(scope))checks.add(new Grant(p.code(),scope.name()));
        return checks;
    }

    private static Set<Grant> inherited(java.sql.Connection c,long employee)throws Exception{
        return grantSet(rows(c,"""
            SELECT DISTINCT rp.permission_code,rp.scope FROM user_roles ur JOIN role_permissions rp ON rp.role_id=ur.role_id WHERE ur.user_id=?
            """,employee));
    }

    private static Set<Grant> grantSet(List<Map<String,String>> rows){
        return new LinkedHashSet<>(rows.stream().map(row->new Grant(row.get("permission_code"),row.get("scope"))).toList());
    }

    private static boolean allowedChanges(Set<Grant> before,Set<Grant> after){
        for(Grant grant:before)if(!after.contains(grant)&&grant.permission().equals(ACCESS_MANAGE.code()))return false;
        for(Grant grant:after){
            if(before.contains(grant))continue;
            var permission=Arrays.stream(Permission.values()).filter(p->p.code().equals(grant.permission())).findFirst();
            if(permission.isEmpty()||permission.get()==ACCESS_MANAGE||scopes(permission.get()).stream().noneMatch(scope->scope.name().equals(grant.scope())))return false;
        }
        return true;
    }
}
