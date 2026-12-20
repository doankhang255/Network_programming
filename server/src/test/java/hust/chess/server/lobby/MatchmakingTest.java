package hust.chess.server.lobby;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import hust.chess.common.protocol.Values.MatchMode;
import hust.chess.server.FakeSink;
import hust.chess.server.TestWorld;
import hust.chess.server.session.SessionState;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** C1–C3 with the fake clock (spec timings: scan 5 s, widen 10 s, timeout 60 s, clock 600 s). */
class MatchmakingTest {

    private TestWorld world;

    @BeforeEach
    void setUp() {
        world = new TestWorld().withExampleAccounts();
        world.users.add("lan", "123456", "1003", 1200);
        world.users.add("anh", "123456", "1004", 1700);
    }

    @Test
    void rankedRangeGrowsBy50Every10Seconds() {
        LobbyConfig config = LobbyConfig.standard();
        assertEquals(100, config.rankedRange(0));
        assertEquals(100, config.rankedRange(9_999));
        assertEquals(150, config.rankedRange(10_000));
        assertEquals(200, config.rankedRange(29_999));
        assertEquals(250, config.rankedRange(30_000));
        assertEquals(350, config.rankedRange(59_000));
    }

    @Test
    void randomMatchesTwoPlayersAndQueuesTheNextArrival() {
        FakeSink alice = world.login("alice", "secret1");
        FakeSink bob = world.login("bob", "secret2");
        FakeSink carol = world.login("carol", "secret3");
        TestWorld.clearAll(alice, bob, carol);

        world.send(alice, "FIND_MATCH|RANDOM");
        assertEquals(List.of("FIND_MATCH_OK|RANDOM", "ONLINE_LIST|2|1002:bob:1450:IDLE:N|K7X2:carol:1500:IDLE:N"),
                alice.lines());
        assertEquals(SessionState.SEARCHING, world.state(alice));

        world.clock.advanceSeconds(3);
        world.send(carol, "FIND_MATCH|RANDOM");
        world.advanceRandomWindow();
        world.send(bob, "FIND_MATCH|RANDOM");

        assertEquals("MATCH_FOUND|R00000001|WHITE|carol|1500|RANDOM|600", alice.lastOf("MATCH_FOUND"), "alice waited longer: first player");
        assertEquals("MATCH_FOUND|R00000001|BLACK|alice|1200|RANDOM|600", carol.lastOf("MATCH_FOUND"));
        assertEquals(SessionState.PLAYING, world.state(alice));
        assertEquals(SessionState.SEARCHING, world.state(bob), "bob waits for the next player");
        assertEquals(1, world.lobby.queueSize());
    }

    @Test
    void randomDrawCanPickEveryOpponentAndNeverDuplicatesPlayers() {
        var players = List.of(world.login("alice", "secret1"), world.login("bob", "secret2"),
                world.login("carol", "secret3"), world.login("lan", "123456"));
        var random = new Random(42);
        Set<Integer> opponents = new HashSet<>();
        for (int round = 0; round < 30; round++) {
            var queue = new Matchmaker(LobbyConfig.standard());
            for (int i = 0; i < players.size(); i++) {
                queue.add(world.session(players.get(i)), MatchMode.RANDOM, 1200, i);
            }
            var pairs = queue.matchRandom(random);
            assertEquals(2, pairs.size());
            assertEquals(0, queue.size());
            assertEquals(0, pairs.get(0).first().joinedAt());
            opponents.add((int) pairs.get(0).second().joinedAt());
            assertEquals(4, pairs.stream().flatMap(p -> List.of(p.first(), p.second()).stream())
                    .map(Matchmaker.Entry::session).distinct().count());
        }
        assertEquals(Set.of(1, 2, 3), opponents);
    }

    @Test
    void oddPoolKeepsOriginalTimeoutAndDoesNotResetWindow() {
        var a = world.login("alice", "secret1");
        var b = world.login("bob", "secret2");
        var c = world.login("carol", "secret3");
        world.send(a, "FIND_MATCH|RANDOM");
        world.send(b, "FIND_MATCH|RANDOM");
        world.clock.advance(Duration.ofMillis(499));
        assertEquals(SessionState.SEARCHING, world.state(a));
        world.send(c, "FIND_MATCH|RANDOM");
        world.clock.advance(Duration.ofMillis(1));
        assertEquals(SessionState.PLAYING, world.state(a));
        assertEquals(1, world.lobby.queueSize());
        var waiting = world.state(b) == SessionState.SEARCHING ? b : c;
        world.clock.advance(Duration.ofMillis(waiting == b ? 59500 : 59999));
        assertEquals(List.of("MATCH_TIMEOUT|RANDOM"), waiting.linesOf("MATCH_TIMEOUT"));
        assertEquals(0, world.lobby.queueSize());
    }

