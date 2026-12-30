package com.careos.modules.inpatient;

import com.careos.database.Database;
import com.careos.exception.CareException;
import com.careos.security.AuthenticationService;
import com.careos.security.Session;

import java.sql.Connection;
import java.util.List;
import java.util.Map;

import static com.careos.repository.Store.*;
import static com.careos.security.Permission.*;

public final class HospitalLayout implements com.careos.remote.Workspace.Layout {
    public static final String DEFAULT_NAME = "STI Global Hospital";
    public static final int COLUMNS = 12, ROWS = 3;
    public enum Status { OPEN, RESTRICTED, MAINTENANCE, CLOSED }
    public enum BedStatus { AVAILABLE, RESERVED, MAINTENANCE, ISOLATION, OUT_OF_SERVICE }
    public record Branch(long id,String name) { public String toString(){return name;} }
    public record Floor(long id,String building,String name,int level) { public String toString(){return name;} }
    public record Department(long id,String name) { public String toString(){return name;} }
    public record Draft(long floor,long department,String name,String kind,int x,int y,int width,int height,Status status) {}
    public record Room(long id,Draft draft,List<InpatientService.Bed> beds) {
        public long count(String state){return beds.stream().filter(bed->bed.status().equals(state)).count();}
        public String status(){
            if(draft.status()!=Status.OPEN)return draft.status().name();
            if(count("OCCUPIED")>0)return "OCCUPIED";
            if(count("CLEANING")>0)return "CLEANING";
            if(beds.isEmpty())return "OPEN";
            if(count("AVAILABLE")>0)return "AVAILABLE";
            return beds.stream().map(InpatientService.Bed::status).distinct().count()==1?beds.getFirst().status():"UNAVAILABLE";
        }
    }
    public record Plan(List<Floor> floors,List<Department> departments,List<Room> rooms) {}

    private final Database db;
    private final AuthenticationService auth;

    public HospitalLayout(Database db,AuthenticationService auth){
        this.db=db;
        this.auth=auth;
    }

    public List<Branch> branches(Session session){
        auth.require(session);
        return db.read(c->rows(c,"SELECT id,name FROM hospital_branches ORDER BY id")
            .stream().map(row->new Branch(id(row,"id"),row.get("name"))).toList());
    }

    public Plan load(Session session,long branch){
        auth.access(session).requireHospital(BED_VIEW);
        return db.transaction(c->{
            var floors=rows(c,"""
                SELECT f.id,b.name AS building,f.name,f.level FROM floors f JOIN buildings b ON b.id=f.building_id
                WHERE b.branch_id=? ORDER BY b.id,f.level DESC
                """,branch).stream().map(r->new Floor(id(r,"id"),r.get("building"),r.get("name"),integer(r,"level"))).toList();
            var departments=rows(c,"SELECT id,name FROM departments ORDER BY name")
                .stream().map(r->new Department(id(r,"id"),r.get("name"))).toList();
            var beds=InpatientService.readBeds(c,branch);
            var rooms=rows(c,"""
                SELECT r.* FROM rooms r JOIN floors f ON f.id=r.floor_id JOIN buildings b ON b.id=f.building_id
                WHERE b.branch_id=? ORDER BY f.level DESC,r.y,r.x
                """,branch).stream().map(r->{
                long room=id(r,"id");
                var draft=new Draft(id(r,"floor_id"),id(r,"department_id"),r.get("name"),r.get("kind"),
                    integer(r,"x"),integer(r,"y"),integer(r,"width"),integer(r,"height"),Status.valueOf(r.get("operational_status")));
                return new Room(room,draft,beds.getOrDefault(room,List.of()));
            }).toList();
            return new Plan(floors,departments,rooms);
        });
    }

