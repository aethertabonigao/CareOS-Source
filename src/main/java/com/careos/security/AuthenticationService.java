package com.careos.security;

import com.careos.database.Database;
import com.careos.exception.CareException;
import com.careos.model.Role;
import static com.careos.repository.Store.*;
import java.time.*;
import java.util.*;

public final class AuthenticationService implements com.careos.remote.Workspace.Accounts {
    private final Database db;
    private final Clock clock;
    private final SupabaseAuth supabase;
    private final Set<Session> sessions=Collections.newSetFromMap(new IdentityHashMap<>());
    private final String dummyHash=Passwords.hash("not-an-account".toCharArray());
    public AuthenticationService(Database db){this(db,Clock.systemUTC());}
    public AuthenticationService(Database db,Clock clock){this.db=db;this.clock=clock;this.supabase=db.postgres()?new SupabaseAuth():null;}
    public synchronized Session login(String username,char[] password) {
        try {
            if(username==null||username.isBlank()||username.length()>254||password==null||password.length==0||password.length>1024)
                throw new CareException("Enter your CareOS username or email and password.");
            if(supabase!=null){
                var account=linkedAccount(username.strip());
                if(!account.isEmpty()){
                    var entry=account.getFirst();
                    if(!"1".equals(entry.get("active"))||!supabase.verify(entry.get("email"),password,UUID.fromString(entry.get("auth_user_id"))))
                        throw new CareException("Sign-in failed. Check your details and whether the account is active.");
                    long id=Long.parseLong(entry.get("id"));
                    Session session=new Session(id,null,entry.get("username"),Role.valueOf(entry.get("role")),clock.instant());
                    db.transaction(c->{audit(c,id,"LOGIN",id);return null;});
                    sessions.add(session);
                    return session;
                }
            }
            Session session=db.transaction(c -> {
                var rows=rows(c,"SELECT u.* FROM users u JOIN employees e ON e.id=u.id WHERE u.role<>'PATIENT' AND (lower(u.username)=lower(?) OR lower(u.email)=lower(?))"+(supabase==null?"":" AND u.auth_user_id IS NULL"),username.strip(),username.strip());
                if(rows.isEmpty()){
                    var request=rows(c,"SELECT password_hash FROM account_requests WHERE status='PENDING' AND (username=? OR email=?)",username.strip(),username.strip());
                    String hash=request.isEmpty()?dummyHash:request.getFirst().get("password_hash");
                    if(Passwords.verify(password,hash)&&!request.isEmpty())throw new CareException("Your registration is waiting for administrator approval.");
                    return null;
                }
                var u=rows.getFirst();
                long id=Long.parseLong(u.get("id"));
                boolean correct=Passwords.verify(password,u.get("password_hash"));
                if(!u.get("active").equals("1") || (u.get("locked_until")!=null && Instant.parse(u.get("locked_until")).isAfter(clock.instant()))) return null;
                if(!correct){
                    int failures=Integer.parseInt(u.get("failed_attempts"))+1;
                    execute(c,"UPDATE users SET failed_attempts=?,locked_until=? WHERE id=?",failures,failures>=5?clock.instant().plusSeconds(300).toString():null,id);
                    audit(c,id,"LOGIN_FAILED",id);return null;
                }
                execute(c,"UPDATE users SET failed_attempts=0,locked_until=NULL WHERE id=?",id);
                audit(c,id,"LOGIN",id);
                return new Session(id,u.get("patient_id")==null?null:Long.valueOf(u.get("patient_id")),u.get("username"),Role.valueOf(u.get("role")),clock.instant());
            });
            if(session==null) throw new CareException("Sign-in failed. Check your details, or wait five minutes after repeated attempts.");
            sessions.add(session);return session;
        } finally {if(password!=null)Arrays.fill(password,'\0');}
    }

    private List<Map<String,String>> linkedAccount(String identifier){
        return db.read(c->rows(c,"""
            SELECT u.id,u.username,u.email,u.role,u.auth_user_id,
                CASE WHEN s.is_active THEN u.active ELSE 0 END AS active
            FROM users u LEFT JOIN public.careos_cloud_staff s ON s.user_id=u.auth_user_id
            WHERE u.auth_user_id IS NOT NULL AND (lower(u.username)=lower(?) OR lower(u.email)=lower(?))
            """,identifier,identifier));
    }
    public synchronized void requireSession(Session s) {
        if(s==null || !sessions.contains(s) || s.lastUsed().plusSeconds(900).isBefore(clock.instant())){
            sessions.remove(s);throw new CareException("Your session has ended. Please sign in again.");
        }
    }
    public synchronized void require(Session s) {
        requireSession(s);
        boolean active=db.read(c->number(c,"SELECT count(*) FROM users u JOIN employees e ON e.id=u.id WHERE u.id=? AND u.active=1 AND u.role<>'PATIENT'"+(supabase==null?"":"""
             AND (u.auth_user_id IS NULL OR EXISTS(SELECT 1 FROM public.careos_cloud_staff a WHERE a.user_id=u.auth_user_id AND a.is_active))
            """),s.userId())==1);
        if(!active){sessions.remove(s);throw new CareException("This account is no longer active.");}
        s.touch(clock.instant());
    }
    public synchronized Access access(Session session) {
        require(session);
        return db.read(c->Access.load(c,session.userId()));
    }
    @Override public Set<Permission> permissions(Session session){return access(session).permissions();}

    public synchronized void forget(Session session){sessions.remove(session);}
    public synchronized void logout(Session s){
        if(sessions.remove(s)) db.transaction(c->{audit(c,s.userId(),"LOGOUT",s.userId());return null;});
    }

    public synchronized void changePassword(Session session,char[] current,char[] replacement){
        try{
            require(session);
            Passwords.validateNew(replacement);
            if(Arrays.equals(current,replacement))throw new CareException("Choose a password different from your current password.");
            if(supabase!=null){
                var linked=linkedAccount(session.username());
                if(!linked.isEmpty()){
                    var account=linked.getFirst();
                    supabase.changePassword(account.get("email"),current,replacement,UUID.fromString(account.get("auth_user_id")));
                    db.transaction(c->{audit(c,session.userId(),"CHANGE_PASSWORD",session.userId());return null;});
                    sessions.removeIf(other->other!=session&&other.userId()==session.userId());
                    return;
                }
            }
            db.transaction(c->{
                var row=rows(c,"SELECT password_hash FROM users WHERE id=? AND active=1",session.userId());
                if(row.isEmpty()||!Passwords.verify(current,row.getFirst().get("password_hash")))throw new CareException("The current password is incorrect.");
                execute(c,"UPDATE users SET password_hash=?,failed_attempts=0,locked_until=NULL WHERE id=?",Passwords.hash(replacement),session.userId());
                audit(c,session.userId(),"CHANGE_PASSWORD",session.userId());
                return null;
            });
            sessions.removeIf(other->other!=session&&other.userId()==session.userId());
        }finally{
            if(current!=null)Arrays.fill(current,'\0');
            if(replacement!=null)Arrays.fill(replacement,'\0');
        }
    }
}
