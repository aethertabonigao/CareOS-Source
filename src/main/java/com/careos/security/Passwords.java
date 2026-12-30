package com.careos.security;
import com.careos.exception.CareException;
import java.security.*;
import java.util.*;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public final class Passwords {
    private static final int ITERATIONS = 600_000;
    private Passwords() { }
    public static void validateNew(char[] password){
        if(password==null||password.length<12||password.length>128||java.nio.CharBuffer.wrap(password).chars().allMatch(Character::isWhitespace))
            throw new CareException("Use a password with 12 to 128 characters.");
    }
    public static String hash(char[] password) {
        byte[] salt = new byte[16]; new SecureRandom().nextBytes(salt);
        return ITERATIONS + ":" + Base64.getEncoder().encodeToString(salt) + ":" + Base64.getEncoder().encodeToString(derive(password, salt, ITERATIONS));
    }
    public static boolean verify(char[] password, String encoded) {
        try {
            String[] fields = encoded.split(":");
            return MessageDigest.isEqual(Base64.getDecoder().decode(fields[2]), derive(password, Base64.getDecoder().decode(fields[1]), Integer.parseInt(fields[0])));
        } catch (RuntimeException e) { return false; }
    }
    private static byte[] derive(char[] password, byte[] salt, int iterations) {
        PBEKeySpec spec = new PBEKeySpec(password, salt, iterations, 256);
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(); }
        catch (GeneralSecurityException e) { throw new IllegalStateException("Password hashing unavailable", e); }
        finally { spec.clearPassword(); }
    }
}