    public long save(Session session,long branch,long room,Draft draft){
        authorizeEdit(session);
        String name=required(draft.name(),55,"room name"),kind=required(draft.kind(),40,"room type");
        if(draft.x()<0||draft.y()<0||draft.width()<1||draft.height()<1||draft.width()>COLUMNS||
            draft.height()>ROWS||draft.x()>COLUMNS-draft.width()||draft.y()>ROWS-draft.height()||draft.status()==null)
            throw new CareException("Fit the entire room inside the floor grid.");
        return db.transaction(c->{
            if(room!=0)requireRoom(c,branch,room);
            if(number(c,"SELECT count(*) FROM floors f JOIN buildings b ON b.id=f.building_id WHERE f.id=? AND b.branch_id=?",draft.floor(),branch)==0
                ||number(c,"SELECT count(*) FROM departments WHERE id=?",draft.department())==0)
                throw new CareException("Choose a floor and department.");
            if(number(c,"SELECT count(*) FROM rooms WHERE lower(name)=lower(?) AND id<>?",name,room)>0)
                throw new CareException("This room name is already used.");
            if(number(c,"""
                SELECT count(*) FROM rooms WHERE floor_id=? AND id<>? AND x<? AND x+width>? AND y<? AND y+height>?
                """,draft.floor(),room,draft.x()+draft.width(),draft.x(),draft.y()+draft.height(),draft.y())>0)
                throw new CareException("Those blocks are already occupied by another room.");
            if(room!=0&&number(c,"""
                SELECT count(*) FROM room_stays s JOIN beds b ON b.id=s.bed_id JOIN rooms r ON r.id=b.room_id
                WHERE r.id=? AND s.end_at IS NULL AND (r.floor_id<>? OR ?<>'OPEN')
                """,room,draft.floor(),draft.status().name())>0)
                throw new CareException("Transfer the active patients before changing this room's floor or closing access.");
            long saved=room;
            if(room==0)saved=insert(c,"""
                INSERT INTO rooms(floor_id,department_id,name,kind,x,y,width,height,operational_status) VALUES(?,?,?,?,?,?,?,?,?)
                """,draft.floor(),draft.department(),name,kind,draft.x(),draft.y(),draft.width(),draft.height(),draft.status().name());
            else execute(c,"""
                UPDATE rooms SET floor_id=?,department_id=?,name=?,kind=?,x=?,y=?,width=?,height=?,operational_status=? WHERE id=?
                """,draft.floor(),draft.department(),name,kind,draft.x(),draft.y(),draft.width(),draft.height(),draft.status().name(),room);
            audit(c,session.userId(),room==0?"ADD_ROOM":"EDIT_ROOM",saved);
            return saved;
        });
    }

    public void remove(Session session,long branch,long room){
        authorizeEdit(session);
        db.transaction(c->{
            requireRoom(c,branch,room);
            if(number(c,"SELECT count(*) FROM beds WHERE room_id=?",room)>0)
                throw new CareException("Remove unused beds first. Rooms with bed history can be marked closed.");
            execute(c,"DELETE FROM rooms WHERE id=?",room);
            audit(c,session.userId(),"REMOVE_ROOM",room);
            return null;
        });
    }

    public void saveBed(Session session,long branch,long room,long bed,String value,long cents,BedStatus status){
        authorizeEdit(session);
        String label=required(value,18,"bed label");
        if(cents<0||cents>100_000_000||status==null)throw new CareException("Enter a room rate from PHP 0 to 1,000,000 and choose a status.");
        db.transaction(c->{
            requireRoom(c,branch,room);
            if(number(c,"SELECT count(*) FROM beds WHERE room_id=? AND id<>? AND lower(label)=lower(?)",room,bed,label)>0)
                throw new CareException("That bed label is already used in this room.");
            long saved=bed;
            if(bed==0)saved=insert(c,"INSERT INTO beds(room_id,label,rate_cents,availability) VALUES(?,?,?,?)",room,label,cents,status.name());
            else if(execute(c,"""
                UPDATE beds SET label=?,rate_cents=?,availability=? WHERE id=? AND room_id=? AND availability<>'CLEANING'
                  AND NOT EXISTS(SELECT 1 FROM room_stays WHERE bed_id=beds.id AND end_at IS NULL)
                """,label,cents,status.name(),bed,room)!=1)throw new CareException("Occupied beds and beds awaiting cleaning can only be updated through the care workflow.");
            audit(c,session.userId(),bed==0?"ADD_BED":"EDIT_BED",saved);
            return null;
        });
    }

    public void removeBed(Session session,long branch,long room,long bed){
        authorizeEdit(session);
        db.transaction(c->{
            requireRoom(c,branch,room);
            if(execute(c,"DELETE FROM beds WHERE id=? AND room_id=? AND NOT EXISTS(SELECT 1 FROM room_stays WHERE bed_id=beds.id)",bed,room)!=1)
                throw new CareException("Only unused beds can be removed. Mark other beds out of service after discharge and cleaning.");
            audit(c,session.userId(),"REMOVE_UNUSED_BED",bed);
            return null;
        });
    }

    private void authorizeEdit(Session session){auth.access(session).requireHospital(BED_VIEW).requireHospital(HOSPITAL_LAYOUT_EDIT);}
    private static void requireRoom(Connection c,long branch,long room)throws Exception {
        if(number(c,"""
            SELECT count(*) FROM rooms r JOIN floors f ON f.id=r.floor_id JOIN buildings b ON b.id=f.building_id
            WHERE r.id=? AND b.branch_id=?
            """,room,branch)==0)throw new CareException("The selected room is unavailable.");
    }
    private static long id(Map<String,String> row,String key){return Long.parseLong(row.get(key));}
    private static int integer(Map<String,String> row,String key){return Integer.parseInt(row.get(key));}
    private static String required(String input,int max,String field){
        String value=input==null?"":input.strip();
        if(value.isBlank()||value.length()>max)throw new CareException("Enter a "+field+" between 1 and "+max+" characters.");
        return value;
    }
}
