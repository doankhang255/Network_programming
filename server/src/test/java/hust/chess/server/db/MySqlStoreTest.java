package hust.chess.server.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hust.chess.common.protocol.Values.EndReason;
import hust.chess.common.protocol.Values.GameMode;
import hust.chess.common.protocol.Values.GameResult;
import hust.chess.server.auth.IdGenerator;
import hust.chess.server.auth.UserStore.RegisterResult;
import hust.chess.server.game.GameRecord;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/** What only the MySQL stores have to show: data survives a restart, hashes, keys, concurrency. */
@EnabledIfEnvironmentVariable(named = TestDb.ENV, matches = ".+")
class MySqlStoreTest {

    private Database db;
    private MySqlUserStore users;
    private MySqlFriendStore friends;

    @BeforeEach
    void open() {
        db = TestDb.freshDatabase();
        users = new MySqlUserStore(db, new PasswordHasher(TestDb.FAST_ITERATIONS), IdGenerator.of("1001", "1002"));
        friends = new MySqlFriendStore(db);
    }

    @AfterEach
    void close() {
        db.close();
    }

    @Test
    void dataSurvivesARestart() {
        users.register("alice", "secret1");
        users.register("bob", "secret2");
        friends.add("1001", "1002");
        users.updateRatings(Map.of("1001", 1226, "1002", 1174));
        db.close();

        try (Database again = Database.open(TestDb.config())) { // a new server process
            MySqlUserStore u = new MySqlUserStore(again, new PasswordHasher(TestDb.FAST_ITERATIONS));
            assertEquals(1226, u.authenticate("alice", "secret1").orElseThrow().rating());
            assertTrue(new MySqlFriendStore(again).isFriend("1001", "1002"));
        }
    }

    @Test
    void passwordIsStoredHashed() {
        users.register("alice", "secret1");
        String stored = db.withConnection(c -> {
            try (PreparedStatement s = c.prepareStatement("SELECT password_hash FROM users WHERE id = '1001'");
                 ResultSet r = s.executeQuery()) {
                r.next();
                return r.getString(1);
            }
        });
        assertTrue(stored.startsWith("pbkdf2-sha256$"));
        assertFalse(stored.contains("secret1"));
    }

    @Test
    void schemaCanRunAgainWithoutLosingData() {
        users.register("alice", "secret1");
        Schema.create(db);
        Schema.create(db);
        assertTrue(users.findById("1001").isPresent());
    }

    @Test
    void testAccountsAreAddedOnlyToAnEmptyTable() {
        assertTrue(users.addTestAccountsIfEmpty());
        assertFalse(users.addTestAccountsIfEmpty());
        assertEquals(5, users.count());
        assertEquals("1001", users.authenticate("khang", "123456").orElseThrow().id());
        assertEquals("1005", users.ranking().get(0).id()); // binh 1610
    }

    @Test
    void friendWithUnknownIdIsRefusedByTheForeignKey() {
        users.register("alice", "secret1");
        assertThrows(StoreException.class, () -> friends.add("1001", "9999"));
        assertTrue(friends.friendsOf("1001").isEmpty());
    }

