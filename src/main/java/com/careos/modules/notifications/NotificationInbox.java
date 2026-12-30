package com.careos.modules.notifications;

import com.careos.database.Database;
import com.careos.modules.chat.StaffChat;
import com.careos.security.*;
import java.sql.Connection;
import java.util.List;
import static com.careos.repository.Store.*;
import static com.careos.security.Permission.CHAT_USE;

public final class NotificationInbox implements com.careos.remote.Workspace.Notifications {
    public enum Kind { REGISTRATION, ACCOUNT, VISIT, LAB }
    public record Notice(long id,Kind kind,Long entity,String title,String detail,String time,boolean unread) {}
    public record Summary(long notices,long chat,long latestNotice,long latestChat){
        public long total(){return notices+chat;}
    }
    public record Inbox(Summary summary,List<Notice> notices) {}
    private final Database db;
    private final AuthenticationService auth;

    public NotificationInbox(Database db,AuthenticationService auth){this.db=db;this.auth=auth;}

    public Summary summary(Session session){
        boolean chat=auth.access(session).hospital(CHAT_USE);
        return db.read(c->summary(c,session.userId(),chat));
    }

    public Inbox open(Session session){
        boolean chat=auth.access(session).hospital(CHAT_USE);
        return db.read(c->new Inbox(summary(c,session.userId(),chat),rows(c,"""
            SELECT id,kind,entity_id,title,detail,created_at,read_at FROM inbox_notifications
            WHERE employee_id=? ORDER BY id DESC LIMIT 50
            """,session.userId()).stream().map(r->new Notice(Long.parseLong(r.get("id")),Kind.valueOf(r.get("kind")),
                r.get("entity_id")==null?null:Long.valueOf(r.get("entity_id")),r.get("title"),r.get("detail"),r.get("created_at"),r.get("read_at")==null)).toList()));
    }

    public void readNotice(Session session,long id){
        auth.require(session);
        db.transaction(c->{execute(c,"UPDATE inbox_notifications SET read_at=CURRENT_TIMESTAMP WHERE id=? AND employee_id=? AND read_at IS NULL",id,session.userId());return null;});
    }

    public void readAll(Session session){
        boolean chat=auth.access(session).hospital(CHAT_USE);
        db.transaction(c->{
            execute(c,"UPDATE inbox_notifications SET read_at=CURRENT_TIMESTAMP WHERE employee_id=? AND read_at IS NULL",session.userId());
            if(chat)execute(c,"""
                INSERT INTO chat_channel_reads
                SELECT ch.id,?,COALESCE(MAX(m.id),0) FROM chat_channels ch LEFT JOIN staff_messages m ON m.channel_id=ch.id
                WHERE ch.kind='PUBLIC' OR EXISTS(SELECT 1 FROM chat_members cm WHERE cm.channel_id=ch.id AND cm.employee_id=?)
                GROUP BY ch.id ON CONFLICT(channel_id,employee_id) DO UPDATE SET last_message=CASE WHEN chat_channel_reads.last_message>excluded.last_message THEN chat_channel_reads.last_message ELSE excluded.last_message END
                """,session.userId(),session.userId());
            return null;
        });
    }

    public void readChatThrough(Session session,long lastShown){readChatThrough(session,1,lastShown);}

    public void readChatThrough(Session session,long channel,long lastShown){
        auth.access(session).requireHospital(CHAT_USE);
        db.transaction(c->{
            StaffChat.requireMember(c,channel,session.userId());
            long visible=number(c,"SELECT COALESCE(MAX(id),0) FROM staff_messages WHERE channel_id=? AND id<=? AND hidden_at IS NULL",channel,lastShown);
            execute(c,"""
                INSERT INTO chat_channel_reads VALUES(?,?,?) ON CONFLICT(channel_id,employee_id)
                DO UPDATE SET last_message=CASE WHEN chat_channel_reads.last_message>excluded.last_message THEN chat_channel_reads.last_message ELSE excluded.last_message END
                """,channel,session.userId(),visible);
            return null;
        });
    }

    public static void add(Connection c,long recipient,Kind type,long entity,String title,String detail)throws Exception {
        execute(c,"""
            INSERT INTO inbox_notifications(employee_id,kind,entity_id,title,detail)
            SELECT e.id,?,?,?,? FROM employees e JOIN users u ON u.id=e.id WHERE e.id=? AND u.active=1
            """,type.name(),entity,title,detail,recipient);
    }

    private static Summary summary(Connection c,long employee,boolean chat)throws Exception {
        var notices=rows(c,"SELECT count(CASE WHEN read_at IS NULL THEN 1 END) AS unread,COALESCE(max(id),0) AS newest FROM inbox_notifications WHERE employee_id=?",employee).getFirst();
        var messages=chat?rows(c,"""
            SELECT count(CASE WHEN m.id>COALESCE(r.last_message,0) THEN 1 END) AS unread,
                COALESCE(max(m.id),0) AS newest FROM staff_messages m JOIN chat_channels ch ON ch.id=m.channel_id
            LEFT JOIN chat_channel_reads r ON r.channel_id=m.channel_id AND r.employee_id=?
            LEFT JOIN chat_channel_preferences prefs ON prefs.channel_id=m.channel_id AND prefs.employee_id=?
            WHERE m.author_id<>? AND m.hidden_at IS NULL
              AND COALESCE(prefs.muted,0)=0
              AND (ch.kind='PUBLIC' OR EXISTS(SELECT 1 FROM chat_members cm WHERE cm.channel_id=ch.id AND cm.employee_id=?))
            """,employee,employee,employee,employee).getFirst():java.util.Map.of("unread","0","newest","0");
        return new Summary(Long.parseLong(notices.get("unread")),Long.parseLong(messages.get("unread")),
            Long.parseLong(notices.get("newest")),Long.parseLong(messages.get("newest")));
    }
}
