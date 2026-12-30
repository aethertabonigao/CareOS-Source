package com.careos.modules.chat;

import com.careos.database.Database;
import com.careos.exception.CareException;
import com.careos.modules.files.LocalFiles;
import com.careos.security.*;
import java.sql.Connection;
import java.util.*;
import static com.careos.repository.Store.*;
import static com.careos.security.Permission.*;

public final class StaffChat implements com.careos.remote.Workspace.Chat {
    private static final Set<String> REACTIONS=Set.of("Like","Thanks","Seen");
    public record Message(String id,String author,String body,String time,boolean hidden,boolean mine,
                          boolean edited,String replyAuthor,String replyBody,String attachment,
                          Map<String,Long> reactions,Set<String> myReactions,long authorId,String avatarRevision) {}
    public record Avatar(long employee,String revision,byte[] image) {}
    public record Conversation(long id,String title,String kind,long unread,boolean pinned,boolean muted) {
        @Override public String toString(){return title+(unread==0?"":" · "+unread+" unread");}
    }
    public record Contact(long id,String name,String username) {
        @Override public String toString(){return name+" · @"+username;}
    }
    public record Feed(List<Conversation> conversations,long channel,List<Message> messages) {}
    private final Database db;
    private final AuthenticationService auth;
    public StaffChat(Database db,AuthenticationService auth){this.db=db;this.auth=auth;}

    public List<Message> history(Session session,boolean monitor){return feed(session,1,monitor).messages();}

    public Feed feed(Session session,long channel,boolean monitor){
        Access access=auth.access(session).requireHospital(CHAT_USE);
        if(monitor)access.requireHospital(CHAT_MONITOR);
        return db.transaction(c->{
            List<Conversation> conversations=rows(c,"""
                SELECT ch.id,ch.kind,
                    CASE WHEN ch.kind='DIRECT' AND ?=0 THEN COALESCE((
                        SELECT e.name FROM chat_members cm JOIN employees e ON e.id=cm.employee_id
                        WHERE cm.channel_id=ch.id AND cm.employee_id<>? LIMIT 1),ch.title)
                    ELSE ch.title END AS title,
                    (SELECT count(*) FROM staff_messages m LEFT JOIN chat_channel_reads r ON r.channel_id=ch.id AND r.employee_id=?
                     WHERE m.channel_id=ch.id AND m.id>COALESCE(r.last_message,0) AND m.author_id<>? AND m.hidden_at IS NULL) AS unread
                ,COALESCE(prefs.pinned,0) AS pinned,COALESCE(prefs.muted,0) AS muted
                FROM chat_channels ch LEFT JOIN chat_channel_preferences prefs ON prefs.channel_id=ch.id AND prefs.employee_id=?
                WHERE (?=1 OR ch.kind='PUBLIC' OR EXISTS(
                    SELECT 1 FROM chat_members cm WHERE cm.channel_id=ch.id AND cm.employee_id=?))
                ORDER BY COALESCE(prefs.pinned,0) DESC,CASE ch.kind WHEN 'PUBLIC' THEN 0 ELSE 1 END,ch.id DESC
                """,monitor?1:0,session.userId(),session.userId(),session.userId(),session.userId(),monitor?1:0,session.userId())
                .stream().map(r->new Conversation(Long.parseLong(r.get("id")),r.get("title"),r.get("kind"),
                    monitor?0:Long.parseLong(r.get("unread")),"1".equals(r.get("pinned")),"1".equals(r.get("muted")))).toList();
            if(conversations.stream().noneMatch(ch->ch.id()==channel))throw new CareException("This conversation is unavailable.");
            return new Feed(conversations,channel,transcript(c,channel,session.userId(),monitor,"",0));
        });
    }

