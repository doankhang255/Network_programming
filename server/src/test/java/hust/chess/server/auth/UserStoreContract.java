package hust.chess.server.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hust.chess.common.protocol.Values.EndReason;
import hust.chess.common.protocol.Values.GameMode;
import hust.chess.common.protocol.Values.GameResult;
import hust.chess.server.auth.UserStore.RegisterResult;
import hust.chess.server.auth.UserStore.Registration;
import hust.chess.server.game.GameRecord;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * What every {@link UserStore} must do, written once and run on each implementation
 * (in memory: {@code InMemoryUserStoreTest}; MySQL: {@code MySqlUserStoreTest}).
 * Each test gets an empty store from {@link #emptyStore()}.
 */
public abstract class UserStoreContract {

    /** A new, empty store whose new accounts get their ids from {@code ids}. */
    protected abstract UserStore emptyStore(IdGenerator ids);

    /** A new, empty store with random ids. */
    protected UserStore emptyStore() {
        return emptyStore(IdGenerator.random());
    }

    /** Adds an account directly with a chosen id and rating. */
    protected abstract void add(UserStore store, String username, String password, String id, int rating);

    /** Lets time pass so that "reached this rating earlier" is clear (a DATETIME(3) column needs > 1 ms). */
    protected void tick() {
    }

    private static List<String> ids(List<UserAccount> accounts) {
        return accounts.stream().map(UserAccount::id).toList();
    }

    @Test
    void registerGivesTheGeneratedIdThenLogIn() {
        UserStore s = emptyStore(IdGenerator.of("1001"));
        assertEquals(Registration.ok("1001"), s.register("alice", "secret1"));
        UserAccount a = s.authenticate("alice", "secret1").orElseThrow();
        assertEquals(new UserAccount("1001", "alice", 1200), a);
    }

    @Test
    void randomIdIsFourUpperCaseLettersOrDigits() {
        UserStore s = emptyStore();
        String id = s.register("alice", "secret1").id();
        assertTrue(id.matches("[A-Z0-9]{4}"), id);
        assertEquals("alice", s.findById(id).orElseThrow().username());
    }

    @Test
    void takenIdIsGeneratedAgain() {
        UserStore s = emptyStore(IdGenerator.of("1001", "1001", "1002"));
        assertEquals("1001", s.register("alice", "secret1").id());
        assertEquals("1002", s.register("bob", "secret2").id());
        assertEquals("alice", s.findById("1001").orElseThrow().username());
    }

    @Test
    void usernameTaken() {
        UserStore s = emptyStore(IdGenerator.of("1001", "1002"));
        s.register("alice", "secret1");
        assertEquals(RegisterResult.USERNAME_TAKEN, s.register("alice", "other1").result());
        assertTrue(s.findById("1002").isEmpty());
    }

    @Test
    void usernameIsNotCaseSensitive() { // A1, A2: Alice = alice; the name is shown as typed at REGISTER
        UserStore s = emptyStore(IdGenerator.of("1001", "1002"));
        s.register("alice", "secret1");
        assertEquals(RegisterResult.USERNAME_TAKEN, s.register("Alice", "abc123").result());
        assertEquals(RegisterResult.USERNAME_TAKEN, s.register("ALICE", "abc123").result());
        assertEquals(new UserAccount("1001", "alice", 1200), s.authenticate("ALICE", "secret1").orElseThrow());
        assertTrue(s.authenticate("alice", "SECRET1").isEmpty()); // the password is case-sensitive
    }

    @Test
    void nameKeepsTheCaseTypedAtRegister() {
        UserStore s = emptyStore(IdGenerator.of("1001"));
        s.register("BoB_7", "secret2");
        assertEquals("BoB_7", s.authenticate("bob_7", "secret2").orElseThrow().username());
    }

    @Test
    void wrongPasswordOrUnknownUser() {
        UserStore s = emptyStore();
        s.register("alice", "secret1");
        assertTrue(s.authenticate("alice", "secret2").isEmpty());
        assertTrue(s.authenticate("nobody", "secret1").isEmpty());
    }

    @Test
    void findByIdIgnoresCase() {
        UserStore s = emptyStore();
        add(s, "carol", "secret3", "K7X2", 1500);
        assertEquals("carol", s.findById("k7x2").orElseThrow().username());
        assertTrue(s.findById("9999").isEmpty());
    }

    @Test
    void rankingHighestFirst() {
        UserStore s = emptyStore();
        add(s, "lan", "123456", "1003", 1200);
        tick();
        add(s, "binh", "123456", "1005", 1610);
        tick();
        add(s, "khang", "123456", "1001", 1500);
        assertEquals(List.of("1005", "1001", "1003"), ids(s.ranking()));
    }

    @Test
    void equalRatingWhoeverReachedItEarlierFirst() {
        UserStore s = emptyStore();
        add(s, "first", "123456", "A001", 1300);
        tick();
        add(s, "second", "123456", "A002", 1300);
        assertEquals(List.of("A001", "A002"), ids(s.ranking()));

        tick();
        s.updateRatings(Map.of("A001", 1310)); // A001 leaves 1300...
        tick();
        s.updateRatings(Map.of("A001", 1300)); // ...and comes back later than A002
        assertEquals(List.of("A002", "A001"), ids(s.ranking()));
    }

    @Test
    void updateRatingsSavesBothPlayers() {
        UserStore s = emptyStore();
        add(s, "alice", "secret1", "1001", 1200);
        add(s, "bob", "secret2", "1002", 1450);
        s.updateRatings(Map.of("1001", 1226, "1002", 1424));
        assertEquals(1226, s.findById("1001").orElseThrow().rating());
        assertEquals(1424, s.authenticate("bob", "secret2").orElseThrow().rating());
    }

    @Test
    void updateRatingsIgnoresUnknownIdsAndEmptyMaps() {
        UserStore s = emptyStore();
        add(s, "alice", "secret1", "1001", 1200);
        s.updateRatings(Map.of());
        s.updateRatings(Map.of("9999", 2000, "1001", 1210));
        assertEquals(1210, s.findById("1001").orElseThrow().rating());
        assertTrue(s.findById("9999").isEmpty());
    }

    @Test
    void newAccountAppearsInTheRanking() {
        UserStore s = emptyStore();
        add(s, "binh", "123456", "1005", 1610);
        String id = s.register("alice", "secret1").id();
        assertEquals(List.of("1005", id), ids(s.ranking()));
        assertEquals(1200, s.ranking().get(1).rating());
    }

    @Test
    void saveRankedGameUpdatesBothRatings() {
        UserStore s = emptyStore();
        add(s, "alice", "secret1", "1001", 1200);
        add(s, "bob", "secret2", "1002", 1450);
        s.saveGame(new GameRecord("1001-1002", "1001", "1002", GameMode.RANKED, GameResult.WHITE_WIN,
                EndReason.RESIGN, 26, -26, 1226, 1424, 1_000, 2_000));
        assertEquals(1226, s.findById("1001").orElseThrow().rating());
        assertEquals(1424, s.findById("1002").orElseThrow().rating());
    }

    @Test
    void saveUnrankedGameKeepsRatings() {
        UserStore s = emptyStore();
        add(s, "alice", "secret1", "1001", 1200);
        add(s, "bob", "secret2", "1002", 1450);
        s.saveGame(new GameRecord("1001-1002", "1001", "1002", GameMode.INVITE, GameResult.WHITE_WIN,
                EndReason.RESIGN, 0, 0, 1200, 1450, 1_000, 2_000));
        assertEquals(1200, s.findById("1001").orElseThrow().rating());
        assertEquals(1450, s.findById("1002").orElseThrow().rating());
    }

    @Test
    void leaderboardIsTheTopOfTheRankingAndTheRankOfThePlayer() {
        UserStore s = emptyStore();
        java.util.Random random = new java.util.Random(7);
        for (int i = 0; i < 60; i++) {
            add(s, "p" + i, "123456", String.format("L%03d", i), 1000 + random.nextInt(8) * 50); // many equal ratings
            if (i % 7 == 0) {
                tick();
            }
        }
        tick();
        s.updateRatings(Map.of("L005", 1350, "L006", 1100)); // reached later than the others with that rating
        List<UserAccount> ranking = s.ranking();
        for (String id : new String[] {"L000", "L005", "L006", "L033", "L059"}) {
            UserStore.Leaderboard board = s.leaderboard(id, 20);
            assertEquals(ranking.subList(0, 20), board.top(), id);
            assertEquals(ids(ranking).indexOf(id) + 1, board.myRank(), id);
        }
        assertEquals(0, s.leaderboard("ZZZZ", 20).myRank(), "unknown id");
        assertEquals(3, s.leaderboard("L000", 3).top().size());
    }

    @Test
    void emptyStore_emptyRanking() {
        assertTrue(emptyStore().ranking().isEmpty());
    }
}
