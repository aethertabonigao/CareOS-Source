package com.careos.modules.administration;

import com.careos.exception.CareException;
import com.careos.model.Role;
import java.sql.Connection;
import java.util.Locale;
import static com.careos.repository.Store.*;

final class EmployeeAccounts {
    record Identity(String name,String username,String email){}
    private EmployeeAccounts(){}

    static Identity validate(String name,String username,String email){
        String display=required(name,100,"an employee name");
        String login=required(username,40,"a username").toLowerCase(Locale.ROOT);
        String address=required(email,120,"an email address");
        if(!login.matches("[a-z0-9][a-z0-9._-]{2,39}"))
            throw new CareException("Use a username of 3 to 40 characters with letters, numbers, dots, underscores or hyphens.");
        if(!address.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))throw new CareException("Enter a valid email address.");
        return new Identity(display,login,address);
    }

    static void requireAvailable(Connection c,Identity identity,long ignoreRequest)throws Exception {
        var login=identity.username();var email=identity.email();
        if(number(c,"SELECT count(*) FROM users WHERE username IN (?,?) OR email IN (?,?)",login,email,login,email)>0)
            throw new CareException("This username or email is already registered.");
        if(number(c,"SELECT count(*) FROM account_requests WHERE status='PENDING' AND id<>? AND (username IN (?,?) OR email IN (?,?))",ignoreRequest,login,email,login,email)>0)
            throw new CareException("A request for this username or email is already waiting for approval.");
    }

    static long provision(Connection c,Identity identity,long department,Role role,String passwordHash,long request)throws Exception {
        if(role==null||role==Role.ADMINISTRATOR||role==Role.PATIENT)throw new CareException("Select a supported employee role.");
        if(number(c,"SELECT count(*) FROM departments WHERE id=?",department)!=1)throw new CareException("Select a valid department.");
        requireAvailable(c,identity,request);
        long employee=insert(c,"INSERT INTO users(username,email,password_hash,role) VALUES(?,?,?,?)",identity.username(),identity.email(),passwordHash,role.name());
        execute(c,"INSERT INTO employees(id,name,department_id) VALUES(?,?,?)",employee,identity.name(),department);
        if(execute(c,"INSERT INTO user_roles SELECT ?,id FROM roles WHERE code=?",employee,role.name())!=1)throw new CareException("The selected employee role is not configured.");
        execute(c,"""
            INSERT INTO chat_channel_reads SELECT ch.id,?,COALESCE(MAX(m.id),0)
            FROM chat_channels ch LEFT JOIN staff_messages m ON m.channel_id=ch.id WHERE ch.kind='PUBLIC' GROUP BY ch.id
            """,employee);
        return employee;
    }

    static String required(String raw,int length,String field){
        String text=raw==null?"":raw.strip();
        if(text.isBlank()||text.length()>length||text.chars().anyMatch(Character::isISOControl))throw new CareException("Enter "+field+" up to "+length+" characters.");
        return text;
    }
}
