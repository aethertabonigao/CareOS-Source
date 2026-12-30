package com.careos.security;
import com.careos.model.Role;
import java.time.Instant;

/** Only AuthenticationService can issue a session; identity is immutable. */
public final class Session {
    private final long userId;
    private final Long patientId;
    private final String username;
    private final Role role;
    private Instant lastUsed;
    Session(long userId,Long patientId,String username,Role role,Instant now) {
        this.userId=userId;this.patientId=patientId;this.username=username;this.role=role;lastUsed=now;
    }
    public long userId(){return userId;}
    public Long patientId(){return patientId;}
    public String username(){return username;}
    public Role role(){return role;}
    public static Session displayIdentity(long userId,String username,Role role){
        return new Session(userId,null,username,role,Instant.EPOCH);
    }
    Instant lastUsed(){return lastUsed;}
    void touch(Instant now){lastUsed=now;}
}
