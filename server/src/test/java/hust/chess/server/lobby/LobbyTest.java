package hust.chess.server.lobby;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hust.chess.server.FakeSink;
import hust.chess.server.TestWorld;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** B1 (who gets ONLINE_LIST and what is in it), B2, B3, E1 of the message list (28/11). */
class LobbyTest {

    private TestWorld world;

    @BeforeEach
    void setUp() {
        world = new TestWorld().withExampleAccounts();
    }

    @Test
    void loginSendsTheNewListToEverybody() { // A2, B1 (1) and (2)
        FakeSink bob = world.login("bob", "secret2");
        FakeSink alice = world.connect();
        world.send(alice, "LOGIN|alice|secret1");
        assertEquals(List.of("LOGIN_OK|1200|1001", "ONLINE_LIST|1|1002:bob:1450:IDLE:N"), alice.lines());
        assertEquals(List.of("ONLINE_LIST|1|1001:alice:1200:IDLE:N"), bob.lines());
    }

    @Test
    void firstPlayerOnlineGetsAnEmptyList() {
        FakeSink alice = world.connect();
        world.send(alice, "LOGIN|alice|secret1");
        assertEquals(List.of("LOGIN_OK|1200|1001", "ONLINE_LIST|0"), alice.lines());
    }

    @Test
    void onlineListHasEverybodyButMeFriendsFirstThenByName() {
        FakeSink alice = world.login("alice", "secret1");
        world.login("bob", "secret2");
        FakeSink carol = world.login("carol", "secret3");
        world.send(alice, "ADD_FRIEND|K7X2");
        world.send(carol, "ACCEPT_FRIEND|1001");
        world.send(alice, "ADD_FRIEND|5001"); // not an account: refused, nothing changes
        alice.clear();
        world.login("dung", "secret4");
        assertEquals(List.of("ONLINE_LIST|3|K7X2:carol:1500:IDLE:Y|1002:bob:1450:IDLE:N|2001:dung:1480:IDLE:N"),
                alice.lines());
    }

    @Test
        void friendshipNeedsAcceptanceAndNotifiesBoth() {
        FakeSink alice = world.login("alice", "secret1");
        FakeSink bob = world.login("bob", "secret2");
        TestWorld.clearAll(alice, bob);

        world.send(alice, "ADD_FRIEND|1002");
        assertEquals(List.of("FRIEND_SENT|1002"), alice.lines());
        assertEquals(List.of("FRIEND_REQUEST|1001|alice"), bob.lines());
        TestWorld.clearAll(alice, bob);
        world.send(bob, "ACCEPT_FRIEND|1001");
        assertEquals(List.of("ADD_FRIEND_OK|1002|bob", "ONLINE_LIST|1|1002:bob:1450:IDLE:Y"), alice.lines());
        assertEquals(List.of("ADD_FRIEND_OK|1001|alice", "ONLINE_LIST|1|1001:alice:1200:IDLE:Y"), bob.lines());

        alice.clear();
        world.send(alice, "ADD_FRIEND|k7x2"); // offline, lower case
        assertEquals(List.of("FRIEND_SENT|K7X2"), alice.lines());
    }

    @Test
    void addFriendFailures() {
        FakeSink alice = world.login("alice", "secret1");
        world.send(alice, "ADD_FRIEND|9999");
        assertEquals("ADD_FRIEND_FAIL|USER_NOT_FOUND", alice.last());
        world.send(alice, "ADD_FRIEND|1001");
        assertEquals("ADD_FRIEND_FAIL|SELF_TARGET", alice.last());
        world.send(alice, "ADD_FRIEND|1002");
        FakeSink bob = world.login("bob", "secret2");
        world.send(bob, "ACCEPT_FRIEND|1001");
        world.send(alice, "ADD_FRIEND|1002");
        assertEquals("ADD_FRIEND_FAIL|ALREADY_FRIEND", alice.last());
    }

    @Test
        void pendingDoesNotGrantFriendship() {
        FakeSink alice = world.login("alice", "secret1");
        FakeSink bob = world.login("bob", "secret2");
        world.send(alice, "ADD_FRIEND|1002");
        TestWorld.clearAll(alice, bob);
        world.send(bob, "FIND_MATCH|RANKED");
        assertEquals(List.of("ONLINE_LIST|1|1002:bob:1450:SEARCHING:N"), alice.lines());
        assertEquals(List.of("FIND_MATCH_OK|RANKED", "ONLINE_LIST|1|1001:alice:1200:IDLE:N"), bob.lines(),
                "bob did not add alice");
    }

