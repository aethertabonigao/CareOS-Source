package com.careos.remote;

import com.careos.database.Database;
import com.careos.exception.CareException;
import com.careos.modules.administration.*;
import com.careos.modules.chat.StaffChat;
import com.careos.modules.dashboard.*;
import com.careos.modules.inpatient.*;
import com.careos.modules.notifications.NotificationInbox;
import com.careos.modules.patients.*;
import com.careos.modules.pharmacy.InventoryService;
import com.careos.security.*;
import com.careos.service.CareService;
import com.google.gson.*;
import com.sun.net.httpserver.*;
import java.io.IOException;
import java.lang.reflect.*;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.logging.Logger;

public final class WorkspaceServer implements AutoCloseable {
    private static final Logger LOG=Logger.getLogger(WorkspaceServer.class.getName());
    private static final int IDLE_SECONDS=900;
    private final HttpServer http;
    private final ExecutorService workers=Executors.newFixedThreadPool(12);
    private final ScheduledExecutorService expiry=Executors.newSingleThreadScheduledExecutor();
    private final AuthenticationService auth;
    private final Map<String,Operation> operations=new HashMap<>();
    private final ConcurrentMap<String,Login> logins=new ConcurrentHashMap<>();

    private record Operation(Object service,Method method){}
    private record Login(Session session,Instant expires){}

    public WorkspaceServer(InetSocketAddress address,Database database,AuthenticationService auth)throws IOException{
        this.auth=auth;
        bind(Workspace.Accounts.class,auth);
        bind(Workspace.Care.class,new CareService(database,auth));
        bind(Workspace.Dashboard.class,new DashboardService(database,auth));
        bind(Workspace.Administration.class,new AccessAdministration(database,auth));
        bind(Workspace.Inpatient.class,new InpatientService(database,auth));
        bind(Workspace.Preferences.class,new WorkspacePreferences(database,auth));
        bind(Workspace.Charts.class,new PatientRecords(database,auth));
        bind(Workspace.Inventory.class,new InventoryService(database,auth));
        bind(Workspace.Profiles.class,new EmployeeProfiles(database,auth));
        bind(Workspace.Chat.class,new StaffChat(database,auth));
        bind(Workspace.Registration.class,new EmployeeRegistration(database,auth));
        bind(Workspace.Notifications.class,new NotificationInbox(database,auth));
        bind(Workspace.Layout.class,new HospitalLayout(database,auth));
        bind(Workspace.Files.class,new PatientFiles(database,auth));
        bind(Workspace.Doctors.class,new DoctorDirectory(database,auth));
        http=HttpServer.create(address,32);
        http.setExecutor(workers);
        http.createContext(Protocol.RPC,this::handle);
        http.createContext("/health",request->{
            try(request){
                if(!"GET".equals(request.getRequestMethod())||!"/health".equals(request.getRequestURI().getPath())){
                    fail(request,404,"The requested CareOS endpoint is unavailable.");
                    return;
                }
                reply(request,200,"data",new JsonPrimitive("ready"));
            }
        });
    }

    private <T> void bind(Class<T> contract,T service){
        for(Method method:contract.getDeclaredMethods()){
            var old=operations.put(Protocol.route(contract,method),new Operation(service,method));
            if(old!=null)throw new IllegalStateException("Ambiguous workspace operation "+method.getName());
        }
    }

    public int port(){return http.getAddress().getPort();}
    public void start(){
        http.start();
        expiry.scheduleAtFixedRate(this::expire,1,1,TimeUnit.MINUTES);
    }

    private void expire(){
        Instant now=Instant.now();
        for(var entry:logins.entrySet()){
            var login=entry.getValue();
            if(login.expires().isBefore(now)&&logins.remove(entry.getKey(),login))auth.forget(login.session());
        }
    }