    @Test
    void sameUsernameFromManyThreadsAtOnce_exactlyOneWins() throws Exception {
        List<Callable<RegisterResult>> tasks = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
            String name = i % 2 == 0 ? "racer" : "RACER"; // not case-sensitive: the same name
            tasks.add(() -> users.register(name, "secret1").result());
        }
        Map<RegisterResult, Integer> counts = runAll(tasks);
        assertEquals(1, counts.getOrDefault(RegisterResult.OK, 0));
        assertEquals(15, counts.getOrDefault(RegisterResult.USERNAME_TAKEN, 0));
        assertEquals(1, users.count());
    }

    @Test
    void sameGeneratedIdFromManyThreadsAtOnce_everyoneGetsAnId() throws Exception {
        MySqlUserStore clashing = new MySqlUserStore(db, new PasswordHasher(TestDb.FAST_ITERATIONS),
                IdGenerator.of("RACE", "RACE", "RACE", "RACE", "RACE", "RACE", "RACE", "RACE"));
        List<Callable<RegisterResult>> tasks = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            String name = "racer" + i;
            tasks.add(() -> clashing.register(name, "secret1").result());
        }
        Map<RegisterResult, Integer> counts = runAll(tasks);
        assertEquals(8, counts.getOrDefault(RegisterResult.OK, 0));
        assertEquals(8, clashing.count());
    }

    @Test
    void movesAreDurableBeforeGameOverAndRepeatedRoomsStaySeparate() {
        users.register("alice", "secret1");
        users.register("bob", "secret2");
        var first = java.util.UUID.randomUUID();
        var second = java.util.UUID.randomUUID();
        var rules = new hust.chess.server.game.ChesslibRules();
        String fen = rules.play("e2e4").orElseThrow().fen();
        var move = new hust.chess.server.auth.UserStore.MoveRecord(first, 1, "1001-1002", "1001",
                "e2e4", fen, 600000, 600000);
        users.saveMove(move);
        assertThrows(StoreException.class, () -> users.saveMove(move));
        users.saveMove(new hust.chess.server.auth.UserStore.MoveRecord(second, 1, "1001-1002",
                "1001", "e2e4", fen, 600000, 600000));
        try (Database again = Database.open(TestDb.config())) {
            assertEquals(2, countMoves(again, "game_id IS NULL"));
            GameRecord game = new GameRecord("1001-1002", "1001", "1002", GameMode.RANDOM,
                    GameResult.WHITE_WIN, EndReason.RESIGN, 0, 0, 1200, 1200, 1000, 2000);
            users.saveGame(game, first);
            assertEquals(1, countMoves(again, "game_id IS NULL"));
            users.saveGame(game, second);
            assertEquals(2, countMoves(again, "game_id IS NOT NULL AND ply=1 AND uci='e2e4'"));
        }
    }

    private int countMoves(Database database, String condition) {
        return database.withConnection(c -> {
            try (var s = c.createStatement();
                 var rows = s.executeQuery("SELECT COUNT(*) FROM game_moves WHERE " + condition)) {
                rows.next();
                return rows.getInt(1);
            }
        });
    }

    @Test
    void gameAndRatingsAreSavedTogether() {
        users.register("alice", "secret1");
        users.register("bob", "secret2");
        users.saveGame(new GameRecord("1001-1002", "1001", "1002", GameMode.RANKED, GameResult.DRAW,
                EndReason.AGREED, 10, -10, 1210, 1190, 1_000, 2_000));
        assertEquals(1, users.gameCount());
        assertEquals(1210, users.findById("1001").orElseThrow().rating());
    }

    @Test
    void gameWithUnknownPlayerSavesNothing() {
        users.register("alice", "secret1");
        assertThrows(StoreException.class, () -> users.saveGame(new GameRecord("1001-9999", "1001", "9999",
                GameMode.RANKED, GameResult.WHITE_WIN, EndReason.RESIGN, 16, -16, 1216, 1184, 1_000, 2_000)));
        assertEquals(0, users.gameCount());
        assertEquals(1200, users.findById("1001").orElseThrow().rating());
    }

    /** Many rooms finishing RANKED games at the same moment (each on its own thread). */
    @Test
    void manyGamesEndAtOnce() throws Exception {
        int pairs = 20;
        for (int i = 0; i < pairs * 2; i++) {
            users.add("p" + i, "123456", String.format("P%03d", i), 1200);
        }
        List<Callable<RegisterResult>> tasks = new ArrayList<>();
        for (int i = 0; i < pairs; i++) {
            String white = String.format("P%03d", 2 * i);
            String black = String.format("P%03d", 2 * i + 1);
            tasks.add(() -> {
                users.updateRatings(Map.of(white, 1216, black, 1184));
                return RegisterResult.OK;
            });
        }
        runAll(tasks);
        int sum = users.ranking().stream().mapToInt(a -> a.rating()).sum();
        assertEquals(pairs * 2 * 1200, sum); // Elo keeps the total
        assertEquals(1216, users.findById("P000").orElseThrow().rating());
        assertEquals(1184, users.findById("P039").orElseThrow().rating());
    }

    private static Map<RegisterResult, Integer> runAll(List<Callable<RegisterResult>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        try {
            Map<RegisterResult, Integer> counts = new HashMap<>();
            for (Future<RegisterResult> f : pool.invokeAll(tasks)) {
                counts.merge(f.get(30, TimeUnit.SECONDS), 1, Integer::sum);
            }
            return counts;
        } finally {
            pool.shutdown();
        }
    }
}
