package com.careos.remote;

import com.google.gson.*;
import java.lang.reflect.Method;
import java.lang.reflect.Type;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.function.Function;

final class Protocol {
    static final int MAX_BODY=15*1024*1024;
    static final String RPC="/v1/workspace/";
    static final Gson JSON=new GsonBuilder()
        .registerTypeAdapter(LocalDate.class,new TextCodec<>(LocalDate::parse,LocalDate::toString))
        .registerTypeAdapter(LocalDateTime.class,new TextCodec<>(LocalDateTime::parse,LocalDateTime::toString))
        .registerTypeAdapter(byte[].class,new TextCodec<>(Base64.getDecoder()::decode,Base64.getEncoder()::encodeToString))
        .serializeNulls().create();

    private Protocol(){}

    static String route(Class<?> service,Method method){
        return RPC+service.getSimpleName()+"/"+method.getName()+"/"+method.getParameterCount();
    }

    private record TextCodec<T>(Function<String,T> parse,Function<T,String> format)
            implements JsonSerializer<T>,JsonDeserializer<T>{
        public JsonElement serialize(T value,Type type,JsonSerializationContext context){
            return new JsonPrimitive(format.apply(value));
        }
        public T deserialize(JsonElement value,Type type,JsonDeserializationContext context){
            return parse.apply(value.getAsString());
        }
    }
}
