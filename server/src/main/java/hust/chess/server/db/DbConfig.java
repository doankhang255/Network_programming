package hust.chess.server.db;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Settings read from a properties file (see {@code db.properties.example}):
 * <pre>
 * db.url=jdbc:mysql://localhost:3306/chess
 * db.user=chess
 * db.password=...
 * db.pool.size=4            (0 = open a new connection for every call, no pool)
 * password.iterations=...   (PBKDF2 iterations for new passwords)
 * </pre>
 */
public record DbConfig(String url, String user, String password, int poolSize, int hashIterations) {

    public static final int DEFAULT_POOL_SIZE = 4;

    public DbConfig {
        if (url == null || !url.startsWith("jdbc:")) {
            throw new IllegalArgumentException("db.url must start with jdbc:, got " + url);
        }
        if (user == null || user.isBlank()) {
            throw new IllegalArgumentException("db.user is missing");
        }
        if (password == null) {
            password = "";
        }
        if (poolSize < 0) {
            throw new IllegalArgumentException("db.pool.size must be >= 0, got " + poolSize);
        }
        if (hashIterations < PasswordHasher.MIN_ITERATIONS) {
            throw new IllegalArgumentException("password.iterations must be >= " + PasswordHasher.MIN_ITERATIONS
                    + ", got " + hashIterations);
        }
    }

    public static DbConfig load(Path file) throws IOException {
        Properties p = new Properties();
        try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            p.load(in);
        }
        return from(p);
    }

    public static DbConfig from(Properties p) {
        return new DbConfig(
                trimmed(p, "db.url"),
                trimmed(p, "db.user"),
                p.getProperty("db.password", ""),
                integer(p, "db.pool.size", DEFAULT_POOL_SIZE),
                integer(p, "password.iterations", PasswordHasher.DEFAULT_ITERATIONS));
    }

    /** The same settings with another pool size (benchmarks). */
    public DbConfig withPoolSize(int size) {
        return new DbConfig(url, user, password, size, hashIterations);
    }

    /** The same settings with another iteration count (tests use a small one to run fast). */
    public DbConfig withHashIterations(int iterations) {
        return new DbConfig(url, user, password, poolSize, iterations);
    }

    @Override
    public String toString() { // never print the password
        return "DbConfig[url=" + url + ", user=" + user + ", poolSize=" + poolSize
                + ", hashIterations=" + hashIterations + "]";
    }

    private static String trimmed(Properties p, String key) {
        String value = p.getProperty(key);
        return value == null ? null : value.trim();
    }

    private static int integer(Properties p, String key, int fallback) {
        String value = trimmed(p, key);
        if (value == null || value.isEmpty()) {
            return fallback;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(key + " must be a number, got " + value);
        }
    }
}