    @Test
    void statusChangeGoesToEverybodyOnline() {
        FakeSink alice = world.login("alice", "secret1");
        FakeSink bob = world.login("bob", "secret2");
        FakeSink carol = world.login("carol", "secret3");
        world.send(alice, "ADD_FRIEND|K7X2");
        world.send(carol, "ACCEPT_FRIEND|1001");
        TestWorld.clearAll(alice, bob, carol);

        world.send(carol, "FIND_MATCH|RANKED");
        assertEquals(List.of("ONLINE_LIST|2|K7X2:carol:1500:SEARCHING:Y|1002:bob:1450:IDLE:N"), alice.lines());
        assertEquals(List.of("ONLINE_LIST|2|1001:alice:1200:IDLE:N|K7X2:carol:1500:SEARCHING:N"), bob.lines());

        TestWorld.clearAll(alice, bob, carol);
        world.send(carol, "CANCEL_MATCH");
        assertEquals("CANCEL_MATCH_OK", carol.lines().get(0));
        assertEquals(List.of("ONLINE_LIST|2|K7X2:carol:1500:IDLE:Y|1002:bob:1450:IDLE:N"), alice.lines());
    }

    @Test
    void logoutHasNoAnswerAndEverybodyGetsTheNewTotal() {
        FakeSink alice = world.login("alice", "secret1");
        FakeSink bob = world.login("bob", "secret2");
        world.send(bob, "ADD_FRIEND|1001");
        TestWorld.clearAll(alice, bob);

        world.send(alice, "LOGOUT");

        assertTrue(alice.isClosed());
        assertEquals(List.of(), alice.lines());
        assertEquals(List.of("ONLINE_LIST|0"), bob.lines());
        assertEquals(1, world.lobby.onlineCount());
    }

    @Test
    void lostConnectionIsLikeLogoutAndFreesTheAccount() {
        FakeSink alice = world.login("alice", "secret1");
        FakeSink bob = world.login("bob", "secret2");
        bob.clear();
        world.disconnect(alice);
        assertEquals(List.of("ONLINE_LIST|0"), bob.lines());
        FakeSink again = world.connect();
        world.send(again, "LOGIN|alice|secret1");
        assertEquals("LOGIN_OK|1200|1001", again.lines().get(0));
    }

    @Test
    void testAccountsFollowTheProtocolRules() {
        for (var account : hust.chess.server.auth.InMemoryUserStore.withTestAccounts().ranking()) {
            assertTrue(hust.chess.common.protocol.Protocol.isValidUsername(account.username()), account.username());
            assertTrue(hust.chess.common.protocol.Protocol.isValidId(account.id()), account.id());
        }
    }

    @Test
    void leaderboardOfTheTestGuide() { // test guide B7: lan and alice both 1200, lan reached it first
        hust.chess.server.auth.InMemoryUserStore store = hust.chess.server.auth.InMemoryUserStore.withTestAccounts();
        TestWorld guide = new TestWorld(store);
        FakeSink alice = guide.connect();
        guide.send(alice, "REGISTER|alice|secret1");
        String id = alice.last().substring("REGISTER_OK|".length());
        guide.send(alice, "LOGIN|alice|secret1");
        guide.send(alice, "LEADERBOARD");
        assertEquals("LEADERBOARD|6|6|1:1005:binh:1610|2:1001:khang:1500|3:1002:minh:1450|4:1004:anh:1320"
                + "|5:1003:lan:1200|6:" + id + ":alice:1200", alice.last());
    }

    @Test
    void leaderboardTop20AndMyRank() {
        for (int i = 0; i < 25; i++) {
            world.users.add("p" + i + "x", "123456", String.format("P%03d", i), 2000 - i);
        }
        FakeSink alice = world.login("alice", "secret1"); // 1200: rank 29 of 29
        world.send(alice, "LEADERBOARD");
        String line = alice.last();
        String[] fields = line.split("\\|");
        assertEquals("LEADERBOARD", fields[0]);
        assertEquals("29", fields[1], "myRank can be above 20");
        assertEquals("20", fields[2]);
        assertEquals(23, fields.length);
        assertEquals("1:P000:p0x:2000", fields[3]);
        assertEquals("20:P019:p19x:1981", fields[22]);
    }

    @Test
    void leaderboardEqualRatingWhoReachedItFirstIsAbove() {
        FakeSink alice = world.login("alice", "secret1");
        world.users.updateRatings(Map.of("2001", 1500)); // dung reaches carol's 1500 later than carol
        world.send(alice, "LEADERBOARD");
        assertEquals("LEADERBOARD|4|4|1:K7X2:carol:1500|2:2001:dung:1500|3:1002:bob:1450|4:1001:alice:1200", alice.last());

        world.users.updateRatings(Map.of("K7X2", 1500)); // carol gets 1500 again: now later than dung
        world.send(alice, "LEADERBOARD");
        assertEquals("LEADERBOARD|4|4|1:2001:dung:1500|2:K7X2:carol:1500|3:1002:bob:1450|4:1001:alice:1200", alice.last());
    }
}
