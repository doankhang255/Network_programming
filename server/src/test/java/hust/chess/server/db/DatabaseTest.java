package hust.chess.server.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/** The connection pool against a real MySQL. */
@EnabledIfEnvironmentVariable(named = TestDb.ENV, matches = ".+")
class DatabaseTest {

    private Database db;

    @BeforeEach
    void open() {
        db = TestDb.freshDatabase(TestDb.config().withPoolSize(2));
    }

    @AfterEach
    void close() {
        db.close();
    }

    private static int one(Connection c) throws SQLException {
        try (Statement s = c.createStatement(); ResultSet r = s.executeQuery("SELECT 1")) {
            r.next();
            return r.getInt(1);
        }
    }

    @Test
    void connectionsAreReused() {
        int before = db.connectionsOpened();
        for (int i = 0; i < 200; i++) {
            assertEquals(1, db.withConnection(DatabaseTest::one));
        }
        assertTrue(db.connectionsOpened() - before <= 2, "opened " + (db.connectionsOpened() - before));
    }

    @Test
    void noPoolOpensAConnectionEveryTime() {
        try (Database noPool = Database.open(TestDb.config().withPoolSize(0))) {
            int before = noPool.connectionsOpened();
            for (int i = 0; i < 5; i++) {
                noPool.withConnection(DatabaseTest::one);
            }
            assertEquals(5, noPool.connectionsOpened() - before);
        }
    }

    @Test
    void transactionRollsBackWhenTheWorkThrows() {
        MySqlUserStore users = new MySqlUserStore(db, new PasswordHasher(TestDb.FAST_ITERATIONS));
        users.add("alice", "secret1", "1001", 1200);
        assertThrows(IllegalStateException.class, () -> db.inTransaction(c -> {
            try (PreparedStatement s = c.prepareStatement("UPDATE users SET rating = 9999 WHERE id = '1001'")) {
                s.executeUpdate();
            }
            throw new IllegalStateException("fails after the update");
        }));
        assertEquals(1200, users.findById("1001").orElseThrow().rating());
    }

    @Test
    void sqlErrorBecomesStoreExceptionAndThePoolStillWorks() {
        StoreException e = assertThrows(StoreException.class,
                () -> db.withConnection(c -> c.createStatement().executeQuery("SELECT * FROM no_such_table")));
        assertTrue(e.getMessage().contains("SQL error"));
        assertEquals(1, db.withConnection(DatabaseTest::one));
    }

    /** MySQL restarted or closed idle connections (wait_timeout): the next call must still work. */
    @Test
    void deadConnectionsAreReplaced() throws SQLException {
        db.withConnection(DatabaseTest::one); // one connection is now idle in the pool
        int before = db.connectionsOpened();
        killOtherConnectionsOfTheTestUser();
        assertEquals(1, db.withConnection(DatabaseTest::one));
        assertEquals(before + 1, db.connectionsOpened());
    }

    @Test
    void waitsForAFreeConnectionThenGivesUp() throws Exception {
        try (Database small = Database.open(TestDb.config().withPoolSize(1), Duration.ofMillis(300))) {
            CountDownLatch holding = new CountDownLatch(1);
            CountDownLatch release = new CountDownLatch(1);
            ExecutorService pool = Executors.newSingleThreadExecutor();
            Future<?> holder = pool.submit(() -> small.withConnection(c -> {
                holding.countDown();
                try {
                    release.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return null;
            }));
            assertTrue(holding.await(5, TimeUnit.SECONDS));
            long start = System.nanoTime();
            StoreException e = assertThrows(StoreException.class, () -> small.withConnection(DatabaseTest::one));
            long waitedMs = (System.nanoTime() - start) / 1_000_000;
            assertTrue(e.getMessage().contains("no free database connection"));
            assertTrue(waitedMs >= 250, "waited " + waitedMs + " ms");
            release.countDown();
            holder.get(5, TimeUnit.SECONDS);
            assertEquals(1, small.withConnection(DatabaseTest::one)); // free again
            pool.shutdown();
        }
    }

    @Test
    void manyThreadsShareASmallPool() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(16);
        List<Future<Integer>> results = new ArrayList<>();
        for (int i = 0; i < 400; i++) {
            results.add(pool.submit(() -> db.withConnection(DatabaseTest::one)));
        }
        for (Future<Integer> f : results) {
            assertEquals(1, f.get(30, TimeUnit.SECONDS));
        }
        pool.shutdown();
        assertTrue(db.connectionsOpened() <= 3); // 2 + the one from freshDatabase's reset
    }

    @Test
    void cannotConnectFailsFastAtStart() {
        DbConfig wrongPort = new DbConfig("jdbc:mariadb://127.0.0.1:1/chess", "chess", "x", 1, TestDb.FAST_ITERATIONS);
        DbConfig real = TestDb.config();
        DbConfig wrongPassword = new DbConfig(real.url(), real.user(), real.password() + "-wrong", 1, TestDb.FAST_ITERATIONS);
        assertTrue(assertThrows(StoreException.class, () -> Database.open(fixScheme(wrongPort, real)))
                .getMessage().contains("cannot connect"));
        assertTrue(assertThrows(StoreException.class, () -> Database.open(wrongPassword))
                .getMessage().contains("cannot connect"));
    }

    @Test
    void closedDatabaseRefusesWork() {
        db.close();
        assertThrows(StoreException.class, () -> db.withConnection(DatabaseTest::one));
    }

    /** Keeps the driver of the test config (jdbc:mysql or jdbc:mariadb), changes host/port. */
    private static DbConfig fixScheme(DbConfig wrong, DbConfig real) {
        String scheme = real.url().substring(0, real.url().indexOf("//"));
        String rest = wrong.url().substring(wrong.url().indexOf("//"));
        return new DbConfig(scheme + rest, wrong.user(), wrong.password(), 1, TestDb.FAST_ITERATIONS);
    }

    private static void killOtherConnectionsOfTheTestUser() throws SQLException {
        DbConfig c = TestDb.config();
        try (Connection admin = DriverManager.getConnection(c.url(), c.user(), c.password());
             Statement s = admin.createStatement()) {
            List<Long> ids = new ArrayList<>();
            try (ResultSet r = s.executeQuery("SELECT ID FROM information_schema.PROCESSLIST "
                    + "WHERE USER = CURRENT_USER() OR USER = SUBSTRING_INDEX(CURRENT_USER(), '@', 1)")) {
                while (r.next()) {
                    ids.add(r.getLong(1));
                }
            }
            try (ResultSet r = s.executeQuery("SELECT CONNECTION_ID()")) {
                r.next();
                ids.remove(r.getLong(1));
            }
            assertTrue(!ids.isEmpty(), "no pooled connection found to kill");
            for (long id : ids) {
                s.execute("KILL " + id);
            }
        }
    }
}
