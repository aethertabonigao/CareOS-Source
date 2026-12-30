package com.careos.modules.dashboard;

import com.careos.database.Database;
import com.careos.security.AuthenticationService;
import com.careos.security.Session;
import java.util.*;
import static com.careos.repository.Store.*;

public final class WorkspacePreferences implements com.careos.remote.Workspace.Preferences {
    public record Settings(boolean dark,boolean reducedMotion,Set<String> pinned,List<String> recent,boolean compactNav,boolean notificationSound) {
        public Settings(boolean dark,boolean reducedMotion,Set<String> pinned,List<String> recent){this(dark,reducedMotion,pinned,recent,false);}
        public Settings(boolean dark,boolean reducedMotion,Set<String> pinned,List<String> recent,boolean compactNav){this(dark,reducedMotion,pinned,recent,compactNav,true);}
    }
    private final Database database;
    private final AuthenticationService auth;
    public WorkspacePreferences(Database database,AuthenticationService auth){this.database=database;this.auth=auth;}

    public Settings load(Session session){
        auth.require(session);
        return database.read(c->{
            var values=rows(c,"SELECT dark,reduced_motion,pinned,recent,compact_nav,notification_sound FROM workspace_preferences WHERE user_id=?",session.userId());
            if(values.isEmpty())return new Settings(true,false,Set.of(),List.of());
            var row=values.getFirst();
            return new Settings("1".equals(row.get("dark")),"1".equals(row.get("reduced_motion")),new LinkedHashSet<>(decode(row.get("pinned"))),decode(row.get("recent")),"1".equals(row.get("compact_nav")),"1".equals(row.get("notification_sound")));
        });
    }

    public void save(Session session,Settings settings){
        auth.require(session);
        database.transaction(c->{
            execute(c,"""
                    INSERT INTO workspace_preferences(user_id,dark,reduced_motion,pinned,recent,compact_nav,notification_sound) VALUES(?,?,?,?,?,?,?)
                    ON CONFLICT(user_id) DO UPDATE SET dark=excluded.dark,reduced_motion=excluded.reduced_motion,pinned=excluded.pinned,recent=excluded.recent,compact_nav=excluded.compact_nav,notification_sound=excluded.notification_sound
                    """,session.userId(),settings.dark()?1:0,settings.reducedMotion()?1:0,String.join("\n",settings.pinned()),String.join("\n",settings.recent()),settings.compactNav()?1:0,settings.notificationSound()?1:0);return null;
        });
    }
    private static List<String> decode(String value){return value.isBlank()?List.of():value.lines().toList();}
}
