package com.careos.modules.pharmacy;

import com.careos.database.Database;
import com.careos.exception.CareException;
import com.careos.modules.files.LocalFiles;
import com.careos.security.*;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.Connection;
import java.time.LocalDate;
import java.util.*;
import static com.careos.repository.Store.*;
import static com.careos.security.Permission.*;

public final class InventoryService implements com.careos.remote.Workspace.Inventory {
    public record Medicine(long id,String name){@Override public String toString(){return name;}}
    public record Details(Medicine medicine,String selectedBatch,Map<String,String> prescription,
                          List<Map<String,String>> batches,List<Map<String,String>> receipts,
                          List<Map<String,String>> dispensing,LocalFiles.Payload image) {}
    private final Database db;
    private final AuthenticationService auth;
    public InventoryService(Database db,AuthenticationService auth){this.db=db;this.auth=auth;}

    public List<Medicine> catalog(Session session){
        Access access=auth.access(session);
        if(!access.hospital(INVENTORY_VIEW)&&!access.allows(CONSULTATION_SIGN))throw new CareException("You cannot open the medicine catalog.");
        return db.read(c->rows(c,"SELECT id,name FROM medicines ORDER BY lower(name)").stream()
            .map(row->new Medicine(Long.parseLong(row.get("id")),row.get("name"))).toList());
    }

    public List<Map<String,String>> receipts(Session session,String batch){
        auth.access(session).requireHospital(INVENTORY_VIEW);
        return db.read(c->receipts(c,batch));
    }

    private static List<Map<String,String>> receipts(Connection c,String batch)throws Exception{
        return rows(c,"""
                SELECT sr.created_at AS "Received",sr.units AS "Units",e.name AS "Received by" FROM stock_receipts sr
                JOIN medicine_batches b ON b.id=sr.batch_id JOIN employees e ON e.id=sr.actor_id
                WHERE b.batch_number=? ORDER BY sr.id DESC LIMIT 250
                """,batch);
    }

    public Details batchDetails(Session session,String batch){
        auth.access(session).requireHospital(INVENTORY_VIEW);
        return db.read(c->{
            var selected=rows(c,"""
                SELECT m.id,m.name FROM medicine_batches b JOIN medicines m ON m.id=b.medicine_id
                WHERE b.batch_number=?
                """,batch);
            if(selected.size()!=1)throw new CareException("This medicine batch is unavailable or its number is ambiguous.");
            var row=selected.getFirst();
            Medicine medicine=new Medicine(Long.parseLong(row.get("id")),row.get("name"));
            return new Details(medicine,batch,Map.of(),batches(c,medicine.id(),batch),receipts(c,batch),List.of(),medicineImage(c,medicine.id()));
        });
    }

    public Details prescriptionDetails(Session session,long prescription){
        Access access=auth.access(session).require(PHARMACY_VIEW);
        return db.read(c->{
            var selected=rows(c,"""
                SELECT pr.id AS "Prescription",pr.appointment_id AS "Visit",pr.created_at AS "Ordered",
                    pr.quantity AS "Quantity",pr.status AS "Status",pr.instructions AS "Instructions",
                    m.id AS medicine_id,m.name AS medicine_name
                FROM prescriptions pr JOIN appointments a ON a.id=pr.appointment_id JOIN medicines m ON m.id=pr.medicine_id
                WHERE pr.id=? AND ("""+access.visits(PHARMACY_VIEW)+")",prescription);
            if(selected.isEmpty())throw new CareException("This prescription is unavailable with your current access.");
            var facts=new LinkedHashMap<>(selected.getFirst());
            long medicineId=Long.parseLong(facts.remove("medicine_id"));
            Medicine medicine=new Medicine(medicineId,facts.remove("medicine_name"));
            var dispensing=rows(c,"""
                SELECT b.batch_number AS "Batch",tx.quantity AS "Quantity",tx.created_at AS "Dispensed"
                FROM inventory_transactions tx JOIN medicine_batches b ON b.id=tx.batch_id WHERE tx.prescription_id=?
                """,prescription);
            var stock=access.hospital(INVENTORY_VIEW)?batches(c,medicineId,null):List.<Map<String,String>>of();
            return new Details(medicine,null,Collections.unmodifiableMap(facts),stock,List.of(),dispensing,medicineImage(c,medicineId));
        });
    }

    private static List<Map<String,String>> batches(Connection c,long medicine,String selected)throws Exception{
        return rows(c,"""
            SELECT batch_number AS "Batch",expires_on AS "Expires",stock AS "Stock",
                printf('PHP %.2f',price_cents/100.0) AS "Price"
            FROM medicine_batches WHERE medicine_id=?
            ORDER BY CASE WHEN batch_number=? THEN 0 ELSE 1 END,expires_on,batch_number LIMIT 250
            """,medicine,selected);
    }

    public void receive(Session session,String medicine,String batch,LocalDate expiration,int units,BigDecimal unitPrice){
        receive(session,medicine,batch,expiration,units,unitPrice,null);
    }

    public void receive(Session session,String medicine,String batch,LocalDate expiration,int units,BigDecimal unitPrice,Path image){
        receiveWithImage(session,medicine,batch,expiration,units,unitPrice,image==null?null:LocalFiles.read(image,true));
    }

