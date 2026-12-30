package com.careos.modules.dashboard;

import com.careos.database.Database;
import com.careos.security.*;
import java.time.LocalDate;
import java.util.*;
import static com.careos.repository.Store.*;
import static com.careos.security.Permission.*;

public final class DashboardService implements com.careos.remote.Workspace.Dashboard {
    public record Day(LocalDate date,long scheduled,long completed,long queued) {}
    public record Snapshot(long activePatients,long waiting,long today,long completed,
                           List<Day> days,Map<String,Long> departments,List<Map<String,String>> queue) {}
    private final Database database;
    private final AuthenticationService auth;

    public DashboardService(Database database,AuthenticationService auth) {
        this.database=database;
        this.auth=auth;
    }

    public Snapshot load(Session session,int window) {
        Access access=auth.access(session).requireHospital(DASHBOARD_VIEW);
        String scope=access.visits(VISIT_VIEW);
        int days=Math.clamp(window,7,30);
        LocalDate today=LocalDate.now();
        LocalDate from=today.minusDays(days-1L);
        return database.read(c->{
            String range=" WHERE a.starts_at>=? AND a.starts_at<? AND "+scope;
            var totals=rows(c,"""
                SELECT count(DISTINCT CASE WHEN status IN ('WAITING','IN_CONSULTATION','CONSULTED') THEN patient_id END) AS active,
                       count(CASE WHEN status='WAITING' THEN 1 END) AS waiting,
                       count(CASE WHEN starts_at>=? AND starts_at<? AND status<>'CANCELLED' THEN 1 END) AS booked
                FROM appointments a WHERE
                """+scope,today.toString(),today.plusDays(1).toString()).getFirst();
            Map<String,Map<String,String>> counts=new HashMap<>();
            for(var row:rows(c,"""
                    SELECT substr(a.starts_at,1,10) AS day,count(*) AS total,
                    count(CASE WHEN a.status='COMPLETED' THEN 1 END) AS completed,count(q.id) AS queued
                    FROM appointments a LEFT JOIN queues q ON q.appointment_id=a.id
                    """+range+" AND a.status<>'CANCELLED' GROUP BY day",from.toString(),today.plusDays(1).toString())) counts.put(row.get("day"),row);
            List<Day> series=new ArrayList<>();
            for(LocalDate day=from;!day.isAfter(today);day=day.plusDays(1)) {
                var row=counts.get(day.toString());
                series.add(row==null?new Day(day,0,0,0):new Day(day,Long.parseLong(row.get("total")),Long.parseLong(row.get("completed")),Long.parseLong(row.get("queued"))));
            }
            Map<String,Long> departments=new LinkedHashMap<>();
            for(var row:rows(c,"SELECT d.name,count(*) AS total FROM appointments a JOIN departments d ON d.id=a.department_id"+range+" AND a.status<>'CANCELLED' GROUP BY d.id ORDER BY total DESC,d.name",from.toString(),today.plusDays(1).toString())) departments.put(row.get("name"),Long.parseLong(row.get("total")));
            var queue=rows(c,"""
                    SELECT a.id AS "Visit",'Q-'||q.id AS "Queue",p.name AS "Patient",d.name AS "Department",
                    CASE q.priority WHEN 3 THEN 'Urgent' WHEN 2 THEN 'High' WHEN 1 THEN 'Elevated' ELSE 'Routine' END AS "Priority",
                    CASE q.status WHEN 'SERVING' THEN 'Serving' ELSE 'Waiting' END AS "Status"
                    FROM queues q JOIN appointments a ON a.id=q.appointment_id JOIN patients p ON p.id=a.patient_id
                    JOIN departments d ON d.id=a.department_id WHERE q.status IN ('WAITING','SERVING') AND
                    """+scope+" ORDER BY (q.status='SERVING') DESC,q.priority DESC,q.id LIMIT 8");
            return new Snapshot(Long.parseLong(totals.get("active")),Long.parseLong(totals.get("waiting")),
                Long.parseLong(totals.get("booked")),series.stream().mapToLong(Day::completed).sum(),
                List.copyOf(series),Collections.unmodifiableMap(departments),queue);
        });
    }
}
