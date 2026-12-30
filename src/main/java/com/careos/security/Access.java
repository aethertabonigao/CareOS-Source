package com.careos.security;

import java.sql.Connection;
import java.util.*;
import com.careos.exception.CareException;
import static com.careos.repository.Store.rows;

/** Effective grants for one authorization check. SQL aliases are fixed inside this class. */
public final class Access {
    public enum Scope { HOSPITAL, DEPARTMENT, ASSIGNED, LAB, PHARMACY }
    private final long employee;
    private final Map<Permission, Set<Scope>> grants;

    private Access(long employee,Map<Permission, Set<Scope>> grants) {
        this.employee = employee;
        this.grants = grants;
    }

    public static Access load(Connection connection,long employee) throws Exception {
        Map<Permission,Set<Scope>> grants = new EnumMap<>(Permission.class);
        for (var row : rows(connection,"""
                SELECT rp.permission_code,rp.scope FROM user_roles ur
                JOIN role_permissions rp ON rp.role_id=ur.role_id JOIN users u ON u.id=ur.user_id
                WHERE ur.user_id=? AND u.active=1 AND NOT EXISTS(
                    SELECT 1 FROM employee_permission_overrides o WHERE o.employee_id=u.id AND o.permission_code=rp.permission_code
                    AND o.scope=rp.scope AND o.enabled=0)
                UNION
                SELECT o.permission_code,o.scope FROM employee_permission_overrides o JOIN users u ON u.id=o.employee_id
                WHERE o.employee_id=? AND u.active=1 AND o.enabled=1
                """,employee,employee)) {
            Permission permission = Permission.valueOf(row.get("permission_code").replace('.','_').toUpperCase(Locale.ROOT));
            grants.computeIfAbsent(permission,k->EnumSet.noneOf(Scope.class)).add(Scope.valueOf(row.get("scope")));
        }
        return new Access(employee,grants);
    }

    public Set<Permission> permissions(){return Set.copyOf(grants.keySet());}
    public Set<Scope> scopes(Permission permission){return Set.copyOf(grants.getOrDefault(permission,Set.of()));}
    public boolean allows(Permission p){return grants.containsKey(p);}
    public boolean hospital(Permission p){return grants.getOrDefault(p,Set.of()).contains(Scope.HOSPITAL);}
    public Access require(Permission p){
        if (!allows(p)) throw new CareException("Your account does not have permission for this action.");
        return this;
    }
    public Access requireHospital(Permission p){
        if (!hospital(p)) throw new CareException("This action requires hospital-wide permission.");
        return this;
    }

    public String visits(Permission p) {
        List<String> predicates = new ArrayList<>();
        for (Scope scope : grants.getOrDefault(p,Set.of())) predicates.add(switch(scope) {
            case HOSPITAL -> "1=1";
            case DEPARTMENT -> "a.department_id=(SELECT department_id FROM employees WHERE id="+employee+")";
            case ASSIGNED -> switch(p) {
                case QUEUE_CALL, CONSULTATION_SIGN, ADMISSION_PREPARE -> "a.doctor_id="+employee;
                case VITALS_RECORD, ADMISSION_TRANSFER -> "a.nurse_id="+employee;
                default -> "(a.doctor_id="+employee+" OR a.nurse_id="+employee+")";
            };
            case LAB -> "EXISTS(SELECT 1 FROM laboratory_requests lr WHERE lr.appointment_id=a.id)";
            case PHARMACY -> "EXISTS(SELECT 1 FROM prescriptions pr WHERE pr.appointment_id=a.id)";
        });
        return predicates.isEmpty() ? "0=1" : "(" + String.join(" OR ", predicates) + ")";
    }

    public String patients(Permission p) {
        return hospital(p) ? "1=1" : "EXISTS(SELECT 1 FROM appointments a WHERE a.patient_id=p.id AND " + visits(p) + ")";
    }
}
