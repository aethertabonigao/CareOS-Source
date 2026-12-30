package com.careos.modules.files;

import com.careos.exception.CareException;

import javax.imageio.ImageIO;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

public final class LocalFiles {
    public static final int PATIENT_LIMIT=10*1024*1024, IMAGE_LIMIT=5*1024*1024;
    public record Payload(String name,byte[] bytes) {}
    private LocalFiles(){}

    public static Payload read(Path path,boolean imageOnly){
        String name=path.getFileName().toString();
        int limit=imageOnly?IMAGE_LIMIT:PATIENT_LIMIT;
        try(var input=Files.newInputStream(path)){
            return validate(new Payload(name,input.readNBytes(limit+1)),imageOnly);
        }catch(IOException e){throw new CareException("Could not read the selected file.",e);}
    }

    public static Payload validate(Payload payload,boolean imageOnly){
        if(payload==null || payload.name()==null || payload.bytes()==null)
            throw new CareException("Choose a file to upload.");
        String name=payload.name();
        byte[] bytes=payload.bytes();
        if(name.isBlank()||name.length()>200||name.contains("/")||name.contains("\\")||name.chars().anyMatch(Character::isISOControl))
            throw new CareException("Choose a file with a valid name of at most 200 characters.");
        int limit=imageOnly?IMAGE_LIMIT:PATIENT_LIMIT;
        try{
            if(bytes.length==0||bytes.length>limit)throw new CareException("Choose a nonempty file up to "+limit/(1024*1024)+" MB.");
            String lower=name.toLowerCase(Locale.ROOT);
            if(lower.endsWith(".png")||lower.endsWith(".jpg")||lower.endsWith(".jpeg")){
                verifyImage(bytes,lower);
            }else if(!imageOnly&&lower.endsWith(".pdf")&&starts(bytes,"%PDF-".getBytes(StandardCharsets.US_ASCII))){
                // PDF files are stored and exported without rendering or running their contents.
            }else if(!imageOnly&&lower.endsWith(".txt")){
                StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes));
                for(byte value:bytes)if(value==0)throw new CareException("Choose a plain UTF-8 text file.");
            }else throw new CareException(imageOnly?"Choose a PNG or JPEG image.":"Choose a PDF, PNG, JPEG, or UTF-8 text file.");
            return new Payload(name,bytes);
        }catch(IOException e){throw new CareException("Could not read the selected file or its format is invalid.",e);}
    }

    public static void save(Path destination,byte[] bytes){
        try{Files.write(destination,bytes,java.nio.file.StandardOpenOption.CREATE_NEW);}
        catch(IOException e){throw new CareException("Could not save the attachment. Choose a new file name or a writable folder.",e);}
    }

    private static void verifyImage(byte[] bytes,String name)throws IOException{
        try(var input=new javax.imageio.stream.MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))){
            var candidates=ImageIO.getImageReaders(input);
            if(!candidates.hasNext())throw new CareException("That image could not be recognized.");
            var reader=candidates.next();
            try{
                String expected=name.endsWith(".png")?"png":"jpeg";
                if(!reader.getFormatName().equalsIgnoreCase(expected))throw new CareException("The image format must match the file extension.");
                reader.setInput(input,true,true);
                int width=reader.getWidth(0),height=reader.getHeight(0);
                if(width<1||height<1||width>4096||height>4096||((long)width)*height>12_000_000)
                    throw new CareException("Use an image at most 4,096 pixels per side and 12 megapixels.");
                var image=reader.read(0,reader.getDefaultReadParam());
                if(image==null)throw new CareException("That image could not be decoded.");
            }finally{reader.dispose();}
        }
    }

    private static boolean starts(byte[] bytes,byte[] header){
        if(bytes.length<header.length)return false;
        for(int i=0;i<header.length;i++)if(bytes[i]!=header[i])return false;
        return true;
    }
}