    private static List<Message> transcript(Connection c,long channel,long viewer,boolean monitor,String query,long before)throws Exception{
        String visibility=monitor?"":" AND m.hidden_at IS NULL";
        List<Object> parameters=new ArrayList<>();
        parameters.add(channel);
        String filter="";
        if(!query.isBlank()){
            filter=" AND (lower(m.body) LIKE ? ESCAPE '!' OR lower(a.name) LIKE ? ESCAPE '!')";
            String term="%"+query.toLowerCase(Locale.ROOT).replace("!","!!").replace("%","!%").replace("_","!_")+"%";
            parameters.add(term);parameters.add(term);
        }
        if(before>0){filter+=" AND m.id<?";parameters.add(before);}
        var records=rows(c,"""
            SELECT m.id,m.author_id,COALESCE(p.display_name,e.name) AS author,m.body,m.sent_at,m.hidden_at,m.edited_at,avatar.revision,
                COALESCE(rp.display_name,re.name) AS reply_author,r.body AS reply_body,a.name AS attachment
            FROM staff_messages m JOIN employees e ON e.id=m.author_id LEFT JOIN employee_profiles p ON p.user_id=e.id
            LEFT JOIN employee_avatars avatar ON avatar.user_id=e.id
            LEFT JOIN staff_messages r ON r.id=m.reply_to AND r.channel_id=m.channel_id AND r.hidden_at IS NULL
            LEFT JOIN employees re ON re.id=r.author_id LEFT JOIN employee_profiles rp ON rp.user_id=re.id
            LEFT JOIN chat_attachments a ON a.message_id=m.id
            WHERE m.channel_id=?
            """+visibility+filter+" ORDER BY m.id DESC LIMIT 100",parameters.toArray());
        if(records.isEmpty())return List.of();
        List<Object> reactionParameters=new ArrayList<>();reactionParameters.add(viewer);
        records.forEach(r->reactionParameters.add(Long.parseLong(r.get("id"))));
        var reactionRows=rows(c,"""
            SELECT message_id,reaction,count(*) AS total,max(CASE WHEN employee_id=? THEN 1 ELSE 0 END) AS mine
            FROM chat_message_reactions WHERE message_id IN (%s) GROUP BY message_id,reaction
            """.formatted(String.join(",",Collections.nCopies(records.size(),"?"))),reactionParameters.toArray());
        Map<String,Map<String,Long>> counts=new HashMap<>();
        Map<String,Set<String>> mine=new HashMap<>();
        for(var row:reactionRows){
            String id=row.get("message_id"),reaction=row.get("reaction");
            counts.computeIfAbsent(id,key->new HashMap<>()).put(reaction,Long.parseLong(row.get("total")));
            if("1".equals(row.get("mine")))mine.computeIfAbsent(id,key->new HashSet<>()).add(reaction);
        }
        return records.reversed().stream().map(r->new Message(r.get("id"),r.get("author"),r.get("body"),r.get("sent_at"),
            r.get("hidden_at")!=null,Long.parseLong(r.get("author_id"))==viewer,r.get("edited_at")!=null,
            r.get("reply_author"),r.get("reply_body"),r.get("attachment"),Map.copyOf(counts.getOrDefault(r.get("id"),Map.of())),
            Set.copyOf(mine.getOrDefault(r.get("id"),Set.of())),Long.parseLong(r.get("author_id")),r.get("revision"))).toList();
    }

    public void send(Session session,String body){send(session,1,body);}

    public void send(Session session,long channel,String body){
        post(session,channel,body,null,null);
    }

    public void post(Session session,long channel,String body,Long replyTo,LocalFiles.Payload attachment){
        auth.access(session).requireHospital(CHAT_USE);
        LocalFiles.Payload file=attachment==null?null:LocalFiles.validate(attachment,false);
        String message=file!=null&&(body==null||body.isBlank())?"Shared a file":validate(body);
        db.transaction(c->{
            requireMember(c,channel,session.userId());
            if(replyTo!=null)requireVisibleMessage(c,channel,replyTo);
            long id=insert(c,"INSERT INTO staff_messages(channel_id,author_id,body,reply_to) VALUES(?,?,?,?)",channel,session.userId(),message,replyTo);
            if(file!=null)execute(c,"INSERT INTO chat_attachments(message_id,name,content) VALUES(?,?,?)",id,file.name(),file.bytes());
            return null;
        });
    }

    public List<Message> findMessages(Session session,long channel,String query,long before,boolean monitor){
        Access access=auth.access(session).requireHospital(CHAT_USE);
        if(monitor)access.requireHospital(CHAT_MONITOR);
        String term=query==null?"":query.strip();
        if(term.length()>120)throw new CareException("Use up to 120 characters to search messages.");
        return db.read(c->{
            if(!monitor)requireMember(c,channel,session.userId());
            return transcript(c,channel,session.userId(),monitor,term,before);
        });
    }

