package hust.chess.server.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DbConfigTest {

    private static Properties props(String... keyValues) {
        Properties p = new Properties();
        for (int i = 0; i < keyValues.length; i += 2) {
            p.setProperty(keyValues[i], keyValues[i + 1]);
        }
        return p;
    }

    @Test
    void defaults() {
        DbConfig c = DbConfig.from(props("db.url", "jdbc:mysql://localhost/chess", "db.user", "chess"));
        assertEquals("", c.password());
        assertEquals(DbConfig.DEFAULT_POOL_SIZE, c.poolSize());
        assertEquals(PasswordHasher.DEFAULT_ITERATIONS, c.hashIterations());
    }

    @Test
    void allKeys() {
        DbConfig c = DbConfig.from(props("db.url", " jdbc:mysql://h:3306/x ", "db.user", "u",
                "db.password", "p w", "db.pool.size", "0", "password.iterations", "20000"));
        assertEquals("jdbc:mysql://h:3306/x", c.url());
        assertEquals("p w", c.password()); // a password is not trimmed
        assertEquals(0, c.poolSize());
        assertEquals(20_000, c.hashIterations());
    }

    @Test
    void badValuesAreRefusedAtStart() {
        assertThrows(IllegalArgumentException.class, () -> DbConfig.from(props("db.user", "u")));
        assertThrows(IllegalArgumentException.class,
                () -> DbConfig.from(props("db.url", "mysql://localhost/chess", "db.user", "u")));
        assertThrows(IllegalArgumentException.class, () -> DbConfig.from(props("db.url", "jdbc:x")));
        assertThrows(IllegalArgumentException.class,
                () -> DbConfig.from(props("db.url", "jdbc:x", "db.user", "u", "db.pool.size", "-1")));
        assertThrows(IllegalArgumentException.class,
                () -> DbConfig.from(props("db.url", "jdbc:x", "db.user", "u", "db.pool.size", "four")));
        assertThrows(IllegalArgumentException.class,
                () -> DbConfig.from(props("db.url", "jdbc:x", "db.user", "u", "password.iterations", "10")));
    }

    @Test
    void toStringHidesThePassword() {
        DbConfig c = DbConfig.from(props("db.url", "jdbc:x", "db.user", "u", "db.password", "topsecret"));
        assertFalse(c.toString().contains("topsecret"));
    }

    @Test
    void loadsAFile(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("db.properties");
        Files.writeString(file, "# comment\ndb.url=jdbc:mysql://localhost:3306/chess\ndb.user=chess\ndb.password=chess123\n");
        DbConfig c = DbConfig.load(file);
        assertEquals("chess", c.user());
        assertEquals("chess123", c.password());
    }
}