    private void handle(HttpExchange request)throws IOException{
        try(request){
            if(!"POST".equals(request.getRequestMethod())){
                fail(request,405,"Use the CareOS desktop app to access this operation.");
                return;
            }
            var operation=operations.get(request.getRequestURI().getRawPath());
            if(operation==null){
                fail(request,404,"This operation is unavailable. Check that the CareOS app and service versions match.");
                return;
            }
            var method=operation.method();
            var types=method.getParameterTypes();
            var generic=method.getGenericParameterTypes();
            var args=new Object[types.length];
            boolean authorized=types.length>0&&types[0]==Session.class;
            String token=null;
            Login login=null;
            if(authorized){
                var header=request.getRequestHeaders().getFirst("Authorization");
                if(header!=null&&header.startsWith("Bearer ")){
                    token=header.substring(7);
                    login=logins.get(token);
                }
                if(login==null||login.expires().isBefore(Instant.now())){
                    fail(request,401,"Your session has ended. Please sign in again.");
                    return;
                }
                args[0]=login.session();
            }
            try{
                byte[] body=request.getRequestBody().readNBytes(Protocol.MAX_BODY+1);
                if(body.length>Protocol.MAX_BODY){
                    fail(request,413,"The request is too large.");
                    return;
                }
                var data=JsonParser.parseString(new String(body,StandardCharsets.UTF_8)).getAsJsonArray();
                int offset=authorized?1:0;
                if(data.size()!=args.length-offset)throw new IllegalArgumentException("Wrong number of arguments");
                for(int i=offset;i<types.length;i++)args[i]=Protocol.JSON.fromJson(data.get(i-offset),generic[i]);
                if(authorized){
                    if(method.getName().equals("logout")&&operation.service()==auth)logins.remove(token);
                    else{
                        // The service operation checks account activity and its own record permissions.
                        auth.requireSession(login.session());
                        logins.replace(token,login,new Login(login.session(),Instant.now().plusSeconds(IDLE_SECONDS)));
                    }
                }
                Object result=method.invoke(operation.service(),args);
                if(result instanceof Session session){
                    String newToken=UUID.randomUUID().toString();
                    logins.put(newToken,new Login(session,Instant.now().plusSeconds(IDLE_SECONDS)));
                    result=new WorkspaceClient.Login(session.userId(),session.username(),session.role(),newToken);
                }
                reply(request,200,"data",Protocol.JSON.toJsonTree(result));
            }catch(InvocationTargetException invoked){
                if(invoked.getCause() instanceof CareException rejected)failWithMessage(request,method,rejected);
                else fail(request,400,"Check the values entered and try again.");
            }catch(CareException rejected){
                failWithMessage(request,method,rejected);
            }catch(JsonParseException|IllegalStateException|IllegalArgumentException|IllegalAccessException invalid){
                fail(request,400,"Check the values entered and try again.");
            }finally{
                for(var arg:args)if(arg instanceof char[] secret)Arrays.fill(secret,'\0');
            }
        }
    }

    private void failWithMessage(HttpExchange request,Method method,CareException failure)throws IOException{
        if(failure.getCause() instanceof java.sql.SQLException sql){
            LOG.warning("Database error during "+method.getName()+" (SQLSTATE "+sql.getSQLState()+")");
            fail(request,503,"Supabase could not complete the database operation.");
        }else fail(request,400,failure.getMessage());
    }

    private static void fail(HttpExchange request,int status,String message)throws IOException{
        reply(request,status,"error",new JsonPrimitive(message));
    }

    private static void reply(HttpExchange request,int status,String key,JsonElement value)throws IOException{
        var response=new JsonObject();
        response.add(key,value);
        byte[] bytes=response.toString().getBytes(StandardCharsets.UTF_8);
        request.getResponseHeaders().set("Content-Type","application/json; charset=utf-8");
        request.getResponseHeaders().set("Cache-Control","no-store");
        request.sendResponseHeaders(status,bytes.length);
        request.getResponseBody().write(bytes);
    }

    @Override public void close(){
        expiry.shutdownNow();
        http.stop(0);
        workers.shutdownNow();
    }

    public static void main(String[] args)throws IOException{
        var env=System.getenv();
        var database=Database.supabase(env.get("CAREOS_DB_JDBC_URL"),env.get("CAREOS_DB_USER"),env.get("CAREOS_DB_PASSWORD"));
        try{
            if(Arrays.equals(args,new String[]{"--seed-demo"})){
                LOG.info(database.seedDemo()?"Fictional workspace demo records added.":"Fictional workspace demo records are already installed.");
                database.close();
                return;
            }
            database.initialize(Boolean.parseBoolean(env.getOrDefault("CAREOS_SEED_HISTORY","false")));
            var address=new InetSocketAddress(env.getOrDefault("CAREOS_BIND","127.0.0.1"),Integer.parseInt(env.getOrDefault("PORT","8080")));
            var server=new WorkspaceServer(address,database,new AuthenticationService(database));
            Runtime.getRuntime().addShutdownHook(new Thread(()->{
                server.close();
                database.close();
            }));
            server.start();
            if("1".equals(env.get("CAREOS_DESKTOP_CHILD")))System.out.println("CAREOS_READY "+server.port());
            LOG.info("CareOS service listening on "+address);
        }catch(RuntimeException|IOException failure){
            database.close();
            throw failure;
        }
    }
}