    public List<Avatar> avatars(Session session,long channel,boolean monitor,Set<Long> authors){
        Access access=auth.access(session).requireHospital(CHAT_USE);
        if(monitor)access.requireHospital(CHAT_MONITOR);
        if(authors==null||authors.size()>100)throw new CareException("Choose up to 100 authors from this conversation.");
        if(authors.isEmpty())return List.of();
        return db.read(c->{
            if(!monitor)requireMember(c,channel,session.userId());
            var parameters=new ArrayList<Object>();parameters.add(channel);parameters.addAll(authors);
            String ids=String.join(",",Collections.nCopies(authors.size(),"?"));
            try(var query=statement(c,"""
                SELECT a.user_id,a.revision,a.content FROM employee_avatars a WHERE EXISTS(
                    SELECT 1 FROM staff_messages m
                    WHERE m.channel_id=? AND m.author_id=a.user_id AND %s
                ) AND a.user_id IN (%s)
                """.formatted(monitor?"1=1":"m.hidden_at IS NULL",ids),parameters.toArray());
                var result=query.executeQuery()){
                var photos=new ArrayList<Avatar>();
                while(result.next())photos.add(new Avatar(result.getLong(1),result.getString(2),result.getBytes(3)));
                return photos;
            }
        });
    }

    public void edit(Session session,long channel,long id,String body){
        auth.access(session).requireHospital(CHAT_USE);
        String message=validate(body);
        db.transaction(c->{
            requireMember(c,channel,session.userId());
            if(execute(c,"UPDATE staff_messages SET body=?,edited_at=? WHERE channel_id=? AND id=? AND author_id=? AND hidden_at IS NULL",
                message,java.time.Instant.now().toString(),channel,id,session.userId())!=1)
                throw new CareException("Only the author can edit this message.");
            return null;
        });
    }

    public void react(Session session,long channel,long id,String reaction,boolean enabled){
        auth.access(session).requireHospital(CHAT_USE);
        if(reaction==null||!REACTIONS.contains(reaction))throw new CareException("Choose a supported reaction.");
        db.transaction(c->{
            requireMember(c,channel,session.userId());
            requireVisibleMessage(c,channel,id);
            if(enabled)execute(c,"INSERT INTO chat_message_reactions VALUES(?,?,?) ON CONFLICT DO NOTHING",id,session.userId(),reaction);
            else execute(c,"DELETE FROM chat_message_reactions WHERE message_id=? AND employee_id=? AND reaction=?",id,session.userId(),reaction);
            return null;
        });
    }

    public void setConversationFlag(Session session,long channel,boolean pin,boolean enabled){
        auth.access(session).requireHospital(CHAT_USE);
        String column=pin?"pinned":"muted";
        db.transaction(c->{
            requireMember(c,channel,session.userId());
            execute(c,"INSERT INTO chat_channel_preferences(channel_id,employee_id,%1$s) VALUES(?,?,?) ON CONFLICT(channel_id,employee_id) DO UPDATE SET %1$s=excluded.%1$s"
                .formatted(column),channel,session.userId(),enabled?1:0);
            return null;
        });
    }

    public List<String> members(Session session,long channel){
        auth.access(session).requireHospital(CHAT_USE);
        return db.read(c->{
            requireMember(c,channel,session.userId());
            if(number(c,"SELECT count(*) FROM chat_channels WHERE id=? AND kind='PUBLIC'",channel)>0)
                return List.of("All employees with access to staff chat");
            return rows(c,"""
                SELECT COALESCE(p.display_name,e.name) AS name FROM chat_members m JOIN employees e ON e.id=m.employee_id
                LEFT JOIN employee_profiles p ON p.user_id=e.id WHERE m.channel_id=? ORDER BY name
                """,channel).stream().map(row->row.get("name")).toList();
        });
    }

    public LocalFiles.Payload attachment(Session session,long channel,long message){
        auth.access(session).requireHospital(CHAT_USE);
        return db.read(c->{
            requireMember(c,channel,session.userId());
            try(var p=statement(c,"""
                SELECT a.name,a.content FROM chat_attachments a JOIN staff_messages m ON m.id=a.message_id
                WHERE m.channel_id=? AND m.id=? AND m.hidden_at IS NULL
                """,channel,message);var result=p.executeQuery()){
                if(result.next())return new LocalFiles.Payload(result.getString(1),result.getBytes(2));
                throw new CareException("This attachment is unavailable.");
            }
        });
    }