    @Test
    void cancelledAndDisconnectedPlayersAreExcludedFromPendingDraw() {
        var a = world.login("alice", "secret1");
        var b = world.login("bob", "secret2");
        var c = world.login("carol", "secret3");
        for (var player : List.of(a, b, c)) {
            world.send(player, "FIND_MATCH|RANDOM");
        }
        world.send(a, "CANCEL_MATCH");
        world.disconnect(b);
        world.advanceRandomWindow();
        assertEquals(SessionState.IDLE, world.state(a));
        assertEquals(SessionState.SEARCHING, world.state(c));
        assertEquals(1, world.lobby.queueSize());
        world.send(a, "FIND_MATCH|RANDOM");
        world.advanceRandomWindow();
        assertEquals(SessionState.PLAYING, world.state(c));
        assertSame(world.session(a).room(), world.session(c).room());
    }

    @Test
    void colourIsChosenByThePicker() {
        world = new TestWorld(LobbyConfig.standard(), false).withExampleAccounts();
        FakeSink alice = world.login("alice", "secret1");
        FakeSink bob = world.login("bob", "secret2");
        world.send(alice, "FIND_MATCH|RANDOM");
        world.send(bob, "FIND_MATCH|RANDOM");
        world.advanceRandomWindow();
        assertEquals("MATCH_FOUND|R00000001|WHITE|alice|1200|RANDOM|600", bob.lastOf("MATCH_FOUND"), "first room");
        assertEquals("MATCH_FOUND|R00000001|BLACK|bob|1450|RANDOM|600", alice.lastOf("MATCH_FOUND"));
    }

    @Test
    void randomAndRankedQueuesAreSeparate() {
        FakeSink alice = world.login("alice", "secret1");
        FakeSink lan = world.login("lan", "123456");
        world.send(alice, "FIND_MATCH|RANDOM");
        world.send(lan, "FIND_MATCH|RANKED"); // same rating, but another queue
        assertEquals(2, world.lobby.queueSize());
        assertEquals(SessionState.SEARCHING, world.state(alice));
    }

    @Test
    void rankedExampleOfTheSpecMatchesAtSecond30() {
        FakeSink alice = world.login("alice", "secret1"); // 1200
        FakeSink bob = world.login("bob", "secret2");     // 1450, gap 250
        world.send(alice, "FIND_MATCH|RANKED");
        world.clock.advanceSeconds(5);
        world.send(bob, "FIND_MATCH|RANKED");

        world.clock.advanceSeconds(20); // t = 25: alice's range 200
        assertEquals(SessionState.SEARCHING, world.state(alice));

        world.clock.advanceSeconds(5);  // t = 30: range 250, found by the 5-second scan
        assertEquals("MATCH_FOUND|R00000001|WHITE|bob|1450|RANKED|600", alice.lastOf("MATCH_FOUND"));
        assertEquals("MATCH_FOUND|R00000001|BLACK|alice|1200|RANKED|600", bob.lastOf("MATCH_FOUND"));
    }

    @Test
    void rankedUsesTheRangeOfThePlayerWhoWaitedLonger() {
        FakeSink bob = world.login("bob", "secret2");     // 1450
        FakeSink carol = world.login("carol", "secret3"); // 1500
        FakeSink an = world.login("anh", "123456");       // 1700
        world.send(an, "FIND_MATCH|RANKED");
        world.clock.advanceSeconds(40); // an's range: 300
        world.send(bob, "FIND_MATCH|RANKED");
        // bob (range 100) and an: gap 250 ≤ an's 300 → matched, an waited longer
        assertEquals("MATCH_FOUND|R00000001|WHITE|bob|1450|RANKED|600", an.lastOf("MATCH_FOUND"));
        world.send(carol, "FIND_MATCH|RANKED");
        assertEquals(SessionState.SEARCHING, world.state(carol));
    }

    @Test
    void rankedPicksTheClosestRating() {
        world.users.add("xxx", "123456", "X001", 1500);
        world.users.add("aaa", "123456", "A001", 1350); // gap 150 to xxx
        world.users.add("bbb", "123456", "B001", 1620); // gap 120 to xxx, 270 to aaa
        FakeSink x = world.login("xxx", "123456");
        FakeSink a = world.login("aaa", "123456");
        FakeSink b = world.login("bbb", "123456");
        world.send(x, "FIND_MATCH|RANKED");
        world.send(a, "FIND_MATCH|RANKED");
        world.send(b, "FIND_MATCH|RANKED");
        assertEquals(3, world.lobby.queueSize(), "range 100: nobody fits yet");

        world.clock.advanceSeconds(10); // xxx's range 150: both fit, bbb is closer
        assertEquals("MATCH_FOUND|R00000001|WHITE|bbb|1620|RANKED|600", x.lastOf("MATCH_FOUND"));
        assertEquals(SessionState.SEARCHING, world.state(a));
    }

