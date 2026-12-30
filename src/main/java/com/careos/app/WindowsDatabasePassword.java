package com.careos.app;

import com.sun.jna.platform.win32.Crypt32Util;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;

final class WindowsDatabasePassword {
    private static final HexFormat HEX=HexFormat.of();
    private final Path encryptedFile;

    WindowsDatabasePassword(Path directory,String database,String user){
        try{
            byte[] identity=(database+"|"+user).getBytes(StandardCharsets.UTF_8);
            String name=HEX.withUpperCase().formatHex(MessageDigest.getInstance("SHA-256").digest(identity));
            encryptedFile=directory.resolve("CareOS").resolve("Credentials").resolve(name+".dpapi");
        }catch(NoSuchAlgorithmException unavailable){
            throw new IllegalStateException(unavailable);
        }
    }

    boolean exists(){return Files.isRegularFile(encryptedFile);}

    char[] read()throws IOException{
        byte[] clear=Crypt32Util.cryptUnprotectData(HEX.parseHex(Files.readString(encryptedFile).strip()));
        try{
            if(clear.length%2!=0)throw new IOException("The saved database password is invalid.");
            char[] password=new char[clear.length/2];
            ByteBuffer.wrap(clear).order(ByteOrder.LITTLE_ENDIAN).asCharBuffer().get(password);
            return password;
        }finally{Arrays.fill(clear,(byte)0);}
    }

    void save(char[] password)throws IOException{
        byte[] clear=new byte[password.length*2];
        try{
            ByteBuffer.wrap(clear).order(ByteOrder.LITTLE_ENDIAN).asCharBuffer().put(password);
            String protectedValue=HEX.formatHex(Crypt32Util.cryptProtectData(clear));
            Path directory=Files.createDirectories(encryptedFile.getParent());
            Path temporary=Files.createTempFile(directory,"careos-",".tmp");
            try{
                Files.writeString(temporary,protectedValue,StandardCharsets.US_ASCII);
                try{Files.move(temporary,encryptedFile,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
                catch(AtomicMoveNotSupportedException unsupported){
                    Files.move(temporary,encryptedFile,StandardCopyOption.REPLACE_EXISTING);
                }
            }finally{Files.deleteIfExists(temporary);}
        }finally{Arrays.fill(clear,(byte)0);}
    }
}
