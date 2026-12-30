package com.careos.repository;

import java.sql.*;
import java.util.*;

/** JDBC mechanics only; services own permissions and workflow decisions. */
public final class Store {
    private Store() { }
    public static PreparedStatement statement(Connection c,String sql,Object... values) throws SQLException {
        PreparedStatement p=c.prepareStatement(sql);
        try{
            for(int i=0;i<values.length;i++) p.setObject(i+1,values[i]);
            return p;
        }catch(SQLException failure){
            p.close();
            throw failure;
        }
    }
    public static int execute(Connection c,String sql,Object... values) throws SQLException {
        try(var p=statement(c,sql,values)) { return p.executeUpdate(); }
    }
    public static long insert(Connection c,String sql,Object... values) throws SQLException {
        return number(c,sql+" RETURNING id",values);
    }
    public static List<Map<String,String>> rows(Connection c,String sql,Object... values) throws SQLException {
        try(var p=statement(c,sql,values);var r=p.executeQuery()) {
            List<Map<String,String>> rows=new ArrayList<>();
            while(r.next()) {
                Map<String,String> row=new LinkedHashMap<>();
                for(int i=1;i<=r.getMetaData().getColumnCount();i++) row.put(r.getMetaData().getColumnLabel(i),r.getString(i));
                rows.add(Collections.unmodifiableMap(row));
            }
            return rows;
        }
    }
    public static long number(Connection c,String sql,Object... values) throws SQLException {
        try(var p=statement(c,sql,values);var r=p.executeQuery()) { return r.next()?r.getLong(1):0; }
    }
    public static void audit(Connection c,long actor,String action,long entity) throws SQLException {
        execute(c,"INSERT INTO audit_logs(actor_id,action,entity_id) VALUES(?,?,?)",actor,action,entity);
    }
}
