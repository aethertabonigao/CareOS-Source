package com.careos.app;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

@EnabledOnOs(OS.WINDOWS)
class WindowsDatabasePasswordTest {
    @TempDir Path directory;

    @Test void startupUsesTheRememberedAnimationPreference(){
        var workspace=new LocalWorkspace(directory,null,directory);
        assertFalse(workspace.reducedMotion());
        workspace.rememberReducedMotion(true);
        assertTrue(new LocalWorkspace(directory,null,directory).reducedMotion());
        workspace.rememberReducedMotion(false);
        assertFalse(new LocalWorkspace(directory,null,directory).reducedMotion());
    }

    @Test void encryptedPasswordCanBeReadAndReplaced(){
        assertDoesNotThrow(()->{
            var saved=new WindowsDatabasePassword(directory,"jdbc:postgresql://example.test/database","fixture");
            assertFalse(saved.exists());
            char[] initial="Fictional%} > pass \u00f1".toCharArray();
            saved.save(initial);
            assertArrayEquals(initial,saved.read());
            char[] replacement="Different demo pass".toCharArray();
            saved.save(replacement);
            assertArrayEquals(replacement,saved.read());
            try(var files=Files.list(directory.resolve("CareOS/Credentials"))){
                var protectedFiles=files.toList();
                assertEquals(1,protectedFiles.size());
                assertTrue(Files.readString(protectedFiles.getFirst()).matches("[0-9a-f]+"));
            }
        });
    }
}
