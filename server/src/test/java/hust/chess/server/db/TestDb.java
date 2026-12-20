package hust.chess.server.db;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.Statement;

/**
 * The test database, given by the environment variable {@code CHESS_TEST_DB} = path of a
 * db.properties file. Tests that need MySQL carry
 * {@code @EnabledIfEnvironmentVariable(named = "CHESS_TEST_DB", matches = ".+")}, so without it
 * {@code mvn package} still passes on a machine with no MySQL. USE A SEPARATE DATABASE (e.g. chess_test):
 * every test drops and recreates the tables.
 */
public final class TestDb {

    public static final String ENV = "CHESS_TEST_DB";
    /** Fast hashing in tests; the benchmark measures the real cost. */
    public static final int FAST_ITERATIONS = PasswordHasher.MIN_ITERATIONS;

    private TestDb() {
    }

    public static DbConfig config() {
        String file = System.getenv(ENV);
        if (file == null || file.isBlank()) {
            throw new IllegalStateException(ENV + " is not set");
        }
        try {
            return DbConfig.load(Path.of(file)).withHashIterations(FAST_ITERATIONS);
        } catch (IOException e) {
            throw new IllegalStateException("cannot read " + file, e);
        }
    }

    /** A pool on empty tables. */
    public static Database freshDatabase() {
        return freshDatabase(config());
    }

    public static Database freshDatabase(DbConfig config) {
        if (!config.url().split("[?]", 2)[0].endsWith("/chess_test")) {
            throw new IllegalArgumentException("Destructive tests require chess_test");
        }
        Database db = Database.open(config);
        reset(db);
        return db;
    }

    public static void reset(Database db) {
        db.withConnection(c -> {
            try (Statement s = c.createStatement()) {
                s.execute("DROP TABLE IF EXISTS game_moves");
                s.execute("DROP TABLE IF EXISTS games");
                s.execute("DROP TABLE IF EXISTS friends");
                s.execute("DROP TABLE IF EXISTS users");
            }
            return null;
        });
        Schema.create(db);
    }
}
