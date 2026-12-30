package com.careos.app;

import com.careos.exception.CareException;
import com.careos.remote.WorkspaceClient;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Arrays;
import java.util.concurrent.*;
import java.util.logging.Logger;

/** Starts the bundled service on an unused loopback port. Only this app owns the child process. */
public final class LocalWorkspace implements AutoCloseable {
    private static final Logger LOG=Logger.getLogger(LocalWorkspace.class.getName());
    private static final String DATABASE="jdbc:postgresql://aws-1-ap-northeast-2.pooler.supabase.com:5432/postgres";
    private static final String DATABASE_USER="postgres.fqprxjzlrtupsbflhonk";
    private static final String READY="CAREOS_READY ";
    private final Path home;
    private final WorkspaceClient client;
    private final WindowsDatabasePassword saved;
    private final Path motionPreference;
    private volatile Process process;
    private volatile boolean connected;
    private volatile boolean closed;

    LocalWorkspace(Path home,WorkspaceClient client){
        this(home,client,Path.of(System.getenv().getOrDefault("LOCALAPPDATA",
            Path.of(System.getProperty("user.home"),"AppData","Local").toString())));
    }
    LocalWorkspace(Path home,WorkspaceClient client,Path localData){
        this.home=home.toAbsolutePath().normalize();
        this.client=client;
        saved=new WindowsDatabasePassword(localData,DATABASE,DATABASE_USER);
        motionPreference=localData.resolve("CareOS").resolve("reduced-motion");
    }

    public boolean hasSavedPassword(){return saved.exists();}
    public boolean reducedMotion(){return Files.isRegularFile(motionPreference);}

    public void rememberReducedMotion(boolean reduced){
        try{
            if(reduced){
                Files.createDirectories(motionPreference.getParent());
                Files.writeString(motionPreference,"enabled");
            }else Files.deleteIfExists(motionPreference);
        }catch(IOException unavailable){
            LOG.warning("Windows could not remember the CareOS animation preference.");
        }
    }
    public boolean ready(){
        Process current=process;
        return connected&&current!=null&&current.isAlive();
    }

    public synchronized void connect(char[] supplied){
        char[] password=supplied;
        boolean entered=supplied!=null&&supplied.length>0;
        try{
            if(ready())return;
            if(closed)throw new CareException("CareOS is closing.");
            if(!entered){
                if(!saved.exists())throw new CareException("Enter the Supabase database password below your staff password.");
                try{password=saved.read();}
                catch(IOException|RuntimeException invalid){
                    throw new CareException("Enter the Supabase database password to replace the saved one.");
                }
            }
            if(password.length==0)throw new CareException("Enter the Supabase database password.");
            start(password);
            if(entered){
                try{saved.save(password);}
                catch(IOException|RuntimeException unavailable){
                    LOG.warning("Windows could not remember the database password.");
                }
            }
        }finally{
            if(password!=null)Arrays.fill(password,'\0');
            if(supplied!=null&&supplied!=password)Arrays.fill(supplied,'\0');
        }
    }

    private void start(char[] password){
        Path java=home.resolve("runtime/bin/javaw.exe");
        Path jar=home.resolve("careos-0.6.1.jar");
        Path certificate=home.resolve("prod-ca-2021.crt");
        if(!Files.isRegularFile(java)||!Files.isRegularFile(jar)||!Files.isRegularFile(certificate))
            throw new CareException("Extract the entire CareOS ZIP and keep the CareOS and Service folders together.");
        ProcessBuilder builder=new ProcessBuilder(java.toString(),"-cp",jar+";"+home.resolve("lib")+"\\*",
            "com.careos.remote.WorkspaceServer").directory(home.toFile()).redirectErrorStream(true);
        var env=builder.environment();
        env.put("CAREOS_BIND","127.0.0.1");
        env.put("PORT","0");
        env.put("CAREOS_DESKTOP_CHILD","1");
        env.put("CAREOS_SEED_HISTORY","false");
        env.put("CAREOS_DB_JDBC_URL",DATABASE);
        env.put("CAREOS_DB_USER",DATABASE_USER);
        env.put("CAREOS_DB_SSL_ROOT_CERT",certificate.toString());
        env.put("CAREOS_DB_PASSWORD",new String(password));
        try{
            process=builder.start();
        }catch(IOException unavailable){
            throw new CareException("Windows could not start the bundled CareOS service.");
        }finally{env.remove("CAREOS_DB_PASSWORD");}
        Process started=process;
        if(closed){started.destroy();throw new CareException("CareOS is closing.");}
        var readyPort=new CompletableFuture<Integer>();
        Thread.startVirtualThread(()->readReadyPort(started,readyPort));
        try{
            client.useLocalPort(readyPort.get(35,TimeUnit.SECONDS));
            client.checkReady();
            connected=true;
        }catch(InterruptedException interrupted){
            Thread.currentThread().interrupt();
            started.destroy();
            throw new CareException("The database connection was interrupted.");
        }catch(ExecutionException|TimeoutException|CareException failure){
            started.destroy();
            throw new CareException("CareOS could not connect to Supabase. Check the database password and your internet connection.");
        }
    }

    private static void readReadyPort(Process started,CompletableFuture<Integer> port){
        try(var lines=started.inputReader(StandardCharsets.UTF_8)){
            for(String line;(line=lines.readLine())!=null;){
                if(line.startsWith(READY))port.complete(Integer.parseInt(line.substring(READY.length())));
            }
        }catch(IOException|NumberFormatException stopped){
            port.completeExceptionally(stopped);
        }finally{port.completeExceptionally(new IOException("CareOS service stopped."));}
    }

    @Override public void close(){
        closed=true;
        Process current=process;
        if(current!=null)current.destroy();
    }
}