    @Override public void receiveWithImage(Session session,String medicine,String batch,LocalDate expiration,int units,BigDecimal unitPrice,LocalFiles.Payload image){
        Access access=auth.access(session).requireHospital(INVENTORY_RECEIVE);
        if(image!=null)access.requireHospital(MEDICINE_IMAGE_EDIT);
        LocalFiles.Payload picture=image==null?null:LocalFiles.validate(image,true);
        String safeMedicine=required(medicine,100,"a medicine name");
        String safeBatch=required(batch,50,"a batch number").toUpperCase(Locale.ROOT);
        if(expiration==null||expiration.isBefore(LocalDate.now()))throw new CareException("Enter an expiration date of today or later.");
        if(units<1||units>1_000_000)throw new CareException("Enter a quantity between 1 and 1,000,000.");
        long cents=price(unitPrice);
        db.transaction(c->{
            var named=rows(c,"SELECT id FROM medicines WHERE lower(name)=lower(?) ORDER BY id LIMIT 2",safeMedicine);
            if(named.size()>1)throw new CareException("This medicine name matches more than one catalog entry.");
            var existing=rows(c,"SELECT * FROM medicine_batches WHERE lower(batch_number)=lower(?)",safeBatch);
            if(existing.size()>1)throw new CareException("The batch number is ambiguous. Use a different batch number.");
            long id;
            if(!existing.isEmpty()){
                var current=existing.getFirst();
                if(named.isEmpty()||!named.getFirst().get("id").equals(current.get("medicine_id"))||!expiration.toString().equals(current.get("expires_on"))||cents!=Long.parseLong(current.get("price_cents")))
                    throw new CareException("This batch already exists with different details. Match the saved medicine, expiry, and price or enter a new batch number.");
                id=Long.parseLong(current.get("id"));
                if(execute(c,"UPDATE medicine_batches SET stock=stock+? WHERE id=? AND stock<=?",units,id,Integer.MAX_VALUE-units)!=1)
                    throw new CareException("The resulting stock quantity exceeds the supported limit.");
            }else{
                long medicineId=named.isEmpty()?insert(c,"INSERT INTO medicines(name) VALUES(?)",safeMedicine):Long.parseLong(named.getFirst().get("id"));
                id=insert(c,"INSERT INTO medicine_batches(medicine_id,batch_number,expires_on,stock,price_cents) VALUES(?,?,?,?,?)",medicineId,safeBatch,expiration.toString(),units,cents);
            }
            insert(c,"INSERT INTO stock_receipts(batch_id,actor_id,units) VALUES(?,?,?)",id,session.userId(),units);
            if(picture!=null)saveImage(c,session,number(c,"SELECT medicine_id FROM medicine_batches WHERE id=?",id),picture);
            audit(c,session.userId(),"RECEIVE_MEDICINE_STOCK",id);
            return null;
        });
    }

    public LocalFiles.Payload image(Session session,String batch){
        auth.access(session).requireHospital(INVENTORY_VIEW);
        return db.read(c->medicineImage(c,number(c,"SELECT medicine_id FROM medicine_batches WHERE batch_number=?",batch)));
    }

    private static LocalFiles.Payload medicineImage(Connection c,long medicine)throws Exception{
        try(var query=statement(c,"SELECT filename,content FROM medicine_images WHERE medicine_id=?",medicine);
            var result=query.executeQuery()){
            return result.next()?new LocalFiles.Payload(result.getString(1),result.getBytes(2)):null;
        }
    }

    public void changeImage(Session session,String batch,Path source){
        changeImageContent(session,batch,source==null?null:LocalFiles.read(source,true));
    }

    @Override public void changeImageContent(Session session,String batch,LocalFiles.Payload source){
        auth.access(session).requireHospital(INVENTORY_VIEW).requireHospital(MEDICINE_IMAGE_EDIT);
        var picture=source==null?null:LocalFiles.validate(source,true);
        db.transaction(c->{
            long medicine=number(c,"SELECT medicine_id FROM medicine_batches WHERE batch_number=?",batch);
            if(medicine==0)throw new CareException("Select a valid medicine batch.");
            if(picture==null){
                if(execute(c,"DELETE FROM medicine_images WHERE medicine_id=?",medicine)>0)audit(c,session.userId(),"REMOVE_MEDICINE_IMAGE",medicine);
            }else saveImage(c,session,medicine,picture);
            return null;
        });
    }

    private static void saveImage(java.sql.Connection c,Session session,long medicine,LocalFiles.Payload picture)throws Exception{
        execute(c,"""
            INSERT INTO medicine_images VALUES(?,?,?,?) ON CONFLICT(medicine_id)
            DO UPDATE SET filename=excluded.filename,content=excluded.content,updated_by=excluded.updated_by
            """,medicine,picture.name(),picture.bytes(),session.userId());
        audit(c,session.userId(),"SAVE_MEDICINE_IMAGE",medicine);
    }

    private static long price(BigDecimal value){
        try{
            long cents=value.movePointRight(2).longValueExact();
            if(cents>=0&&cents<=100_000_000)return cents;
        }catch(ArithmeticException|NullPointerException e){/* Explain the price rule below. */}
        throw new CareException("Enter a unit price between PHP 0 and 1,000,000 with at most two decimal places.");
    }

    private static String required(String text,int limit,String field){
        String value=text==null?"":text.strip();
        if(value.isBlank()||value.length()>limit)throw new CareException("Enter "+field+" up to "+limit+" characters.");
        return value;
    }
}
