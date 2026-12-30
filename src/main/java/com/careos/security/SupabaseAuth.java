package com.careos.security;

import com.careos.exception.CareException;
import com.google.gson.*;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

final class SupabaseAuth {
    private static final URI PROJECT=URI.create("https://fqprxjzlrtupsbflhonk.supabase.co/");
    private static final String KEY="sb_publishable_tVArZ8rvxPkLEum2pDi5Yw_gfNTW6RR";
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final Gson json=new Gson();

    private record Credentials(UUID id,String token){}

    boolean verify(String email,char[] password,UUID expected){
        var credentials=signIn(email,password);
        return credentials!=null&&credentials.id().equals(expected);
    }

    void changePassword(String email,char[] current,char[] replacement,UUID expected){
        var credentials=signIn(email,current);
        if(credentials==null||!credentials.id().equals(expected))throw new CareException("The current password is incorrect.");
        var response=send("user","PUT",Map.of("password",new String(replacement)),credentials.token());
        if(response.statusCode()!=200)throw new CareException("Supabase could not change the password. Choose another password or try again shortly.");
    }

    private Credentials signIn(String email,char[] password){
        var response=send("token?grant_type=password","POST",Map.of("email",email,"password",new String(password)),null);
        if(response.statusCode()==400||response.statusCode()==401)return null;
        if(response.statusCode()!=200)throw new CareException("Supabase sign-in is temporarily unavailable. Try again shortly.");
        try{
            var body=JsonParser.parseString(response.body()).getAsJsonObject();
            return new Credentials(UUID.fromString(body.getAsJsonObject("user").get("id").getAsString()),body.get("access_token").getAsString());
        }catch(RuntimeException invalid){
            throw new CareException("Supabase returned an invalid sign-in response.");
        }
    }

    private HttpResponse<String> send(String path,String method,Object body,String token){
        var builder=HttpRequest.newBuilder(PROJECT.resolve("auth/v1/"+path)).timeout(Duration.ofSeconds(12))
            .header("apikey",KEY).header("Content-Type","application/json")
            .method(method,HttpRequest.BodyPublishers.ofString(json.toJson(body)));
        if(token!=null)builder.header("Authorization","Bearer "+token);
        try{return http.send(builder.build(),HttpResponse.BodyHandlers.ofString());}
        catch(InterruptedException interrupted){
            Thread.currentThread().interrupt();
            throw new CareException("Supabase sign-in was interrupted.");
        }catch(IOException unavailable){
            throw new CareException("The CareOS service could not reach Supabase Auth.");
        }
    }
}
