package com.careos.database;

import com.careos.exception.CareException;
import com.careos.model.Role;
import com.careos.security.Passwords;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.LocalDate;
import static com.careos.repository.Store.*;

public class Database implements AutoCloseable {
    @FunctionalInterface public interface Connections { Connection open() throws SQLException; }
    private final Connections connections;
    private final boolean postgres;
    private final HikariDataSource pool;

    protected Database(Connections connections,boolean postgres) {
        this.connections=connections;
        this.postgres=postgres;
        this.pool=null;
    }

    private Database(HikariDataSource pool){
        this.pool=pool;
        this.connections=pool::getConnection;
        this.postgres=true;
    }

    public static Database supabase(String url,String user,String password) {
        if(url==null || !url.matches("jdbc:postgresql://(?:[a-zA-Z0-9-]+\\.)*(?:supabase\\.com|supabase\\.co):[0-9]+/postgres"))
            throw new IllegalArgumentException("Set CAREOS_DB_JDBC_URL to the project’s Supabase JDBC URL without a password or query string.");
        if(user==null || user.isBlank() || password==null || password.isBlank())
            throw new IllegalArgumentException("Set CAREOS_DB_USER and CAREOS_DB_PASSWORD on the server.");
        var properties=new java.util.Properties();
        properties.setProperty("user",user);
        properties.setProperty("password",password);
        properties.setProperty("sslmode","verify-full");
        String rootCertificate=System.getenv("CAREOS_DB_SSL_ROOT_CERT");
        if(rootCertificate==null||rootCertificate.isBlank())
            properties.setProperty("sslfactory","org.postgresql.ssl.DefaultJavaSSLFactory");
        else properties.setProperty("sslrootcert",java.nio.file.Path.of(rootCertificate).toAbsolutePath().toString());
        properties.setProperty("connectTimeout","8");
        properties.setProperty("socketTimeout","25");
        properties.setProperty("stringtype","unspecified");
        var config=new HikariConfig();
        config.setJdbcUrl(url);
        config.setDataSourceProperties(properties);
        config.setMaximumPoolSize(4);
        config.setMinimumIdle(1);
        config.setConnectionTimeout(9_000);
        config.setConnectionInitSql("SET search_path TO careos_v06, pg_catalog");
        return new Database(new HikariDataSource(config));
    }

    public boolean postgres(){return postgres;}
    public Connection open() throws SQLException {
        Connection connection=connections.open();
        if(!postgres||pool!=null)return connection;
        try(var sql=connection.createStatement()){
            sql.execute("SET search_path TO careos_v06, pg_catalog");
            return connection;
        }catch(SQLException failure){
            try{connection.close();}catch(SQLException closing){failure.addSuppressed(closing);}
            throw failure;
        }
    }
    @Override public void close(){if(pool!=null)pool.close();}
    @FunctionalInterface public interface Work<T> { T run(Connection c) throws Exception; }
    public <T> T read(Work<T> work) {
        try (Connection c = open()) { return work.run(c); }
        catch (CareException e) { throw e; }
        catch (Exception e) { throw new CareException("The database operation could not be completed.", e); }
    }