    private static void requireVisibleMessage(Connection c,long channel,long message)throws Exception{
        if(number(c,"SELECT count(*) FROM staff_messages WHERE channel_id=? AND id=? AND hidden_at IS NULL",channel,message)==0)
            throw new CareException("This message is no longer available in the conversation.");
    }

    public List<Contact> contacts(Session session){
        auth.access(session).requireHospital(CHAT_USE);
        return db.read(c->rows(c,"""
             SELECT e.id,e.name,u.username FROM employees e JOIN users u ON u.id=e.id
             WHERE e.id<>? AND u.active=1 ORDER BY e.name
             """,session.userId()).stream().filter(r->canChat(c,Long.parseLong(r.get("id"))))
            .map(r->new Contact(Long.parseLong(r.get("id")),r.get("name"),r.get("username"))).toList());
    }

    private static boolean canChat(Connection c,long id){
        try{return Access.load(c,id).hospital(CHAT_USE);}
        catch(Exception e){throw new CareException("Could not check the employee's chat access.",e);}
    }

    public long create(Session session,String title,Set<Long> others,boolean direct){
        auth.access(session).requireHospital(CHAT_USE);
        String name=title==null?"":title.strip();
        if(others==null)throw new CareException("Choose employees for this conversation.");
        var members=new TreeSet<>(others);
        members.remove(session.userId());
        if(members.isEmpty()||members.size()>30||direct&&members.size()!=1)
            throw new CareException(direct?"Choose one employee.":"Choose between 1 and 30 employees.");
        if(!direct&&(name.isBlank()||name.length()>60||name.chars().anyMatch(Character::isISOControl)))
            throw new CareException("Enter a group name between 1 and 60 characters.");
        return db.transaction(c->{
            for(long member:members)if(!canChat(c,member))throw new CareException("Every participant must have an active staff chat account.");
            members.add(session.userId());
            String key=direct?members.first()+":"+members.last():null;
            if(direct){
                long existing=number(c,"SELECT id FROM chat_channels WHERE direct_key=?",key);
                if(existing!=0)return existing;
            }
            long channel=insert(c,"INSERT INTO chat_channels(title,kind,creator_id,direct_key) VALUES(?,?,?,?)",
                direct?String.join(" / ",rows(c,"SELECT name FROM employees WHERE id IN (?,?) ORDER BY name",members.first(),members.last()).stream().map(r->r.get("name")).toList()):name,
                direct?"DIRECT":"GROUP",session.userId(),key);
            for(long member:members)execute(c,"INSERT INTO chat_members VALUES(?,?)",channel,member);
            audit(c,session.userId(),direct?"START_DIRECT_CHAT":"CREATE_GROUP_CHAT",channel);
            return channel;
        });
    }

    public static void requireMember(Connection c,long channel,long employee)throws Exception{
        if(number(c,"""
            SELECT count(*) FROM chat_channels ch WHERE ch.id=? AND (ch.kind='PUBLIC' OR EXISTS(
                SELECT 1 FROM chat_members m WHERE m.channel_id=ch.id AND m.employee_id=?))
            """,channel,employee)==0)throw new CareException("This conversation is unavailable.");
    }

    public void hide(Session session,String id){
        auth.access(session).requireHospital(CHAT_MONITOR);
        final long message;
        try{message=Long.parseLong(id);}catch(NumberFormatException error){throw new CareException("Select a valid message.");}
        db.transaction(c->{
            if(execute(c,"UPDATE staff_messages SET hidden_at=CURRENT_TIMESTAMP,hidden_by=? WHERE id=? AND hidden_at IS NULL",session.userId(),message)!=1)
                throw new CareException("This message has already been hidden or is unavailable.");
            audit(c,session.userId(),"HIDE_STAFF_MESSAGE",message);return null;
        });
    }

    public static String validate(String body){
        String message=body==null?"":body.strip();
        if(message.isBlank()||message.length()>1000)throw new CareException("Enter a message between 1 and 1,000 characters.");
        return message;
    }
}