    @Test
    void timeoutAfter60SecondsBackToIdle() {
        FakeSink alice = world.login("alice", "secret1");
        FakeSink bob = world.login("bob", "secret2");
        world.send(bob, "ADD_FRIEND|1001");
        world.send(alice, "ACCEPT_FRIEND|1002");
        world.send(alice, "FIND_MATCH|RANKED");
        TestWorld.clearAll(alice, bob);

        world.clock.advanceSeconds(59);
        assertEquals(List.of(), alice.lines());
        world.clock.advanceSeconds(1);

        assertEquals(List.of("MATCH_TIMEOUT|RANKED", "ONLINE_LIST|1|1002:bob:1450:IDLE:Y"), alice.lines());
        assertEquals(SessionState.IDLE, world.state(alice));
        assertEquals(List.of("ONLINE_LIST|1|1001:alice:1200:IDLE:Y"), bob.lines(), "everybody sees the status change");
        assertEquals(0, world.lobby.queueSize());
    }

    @Test
    void cancelMatchStopsTheTimer() {
        FakeSink alice = world.login("alice", "secret1");
        world.send(alice, "FIND_MATCH|RANDOM");
        world.send(alice, "CANCEL_MATCH");
        assertEquals(List.of("FIND_MATCH_OK|RANDOM", "ONLINE_LIST|0", "CANCEL_MATCH_OK", "ONLINE_LIST|0"), alice.lines());
        assertEquals(SessionState.IDLE, world.state(alice));
        world.clock.advanceSeconds(120);
        assertEquals(4, alice.lines().size(), "no MATCH_TIMEOUT after a cancel");
    }

    @Test
    void lateCancelAfterMatchGetsError() {
        FakeSink alice = world.login("alice", "secret1");
        FakeSink bob = world.login("bob", "secret2");
        alice.clear();
        world.send(alice, "FIND_MATCH|RANDOM");
        world.send(bob, "FIND_MATCH|RANDOM");
        world.advanceRandomWindow();
        world.send(alice, "CANCEL_MATCH"); // arrives after MATCH_FOUND
        assertEquals(List.of("FIND_MATCH_OK|RANDOM", "MATCH_FOUND|R00000001|WHITE|bob|1450|RANDOM|600",
                "ERROR|INVALID_STATE|CANCEL_MATCH"), alice.withoutOnlineLists());
        assertEquals(SessionState.PLAYING, world.state(alice));
    }

    @Test
    void lateCancelAfterTimeoutGetsError() {
        FakeSink alice = world.login("alice", "secret1");
        world.send(alice, "FIND_MATCH|RANKED");
        world.clock.advanceSeconds(60);
        world.send(alice, "CANCEL_MATCH");
        assertEquals(List.of("FIND_MATCH_OK|RANKED", "MATCH_TIMEOUT|RANKED", "ERROR|INVALID_STATE|CANCEL_MATCH"),
                alice.withoutOnlineLists());
    }

    @Test
    void matchedPlayersGetNoTimeoutLater() {
        FakeSink alice = world.login("alice", "secret1");
        FakeSink bob = world.login("bob", "secret2");
        world.send(alice, "FIND_MATCH|RANDOM");
        world.send(bob, "FIND_MATCH|RANDOM");
        world.advanceRandomWindow();
        world.clock.advanceSeconds(120);
        assertEquals(List.of(), alice.linesOf("MATCH_TIMEOUT"));
    }

    @Test
    void matchFoundSendsOneListToEverybodyAfterBothChanged() {
        FakeSink alice = world.login("alice", "secret1");
        FakeSink bob = world.login("bob", "secret2");
        FakeSink carol = world.login("carol", "secret3");
        world.send(carol, "ADD_FRIEND|1001");
        world.send(alice, "ACCEPT_FRIEND|K7X2");
        world.send(carol, "ADD_FRIEND|1002");
        world.send(bob, "ACCEPT_FRIEND|K7X2");
        world.send(alice, "FIND_MATCH|RANDOM");
        carol.clear();
        world.send(bob, "FIND_MATCH|RANDOM");
        world.advanceRandomWindow();
        assertEquals(List.of(
                "ONLINE_LIST|2|1001:alice:1200:SEARCHING:Y|1002:bob:1450:SEARCHING:Y", // bob → SEARCHING (C1 step 4)
                "ONLINE_LIST|2|1001:alice:1200:PLAYING:Y|1002:bob:1450:PLAYING:Y"),    // both → PLAYING, one list (C2)
                carol.lines());
        assertSame(world.session(alice).room(), world.session(bob).room());
    }

    @Test
    void shorterTimingsForDemos() {
        world = new TestWorld(new LobbyConfig(Duration.ofSeconds(1), Duration.ofSeconds(2),
                Duration.ofSeconds(12), Duration.ofSeconds(5)), true).withExampleAccounts();
        FakeSink alice = world.login("alice", "secret1");
        FakeSink bob = world.login("bob", "secret2");
        world.send(alice, "FIND_MATCH|RANKED");
        world.clock.advanceSeconds(5);
        world.send(bob, "FIND_MATCH|RANKED");
        world.clock.advanceSeconds(1); // t = 6: range 100 + 50 × 3 = 250
        assertEquals("MATCH_FOUND|R00000001|WHITE|bob|1450|RANKED|600", alice.lastOf("MATCH_FOUND"));
    }
}
