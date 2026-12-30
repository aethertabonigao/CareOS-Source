package com.careos.remote;

import com.careos.exception.CareException;
import com.careos.model.Role;
import com.careos.security.Session;
import com.google.gson.*;
import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;

public final class WorkspaceClient {
    private volatile URI endpoint;
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final Map<Session,String> sessions=Collections.synchronizedMap(new IdentityHashMap<>());

    public WorkspaceClient(URI endpoint){
        String host=endpoint.getHost();
        boolean local=host!=null&&"http".equals(endpoint.getScheme())&&Set.of("localhost","127.0.0.1","[::1]").contains(host);
        if(host==null||(!"https".equals(endpoint.getScheme())&&!local)||endpoint.getUserInfo()!=null
                ||endpoint.getQuery()!=null||endpoint.getFragment()!=null||
                !(endpoint.getPath().isEmpty()||endpoint.getPath().equals("/")))
            throw new IllegalArgumentException("The CareOS service must have an HTTPS address or use localhost.");
        this.endpoint=endpoint;
    }

    public static WorkspaceClient configured(){
        String packaged=System.getProperty("careos.defaultServer","http://127.0.0.1:8080");
        return new WorkspaceClient(URI.create(System.getProperty("careos.server",
            System.getenv().getOrDefault("CAREOS_SERVER_URL",packaged))));
    }

    public void useLocalPort(int port){
        if(port<1||port>65_535)throw new IllegalArgumentException("Invalid CareOS service port.");
        endpoint=URI.create("http://127.0.0.1:"+port);
    }

    public <T> T service(Class<T> contract){
        if(contract.getDeclaringClass()!=Workspace.class||!contract.isInterface())throw new IllegalArgumentException("Unknown workspace service.");
        return contract.cast(Proxy.newProxyInstance(contract.getClassLoader(),new Class<?>[]{contract},(proxy,method,raw)->{
            Object[] args=raw==null?new Object[0]:raw;
            if(method.getDeclaringClass()==Object.class)return switch(method.getName()){
                case "toString" -> "CareOS "+contract.getSimpleName()+" client";
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy==args[0];
                default -> throw new UnsupportedOperationException();
            };
            return invoke(contract,method,args);
        }));
    }

    public void checkReady(){
        var request=HttpRequest.newBuilder(endpoint.resolve("/health")).timeout(Duration.ofSeconds(5)).GET().build();
        send(request);
    }

    private Object invoke(Class<?> contract,Method method,Object[] args){
        Session session=null;
        var data=new JsonArray();
        try{
            var parameterTypes=method.getParameterTypes();
            for(int i=0;i<args.length;i++){
                if(parameterTypes[i]==Session.class){
                    session=(Session)args[i];
                    if(session==null||!sessions.containsKey(session))throw new CareException("Your session has ended. Please sign in again.");
                }else data.add(Protocol.JSON.toJsonTree(args[i]));
            }
            var request=HttpRequest.newBuilder(endpoint.resolve(Protocol.route(contract,method))).timeout(Duration.ofSeconds(30))
                .header("Content-Type","application/json").header("Accept","application/json")
                .POST(HttpRequest.BodyPublishers.ofString(data.toString(),StandardCharsets.UTF_8));
            if(session!=null)request.header("Authorization","Bearer "+sessions.get(session));
            var reply=send(request.build()).get("data");
            if(method.getReturnType()==Session.class){
                var signedIn=Protocol.JSON.fromJson(reply,Login.class);
                session=Session.displayIdentity(signedIn.id(),signedIn.username(),signedIn.role());
                sessions.put(session,signedIn.token());
                return session;
            }
            if(method.getReturnType()==void.class)return null;
            return Protocol.JSON.fromJson(reply,method.getGenericReturnType());
        }finally{
            if(contract==Workspace.Accounts.class&&method.getName().equals("logout")&&session!=null)sessions.remove(session);
            for(var argument:args)if(argument instanceof char[] password)Arrays.fill(password,'\0');
        }
    }

    private JsonObject send(HttpRequest request){
        try{
            var response=http.send(request,HttpResponse.BodyHandlers.ofInputStream());
            String body;
            try(var input=response.body()){
                byte[] bytes=input.readNBytes(Protocol.MAX_BODY+1);
                if(bytes.length>Protocol.MAX_BODY)throw new IOException("Response exceeded limit");
                body=new String(bytes,StandardCharsets.UTF_8);
            }
            if(response.statusCode()==503)throw new CareException("CareOS could not reach its Supabase database. Try again shortly.");
            var json=JsonParser.parseString(body).getAsJsonObject();
            if(response.statusCode()!=200)throw new CareException(json.has("error")?json.get("error").getAsString():"The CareOS service could not complete the request.");
            return json;
        }catch(InterruptedException interrupted){
            Thread.currentThread().interrupt();
            throw new CareException("The request was interrupted.");
        }catch(IOException|JsonParseException|IllegalStateException unavailable){
            throw new CareException("The CareOS service is unavailable. Check the service address and try again.");
        }
    }

    record Login(long id,String username,Role role,String token){}
}
