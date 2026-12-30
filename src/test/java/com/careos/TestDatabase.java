package com.careos;

import com.careos.database.Database;
import java.nio.file.Path;
import java.sql.DriverManager;

final class TestDatabase extends Database {
    TestDatabase(Path file) {
        super(()->{
            var connection=DriverManager.getConnection("jdbc:sqlite:"+file.toAbsolutePath());
            try(var statement=connection.createStatement()){
                statement.execute("PRAGMA foreign_keys=ON");
                statement.execute("PRAGMA busy_timeout=5000");
                return connection;
            }catch(java.sql.SQLException failure){
                connection.close();
                throw failure;
            }
        },false);
    }
}