    public synchronized <T> T transaction(Work<T> work) {
        return read(c -> {
            if(postgres)c.setTransactionIsolation(Connection.TRANSACTION_SERIALIZABLE);
            c.setAutoCommit(false);
            try { T result = work.run(c); c.commit(); return result; }
            catch (Exception e) {
                try{c.rollback();}catch(SQLException rollback){e.addSuppressed(rollback);}
                throw e;
            }
        });
    }
    public void initialize() {
        initialize(false);
    }
    public void initialize(boolean seedOperationalHistory) {
        transaction(c -> {
            if(postgres){
                // Read the latest schema version after acquiring the migration lock.
                c.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
                try(var statement=c.createStatement()){
                    statement.execute("SELECT pg_advisory_xact_lock(6062026)");
                }
                boolean current=number(c,"""
                    SELECT count(*) FROM pg_attribute
                    WHERE attrelid=to_regclass('careos_v06.users') AND attname='auth_user_id' AND NOT attisdropped
                      AND to_regclass('careos_v06.schema_version') IS NOT NULL
                    """)==1 && number(c,"SELECT max(version) FROM schema_version")==10;
                if(current){
                    applyScript(c,"/postgres/link-accounts.sql");
                    return null;
                }
                try(var statement=c.createStatement()){
                    statement.execute("CREATE SCHEMA IF NOT EXISTS careos_v06");
                    statement.execute("REVOKE ALL ON SCHEMA careos_v06 FROM PUBLIC");
                }
            }
            applyScript(c,"/db/schema.sql");
            boolean existing;
            try (Statement s = c.createStatement(); ResultSet r = s.executeQuery("SELECT count(*) FROM users")) {
                existing=r.next() && r.getInt(1)>0;
            }
            if(existing){
                EnterpriseMigration.upgrade(c);
                if(postgres)initializeIdentity(c);
                return null;
            }
            try (Statement s = c.createStatement()) {
                s.executeUpdate("INSERT INTO departments VALUES(1,'General Medicine'),(2,'Laboratory'),(3,'Pharmacy')");
                s.executeUpdate("INSERT INTO patients(id,name,dob,contact,allergies) VALUES(1,'Maya Demo Santos','2000-05-14','FICTIONAL CONTACT','No known allergies — fictional'),(2,'Leo Demo Cruz','1995-09-20','FICTIONAL CONTACT','Fictional allergy record')");
                s.executeUpdate("INSERT INTO medicines VALUES(1,'Demo medicine A — simulation only')");
                s.executeUpdate("INSERT INTO laboratory_tests VALUES(1,'Demo laboratory panel',35000)");
            }
            try (PreparedStatement p = c.prepareStatement("INSERT INTO medicine_batches VALUES(1,1,'DEMO-001',?,100,2500)")) { p.setString(1, LocalDate.now().plusYears(2).toString()); p.executeUpdate(); }
            for (Role role : Role.values()) {
                if (role == Role.PATIENT) continue;
                long id = role.ordinal()+1;
                String username = role == Role.LABORATORY_TECHNICIAN ? "lab" : role.name().toLowerCase();
                try (PreparedStatement p = c.prepareStatement("INSERT INTO users(id,username,email,password_hash,role,patient_id) VALUES(?,?,?,?,?,?)")) {
                    p.setLong(1,id); p.setString(2,username); p.setString(3,username+"@careos.example");
                    char[] password = (postgres?java.util.UUID.randomUUID().toString():"CareOS-Demo!2026").toCharArray();
                    try { p.setString(4,Passwords.hash(password)); } finally { java.util.Arrays.fill(password,'\0'); }
                    p.setString(5,role.name()); if(role==Role.PATIENT) p.setLong(6,1); else p.setNull(6,Types.INTEGER); p.executeUpdate();
                }
                if(role!=Role.PATIENT) try (PreparedStatement p=c.prepareStatement("INSERT INTO employees VALUES(?,?,?)")) {
                    p.setLong(1,id);p.setString(2,"Demo "+role.label());p.setInt(3,role==Role.PHARMACIST?3:role==Role.LABORATORY_TECHNICIAN?2:1);p.executeUpdate();
                }
            }
            try (PreparedStatement p=c.prepareStatement("INSERT INTO appointments(id,patient_id,doctor_id,nurse_id,department_id,starts_at,status) VALUES(1,1,2,3,1,?,'WAITING'),(2,2,2,3,1,?,'SCHEDULED')")) {
                p.setString(1,LocalDate.now().plusDays(1).atTime(9,0).toString());p.setString(2,LocalDate.now().plusDays(1).atTime(9,30).toString());p.executeUpdate();
            }
            try (Statement s=c.createStatement()) {
                s.executeUpdate("INSERT INTO invoices(id,appointment_id) VALUES(1,1),(2,2)");
                s.executeUpdate("INSERT INTO queues(appointment_id,priority) VALUES(1,0)");
            }
            if(seedOperationalHistory) OperationalFixture.seed(c);
            EnterpriseMigration.upgrade(c);
            if(seedOperationalHistory) OperationalFixture.seedInpatient(c);
            if(postgres)initializeIdentity(c);
            return null;
        });
    }

    private static void initializeIdentity(Connection connection)throws Exception{
        applyScript(connection,"/postgres/identity.sql");
        applyScript(connection,"/postgres/link-accounts.sql");
    }

    public static boolean isPostgres(Connection connection)throws SQLException {
        return "PostgreSQL".equals(connection.getMetaData().getDatabaseProductName());
    }

    public boolean seedDemo(){
        if(!postgres)throw new CareException("The workspace demo requires Supabase PostgreSQL.");
        // Claim the seed once in the same transaction as the data, including on a failed or competing import.
        return read(c->{
            c.setAutoCommit(false);
            try{
                number(c,"SELECT 1 FROM pg_advisory_xact_lock(6062027)");
                execute(c,"CREATE TABLE IF NOT EXISTS demo_seed_runs(code TEXT PRIMARY KEY, installed_at TIMESTAMPTZ NOT NULL DEFAULT now())");
                boolean installed=execute(c,"INSERT INTO demo_seed_runs(code) VALUES('workspace-demo-2026-v1') ON CONFLICT DO NOTHING")!=0;
                if(installed){
                    if(number(c,"SELECT count(*) FROM medicine_batches WHERE batch_number LIKE 'DEMO-WORK-%'")!=0)
                        throw new CareException("Demo batch numbers are already in use. The import did not change existing stock.");
                    applyScript(c,"/postgres/demo-workspace.sql");
                }
                c.commit();
                return installed;
            }catch(Exception e){
                try{c.rollback();}catch(SQLException rollback){e.addSuppressed(rollback);}
                throw e;
            }
        });
    }

    static void applyScript(Connection connection,String resource) throws Exception {
        if(isPostgres(connection)&&resource.startsWith("/db/"))resource="/postgres/"+resource.substring(4);
        try (var stream=Database.class.getResourceAsStream(resource); var statement=connection.createStatement()) {
            if (stream==null) throw new IllegalStateException("Missing database resource: "+resource);
            for (String sql : new String(stream.readAllBytes(),StandardCharsets.UTF_8).split(";")) {
                if (!sql.isBlank()) statement.execute(sql);
            }
        }
    }
}
