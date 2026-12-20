package hust.chess.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hust.chess.common.protocol.MessageType;
import hust.chess.common.protocol.Messages;
import hust.chess.common.protocol.Values;
import hust.chess.common.protocol.Values.EndReason;
import hust.chess.common.protocol.Values.GameMode;
import hust.chess.common.protocol.Values.GameResult;
import hust.chess.server.auth.InMemoryUserStore;
import hust.chess.server.auth.UserAccount;
import hust.chess.server.auth.UserStore;
import hust.chess.server.game.ChesslibRules;
import hust.chess.server.game.GameRoom;
import hust.chess.server.lobby.Scheduler;
import hust.chess.server.session.Session;
import hust.chess.server.session.SessionState;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Every case of every message, as a matrix:
 * <ol>
 *   <li>every request in every state: the "Gửi khi" column of the message list, written here again from the spec
 *       (not read from StateTable), so a wrong StateTable fails;</li>
 *   <li>every request with a wrong number of fields and with each kind of wrong field: BAD_FORMAT, in any state;</li>
 *   <li>every reason / result value of every server message is produced by some scenario.</li>
 * </ol>
 */
class MessageCaseMatrixTest {

    /** A well-formed line of each request (room R00000001 is the game of alice and bob). */
    private static final Map<MessageType, String> SAMPLE = Map.ofEntries(
            Map.entry(MessageType.REGISTER, "REGISTER|zed|secret9"),
            Map.entry(MessageType.LOGIN, "LOGIN|carol|secret3"),
            Map.entry(MessageType.CREATE_ROOM, "CREATE_ROOM"),
            Map.entry(MessageType.CLOSE_ROOM, "CLOSE_ROOM|R00000001"),
            Map.entry(MessageType.ACCEPT_FRIEND, "ACCEPT_FRIEND|K7X2"),
            Map.entry(MessageType.DECLINE_FRIEND, "DECLINE_FRIEND|K7X2"),
            Map.entry(MessageType.ADD_FRIEND, "ADD_FRIEND|K7X2"),
            Map.entry(MessageType.LEADERBOARD, "LEADERBOARD"),
            Map.entry(MessageType.FIND_MATCH, "FIND_MATCH|RANDOM"),
            Map.entry(MessageType.CANCEL_MATCH, "CANCEL_MATCH"),
            Map.entry(MessageType.INVITE, "INVITE|K7X2"),
            Map.entry(MessageType.ACCEPT_INVITE, "ACCEPT_INVITE|K7X2"),
            Map.entry(MessageType.DECLINE_INVITE, "DECLINE_INVITE|K7X2"),
            Map.entry(MessageType.CANCEL_INVITE, "CANCEL_INVITE|K7X2"),
            Map.entry(MessageType.LOGOUT, "LOGOUT"),
            Map.entry(MessageType.MOVE, "MOVE|R00000001|e2e4"),
            Map.entry(MessageType.OFFER_DRAW, "OFFER_DRAW|R00000001"),
            Map.entry(MessageType.ACCEPT_DRAW, "ACCEPT_DRAW|R00000001"),
            Map.entry(MessageType.DECLINE_DRAW, "DECLINE_DRAW|R00000001"),
            Map.entry(MessageType.RESIGN, "RESIGN|R00000001"));

    /** "Gửi khi" of the message list (28/11). */
    private static final Map<MessageType, Set<SessionState>> SENT_WHEN = Map.ofEntries(
            Map.entry(MessageType.REGISTER, EnumSet.of(SessionState.CONNECTED)),
            Map.entry(MessageType.LOGIN, EnumSet.of(SessionState.CONNECTED)),
            Map.entry(MessageType.CREATE_ROOM, EnumSet.of(SessionState.IDLE)),
            Map.entry(MessageType.CLOSE_ROOM, EnumSet.of(SessionState.IDLE)),
            Map.entry(MessageType.ACCEPT_FRIEND, EnumSet.of(SessionState.IDLE, SessionState.PLAYING, SessionState.SEARCHING)),
            Map.entry(MessageType.DECLINE_FRIEND, EnumSet.of(SessionState.IDLE, SessionState.PLAYING, SessionState.SEARCHING)),
            Map.entry(MessageType.ADD_FRIEND, EnumSet.of(SessionState.IDLE, SessionState.PLAYING)),
            Map.entry(MessageType.LEADERBOARD, EnumSet.of(SessionState.IDLE)),
            Map.entry(MessageType.FIND_MATCH, EnumSet.of(SessionState.IDLE)),
            Map.entry(MessageType.CANCEL_MATCH, EnumSet.of(SessionState.SEARCHING)),
            Map.entry(MessageType.INVITE, EnumSet.of(SessionState.IDLE)),
            Map.entry(MessageType.ACCEPT_INVITE, EnumSet.of(SessionState.IDLE)),
            Map.entry(MessageType.DECLINE_INVITE, EnumSet.of(SessionState.IDLE)),
            Map.entry(MessageType.CANCEL_INVITE, EnumSet.of(SessionState.IDLE)),
            Map.entry(MessageType.LOGOUT, EnumSet.of(SessionState.IDLE, SessionState.SEARCHING)),
            Map.entry(MessageType.MOVE, EnumSet.of(SessionState.PLAYING)),
            Map.entry(MessageType.OFFER_DRAW, EnumSet.of(SessionState.PLAYING)),
            Map.entry(MessageType.ACCEPT_DRAW, EnumSet.of(SessionState.PLAYING)),
            Map.entry(MessageType.DECLINE_DRAW, EnumSet.of(SessionState.PLAYING)),
            Map.entry(MessageType.RESIGN, EnumSet.of(SessionState.PLAYING)));

    private static final SessionState[] STATES =
            {SessionState.CONNECTED, SessionState.IDLE, SessionState.SEARCHING, SessionState.PLAYING};

    /** A world where alice ({@code [0]}) is in the given state; bob ({@code [1]}) is her opponent when PLAYING. */
    private static FakeSink[] aliceIn(TestWorld world, SessionState state) {
        world.withExampleAccounts();
        switch (state) {
            case CONNECTED -> {
                return new FakeSink[] {world.connect(), null};
            }
            case IDLE -> {
                return new FakeSink[] {world.login("alice", "secret1"), null};
            }
            case SEARCHING -> {
                FakeSink a = world.login("alice", "secret1");
                world.send(a, "FIND_MATCH|RANKED");
                a.clear();
                return new FakeSink[] {a, null};
            }
            default -> {
                FakeSink a = world.login("alice", "secret1");
                FakeSink b = world.login("bob", "secret2");
                world.send(a, "FIND_MATCH|RANDOM");
                world.send(b, "FIND_MATCH|RANDOM");
                world.advanceRandomWindow();
                TestWorld.clearAll(a, b);
                return new FakeSink[] {a, b};
            }
        }
    }

    // ===================================================================== 1. request × state

    static Stream<Arguments> notAllowed() {
        List<Arguments> cases = new ArrayList<>();
        for (MessageType type : SAMPLE.keySet()) {
            for (SessionState state : STATES) {
                if (!SENT_WHEN.get(type).contains(state)) {
                    cases.add(Arguments.of(type, state));
                }
            }
        }
        assertEquals(20 * 4 - 26, cases.size(), "26 allowed (request, state) pairs in the spec");
        return cases.stream();
    }

    @ParameterizedTest(name = "{0} while {1} → ERROR|INVALID_STATE")
    @MethodSource("notAllowed")
    void requestInAWrongStateIsInvalidStateAndChangesNothing(MessageType type, SessionState state) {
        TestWorld world = new TestWorld();
        FakeSink[] players = aliceIn(world, state);
        world.send(players[0], SAMPLE.get(type));
        assertEquals(List.of("ERROR|INVALID_STATE|" + type), players[0].lines());
        assertEquals(state, world.state(players[0]), "the state does not change");
        if (players[1] != null) {
            assertEquals(List.of(), players[1].lines(), "the opponent gets nothing");
        }
    }

    static Stream<Arguments> allowed() {
        List<Arguments> cases = new ArrayList<>();
        SENT_WHEN.forEach((type, states) -> states.forEach(state -> cases.add(Arguments.of(type, state))));
        return cases.stream();
    }

    /** In an allowed state the request is never refused by the state table (it may still fail for its own reason). */
    @ParameterizedTest(name = "{0} while {1} is accepted")
    @MethodSource("allowed")
    void requestInARightStateIsNotRefusedByState(MessageType type, SessionState state) {
        TestWorld world = new TestWorld();
        FakeSink[] players = aliceIn(world, state);
        world.send(players[0], SAMPLE.get(type));
        String error = "ERROR|INVALID_STATE|" + type;
        boolean conditional = type == MessageType.CLOSE_ROOM || type == MessageType.ACCEPT_FRIEND
                || type == MessageType.DECLINE_FRIEND || type == MessageType.ACCEPT_INVITE || type == MessageType.DECLINE_INVITE
                || type == MessageType.CANCEL_INVITE
                || type == MessageType.ACCEPT_DRAW || type == MessageType.DECLINE_DRAW;
        if (conditional) { // "đang có lời mời" / "đối thủ đang đề nghị": not true here, so the condition refuses it
            assertEquals(List.of(error), players[0].lines());
        } else {
            assertTrue(!players[0].lines().contains(error), players[0].lines().toString());
        }
    }

    // ===================================================================== 2. BAD_FORMAT

    static Stream<Arguments> badLines() {
        List<Arguments> cases = new ArrayList<>();
        for (Map.Entry<MessageType, String> e : SAMPLE.entrySet()) {
            String line = e.getValue();
            cases.add(Arguments.of(line + "|extra", e.getKey().name()));         // one field too many
            int bar = line.lastIndexOf('|');
            if (bar > 0) {
                cases.add(Arguments.of(line.substring(0, bar), e.getKey().name())); // one field missing
            }
        }
        for (String type : new String[] {"ADD_FRIEND", "INVITE", "ACCEPT_INVITE", "DECLINE_INVITE", "CANCEL_INVITE"}) {
            for (String id : new String[] {"", "12", "12345", "ab!c", "10 2"}) {
                cases.add(Arguments.of(type + "|" + id, type));                   // id: 4 letters or digits
            }
        }
        for (String type : new String[] {"OFFER_DRAW", "ACCEPT_DRAW", "DECLINE_DRAW", "RESIGN"}) {
            for (String room : new String[] {"1001_1002", "1001-1001", "1001-100", "", "10011002"}) {
                cases.add(Arguments.of(type + "|" + room, type));                 // room: <id>-<id>
            }
        }
        for (String move : new String[] {"z9", "e9e4", "e2e4k", "E2E4", "e2-e4", "", "e2e4qq"}) {
            cases.add(Arguments.of("MOVE|R00000001|" + move, "MOVE"));
        }
        for (String mode : new String[] {"INVITE", "random", "", "SKILL"}) {
            cases.add(Arguments.of("FIND_MATCH|" + mode, "FIND_MATCH"));
        }
        for (MessageType type : MessageType.values()) {
            if (!type.isRequest()) {
                cases.add(Arguments.of(type.name(), type.name()));                 // server-only type
            }
        }
        cases.add(Arguments.of("HELLO", "HELLO"));
        cases.add(Arguments.of("login|alice|secret1", "login"));                   // types are upper case
        cases.add(Arguments.of("", ""));
        cases.add(Arguments.of("LOGIN|alice|" + "x".repeat(1100), "LOGIN"));       // longer than 1024
        cases.add(Arguments.of("LOGIN|al\tice|secret1", "LOGIN"));                 // control character
        return cases.stream();
    }

    @ParameterizedTest(name = "[{1}] {0}")
    @MethodSource("badLines")
    void badLinesAreBadFormatInEveryState(String line, String type) {
        for (SessionState state : STATES) {
            TestWorld world = new TestWorld();
            FakeSink[] players = aliceIn(world, state);
            world.send(players[0], line);
            assertEquals(List.of("ERROR|BAD_FORMAT|" + type), players[0].lines(), state + ": " + line);
            assertEquals(state, world.state(players[0]));
        }
    }

    // ===================================================================== 3. every reason / result is produced

    /** Every line sent by the server in the scenarios below. */
    private final Set<String> seen = new LinkedHashSet<>();

    private void collect(FakeSink... sinks) {
        for (FakeSink s : sinks) {
            seen.addAll(s.lines());
        }
    }

    private FakeSink[] game(TestWorld world, String mode) {
        FakeSink a = world.login("alice", "secret1");
        FakeSink b = world.login("bob", "secret2");
        world.send(a, "FIND_MATCH|" + mode);
        world.send(b, "FIND_MATCH|" + mode);
        if (mode.equals("RANDOM")) {
            world.advanceRandomWindow();
        }
        if (mode.equals("RANKED")) {
            world.clock.advanceSeconds(30); // alice 1200 and bob 1450 fit after 30 s
        }
        return new FakeSink[] {a, b};
    }

    private void moves(TestWorld world, FakeSink[] p, String list) {
        String[] m = list.split(" ");
        for (int i = 0; i < m.length; i++) {
            world.send(p[i % 2], "MOVE|R00000001|" + m[i]);
        }
    }

    @Test
    void everyReasonAndResultOfEveryServerMessageIsProduced() {
        // A1, A2, B2, D1, F1 failures
        TestWorld w = new TestWorld().withExampleAccounts();
        FakeSink x = w.connect();
        FakeSink y = w.connect();
        for (String line : new String[] {"REGISTER|al|secret1", "REGISTER|alice|abc", "REGISTER|ALICE|secret1",
                "REGISTER|zed|secret9", "LOGIN|zed|wrong", "LOGIN|zed|secret9"}) {
            w.send(x, line);
        }
        w.send(y, "LOGIN|ZED|secret9");
        FakeSink bob = w.login("bob", "secret2");
        FakeSink carol = w.login("carol", "secret3");
        FakeSink alice = w.login("alice", "secret1");
        w.send(x, "ADD_FRIEND|1001");
        w.send(alice, "ACCEPT_FRIEND|3001");
        w.send(alice, "LOGOUT");
        w.send(x, "ADD_FRIEND|1002");
        w.send(bob, "ACCEPT_FRIEND|3001");
        w.send(x, "ADD_FRIEND|K7X2");
        w.send(carol, "DECLINE_FRIEND|3001");
        w.send(x, "ADD_FRIEND|K7X2");
        w.send(carol, "ACCEPT_FRIEND|3001");
        for (String line : new String[] {"ADD_FRIEND|9999", "ADD_FRIEND|3001", "ADD_FRIEND|1002", "ADD_FRIEND|1002",
                "ADD_FRIEND|1001", "ADD_FRIEND|K7X2", "LEADERBOARD", "INVITE|9999", "INVITE|3001", "INVITE|2001",
                "INVITE|1001", "INVITE|K7X2", "INVITE|K7X2", "CANCEL_INVITE|K7X2"}) {
            w.send(x, line);                        // ... NOT_FRIEND (dung), OFFLINE (alice), OK, INVITE_PENDING, cancel
        }
        w.send(bob, "FIND_MATCH|RANKED");
        w.send(x, "INVITE|1002");                   // bob is SEARCHING: BUSY
        w.send(bob, "CANCEL_MATCH");
        w.send(x, "INVITE|K7X2");
        w.send(carol, "DECLINE_INVITE|3001");
        w.send(x, "INVITE|K7X2");
        w.clock.advanceSeconds(30);                 // INVITE_EXPIRED
        w.send(x, "FIND_MATCH|RANKED");
        w.clock.advanceSeconds(60);                 // MATCH_TIMEOUT
        w.send(x, "FIND_MATCH|RANDOM");
        w.send(x, "CANCEL_MATCH");
        w.send(x, "MOVE|R00000001|e2e4");          // ERROR|INVALID_STATE while IDLE
        w.send(x, "CREATE_ROOM");
        w.send(x, "CREATE_ROOM");
        w.send(x, "CLOSE_ROOM|R00000001");
        collect(x, y, bob, carol);

        // F: each way a game can end, both colours where it matters
        String[][] endings = {
            {"RANDOM", "e2e4 e7e5 f1c4 b8c6 d1h5 g8f6 h5f7"},           // WHITE_WIN CHECKMATE
            {"RANDOM", "f2f3 e7e5 g2g4 d8h4"},                          // BLACK_WIN CHECKMATE
            {"RANDOM", "e2e3 a7a5 d1h5 a8a6 h5a5 h7h5 h2h4 a6h6 a5c7 f7f6 c7d7 e8f7 d7b7 d8d3 b7b8 d3h7 b8c8 f7g6 c8e6"},
            {"RANDOM", "g1f3 g8f6 f3g1 f6g8 g1f3 g8f6 f3g1 f6g8"},      // DRAW DRAW_RULE
        };
        for (String[] e : endings) {
            TestWorld world = new TestWorld().withExampleAccounts();
            FakeSink[] p = game(world, e[0]);
            moves(world, p, e[1]);
            collect(p);
        }
        for (int loser = 0; loser < 2; loser++) {
            TestWorld world = new TestWorld().withExampleAccounts();
            FakeSink[] p = game(world, "RANKED");
            world.send(p[0], "MOVE|R00000001|e2e4");
            world.send(p[loser], "RESIGN|R00000001");                  // RESIGN, Elo
            collect(p);

            world = new TestWorld().withExampleAccounts();
            p = game(world, "RANDOM");
            world.disconnect(p[loser]);                                 // DISCONNECT
            collect(p);

            world = new TestWorld().withExampleAccounts();
            p = game(world, "RANDOM");
            world.send(p[0], "MOVE|R00000001|e2e4");
            if (loser == 0) {
                world.send(p[1], "MOVE|R00000001|e7e5");                // now white's clock runs
            }
            world.clock.advanceSeconds(600);                            // TIMEOUT
            collect(p);
        }
        TestWorld world = new TestWorld().withExampleAccounts();
        FakeSink[] p = game(world, "RANDOM");
        world.send(p[0], "MOVE|R00000001|e2e4");
        world.send(p[0], "MOVE|R00000001|d2d4");                        // NOT_YOUR_TURN
        world.send(p[1], "MOVE|R00000001|e7e4");                        // ILLEGAL_MOVE
        world.send(p[1], "OFFER_DRAW|R00000001");
        world.send(p[0], "DECLINE_DRAW|R00000001");
        world.send(p[1], "OFFER_DRAW|R00000001");
        world.send(p[0], "ACCEPT_DRAW|R00000001");                      // DRAW AGREED
        world.send(p[0], "HELLO");
        collect(p);
        world = new TestWorld().withExampleAccounts();
        p = game(world, "RANDOM");
        world.clock.advanceSeconds(30);                                 // ABORTED NO_FIRST_MOVE
        collect(p);

        Set<String> missing = new TreeSet<>();
        expectReasons(missing, "REGISTER_FAIL", Values.RegisterFail.class);
        expectReasons(missing, "LOGIN_FAIL", Values.LoginFail.class);
        expectReasons(missing, "ADD_FRIEND_FAIL", Values.AddFriendFail.class);
        expectReasons(missing, "INVITE_FAIL", Values.InviteFail.class);
        for (Values.InviteExpired r : new Values.InviteExpired[] {Values.InviteExpired.CANCELLED, Values.InviteExpired.TIMEOUT}) {
            expect(missing, "INVITE_EXPIRED|3001|" + r);
        }
        for (Values.MoveRejected r : Values.MoveRejected.values()) {
            expect(missing, "MOVE_REJECTED|R00000001|" + r);
        }
        for (GameResult result : GameResult.values()) {
            for (EndReason reason : EndReason.values()) {
                if (result.kind() == reason.kind()) { // 4 × 2 wins, 3 draws, 1 abort = 12 combinations
                    expectPrefix(missing, "GAME_OVER|R00000001|" + result + "|" + reason + "|");
                }
            }
        }
        for (MessageType type : MessageType.values()) {
            if (type.isSentByServer()) {
                expectPrefix(missing, type.name());
            }
        }
        expectPrefix(missing, "ERROR|BAD_FORMAT|");
        expectPrefix(missing, "ERROR|INVALID_STATE|");
        expectPrefix(missing, "GAME_OVER|R00000001|BLACK_WIN|RESIGN|+"); // RANKED rating changes, both signs
        expectPrefix(missing, "GAME_OVER|R00000001|BLACK_WIN|RESIGN|-");
        assertEquals(Set.of(), missing, "outcomes never produced");
    }

    private <E extends Enum<E>> void expectReasons(Set<String> missing, String type, Class<E> values) {
        for (E v : values.getEnumConstants()) {
            expect(missing, type + "|" + v);
        }
    }

    private void expect(Set<String> missing, String line) {
        if (!seen.contains(line)) {
            missing.add(line);
        }
    }

    private void expectPrefix(Set<String> missing, String prefix) {
        if (seen.stream().noneMatch(l -> l.startsWith(prefix))) {
            missing.add(prefix + "…");
        }
    }

    // ===================================================================== timers that cannot fire in time

    /** Clock that only moves when told and whose timers never fire: the MOVE path must find TIMEOUT itself. */
    private static final class FrozenTimers implements Scheduler {
        long now;
        /** The tasks given to {@link #schedule}, in order; a test may run one by hand (a timer firing early). */
        final List<Runnable> scheduled = new ArrayList<>();

        @Override
        public long now() {
            return now;
        }

        @Override
        public Timer schedule(Duration delay, Runnable task) {
            scheduled.add(task);
            return () -> { };
        }

        @Override
        public Timer every(Duration period, Runnable task) {
            return () -> { };
        }
    }

    private static Session player(String id, String name, int rating, FakeSink sink) {
        Session s = new Session(sink);
        s.loggedIn(new UserAccount(id, name, rating));
        return s;
    }

    @Test
    void failedMoveWriteLeavesPositionUnchangedAndCanBeRetried() {
        FakeSink ws = new FakeSink();
        FakeSink bs = new FakeSink();
        Session white = player("1001", "alice", 1200, ws);
        Session black = player("1002", "bob", 1450, bs);
        List<UserStore.MoveRecord> attempts = new ArrayList<>();
        UserStore failingOnce = (UserStore) java.lang.reflect.Proxy.newProxyInstance(
                UserStore.class.getClassLoader(), new Class<?>[]{UserStore.class}, (proxy, method, args) -> {
                    assertEquals("saveMove", method.getName());
                    attempts.add((UserStore.MoveRecord) args[0]);
                    if (attempts.size() == 1) {
                        throw new IllegalStateException("simulated write failure");
                    }
                    return null;
                });
        GameRoom room = new GameRoom(white, black, GameMode.RANDOM, failingOnce, r -> { },
                new ChesslibRules(), new FrozenTimers(), Duration.ofSeconds(600), Duration.ofSeconds(30));
        white.startGame(room);
        black.startGame(room);
        room.start();
        room.handle(white, Messages.move(room.id(), "e2e4"));
        assertEquals(List.of("ERROR|INVALID_STATE|MOVE"), ws.lines());
        assertTrue(bs.lines().isEmpty());
        room.handle(white, Messages.move(room.id(), "e2e4"));
        assertEquals(2, attempts.size());
        assertEquals(attempts.get(0), attempts.get(1));
        assertTrue(ws.last().startsWith("MOVED|" + room.id() + "|e2e4|"));
        assertEquals(ws.last(), bs.last());
    }

    @Test
    void moveAfterTheTimeIsUpEndsTheGameWithTimeoutInsteadOfPlaying() { // F1 step 1
        FakeSink ws = new FakeSink();
        FakeSink bs = new FakeSink();
        Session white = player("1001", "alice", 1200, ws);
        Session black = player("1002", "bob", 1450, bs);
        FrozenTimers clock = new FrozenTimers();
        List<GameRoom> ended = new ArrayList<>();
        GameRoom room = new GameRoom(white, black, GameMode.RANDOM, new InMemoryUserStore(), ended::add,
                new ChesslibRules(), clock, Duration.ofSeconds(600), Duration.ofSeconds(30));
        white.startGame(room);
        black.startGame(room);
        room.start();
        room.handle(white, Messages.move("1001-1002", "e2e4"));
        clock.now += 600_000; // black's 10 minutes are gone, the timer did not fire
        room.handle(black, Messages.move("1001-1002", "e7e5"));
        assertEquals("GAME_OVER|1001-1002|WHITE_WIN|TIMEOUT|0", bs.last());
        assertEquals(1, bs.linesOf("MOVED").size(), "e7e5 was not played");
        assertEquals(List.of(room), ended);
    }

    @Test
    void firstMoveAfter30SecondsAbortsTheGameInsteadOfPlaying() { // C2/F1: the 30-second timer has not fired yet
        FakeSink ws = new FakeSink();
        FakeSink bs = new FakeSink();
        Session white = player("1001", "alice", 1200, ws);
        Session black = player("1002", "bob", 1450, bs);
        FrozenTimers clock = new FrozenTimers();
        List<GameRoom> ended = new ArrayList<>();
        GameRoom room = new GameRoom(white, black, GameMode.RANDOM, new InMemoryUserStore(), ended::add,
                new ChesslibRules(), clock, Duration.ofSeconds(600), Duration.ofSeconds(30));
        white.startGame(room);
        black.startGame(room);
        room.start();
        clock.now += 30_000;
        room.handle(white, Messages.move("1001-1002", "e2e4"));
        assertEquals(List.of("GAME_OVER|1001-1002|ABORTED|NO_FIRST_MOVE|0"), ws.lines(), "e2e4 was not played");
        assertEquals(List.of("GAME_OVER|1001-1002|ABORTED|NO_FIRST_MOVE|0"), bs.lines());
        assertEquals(List.of(room), ended);
    }

    @Test
    void firstMoveTimerFiringEarlyDoesNotAbortTheGame() { // like the flag timer (PROTOCOL.md 10.20)
        FakeSink ws = new FakeSink();
        FakeSink bs = new FakeSink();
        Session white = player("1001", "alice", 1200, ws);
        Session black = player("1002", "bob", 1450, bs);
        FrozenTimers clock = new FrozenTimers();
        GameRoom room = new GameRoom(white, black, GameMode.RANDOM, new InMemoryUserStore(), r -> { },
                new ChesslibRules(), clock, Duration.ofSeconds(600), Duration.ofSeconds(30));
        white.startGame(room);
        black.startGame(room);
        room.start();
        clock.now += 29_995;
        clock.scheduled.get(clock.scheduled.size() - 1).run(); // the 30-second timer, 5 ms early
        assertEquals(List.of(), ws.lines(), "29.995 s: white still has time");
        clock.now += 4;
        room.handle(white, Messages.move("1001-1002", "e2e4"));
        assertEquals(1, bs.linesOf("MOVED").size(), "e2e4 within 30 s is played");
        assertEquals(List.of(), bs.linesOf("GAME_OVER"));
    }

    @Test
    void moveWithOneMillisecondLeftIsPlayed() {
        FakeSink ws = new FakeSink();
        FakeSink bs = new FakeSink();
        Session white = player("1001", "alice", 1200, ws);
        Session black = player("1002", "bob", 1450, bs);
        FrozenTimers clock = new FrozenTimers();
        GameRoom room = new GameRoom(white, black, GameMode.RANDOM, new InMemoryUserStore(), r -> { },
                new ChesslibRules(), clock, Duration.ofSeconds(600), Duration.ofSeconds(30));
        white.startGame(room);
        black.startGame(room);
        room.start();
        room.handle(white, Messages.move("1001-1002", "e2e4"));
        clock.now += 599_999;
        room.handle(black, Messages.move("1001-1002", "e7e5"));
        assertTrue(bs.last().endsWith(" w KQkq - 0 2|600000|1"), bs.last());
    }

    @Test
    void drawRulesInsufficientMaterialAndFiftyMovesEndTheGame() {
        String[][] positions = {
            {"8/8/8/8/8/8/1q6/K5k1 w - - 0 1", "a1b2"},           // the king takes the last queen: two kings left
            {"8/8/8/8/8/2k5/8/K6R b - - 99 80", "c3c2"},          // 100th half-move without capture or pawn move
        };
        for (int i = 0; i < positions.length; i++) {
            FakeSink ws = new FakeSink();
            FakeSink bs = new FakeSink();
            Session white = player("1001", "alice", 1200, ws);
            Session black = player("1002", "bob", 1450, bs);
            GameRoom room = new GameRoom(white, black, GameMode.RANDOM, new InMemoryUserStore(), r -> { },
                    new ChesslibRules(positions[i][0]), new FrozenTimers(), Duration.ofSeconds(600), Duration.ofSeconds(30));
            white.startGame(room);
            black.startGame(room);
            room.start();
            Session mover = positions[i][0].contains(" w ") ? white : black;
            room.handle(mover, Messages.move("1001-1002", positions[i][1]));
            assertEquals("GAME_OVER|1001-1002|DRAW|DRAW_RULE|0", ws.last(), positions[i][0]);
        }
    }

    @Test
    void playersAreIdleBeforeTheyReceiveGameOver() { // a client may send FIND_MATCH right after GAME_OVER
        List<SessionState> statesAtGameOver = new ArrayList<>();
        Session[] players = new Session[2];
        for (int i = 0; i < 2; i++) {
            int me = i;
            players[i] = new Session(new hust.chess.server.net.MessageSink() {
                @Override
                public void send(hust.chess.common.protocol.Message m) {
                    if (m.type() == MessageType.GAME_OVER) {
                        statesAtGameOver.add(players[me].state());
                    }
                }

                @Override
                public void close() {
                }

                @Override
                public void identify(String name) {
                }
            });
            players[i].loggedIn(new UserAccount(i == 0 ? "1001" : "1002", i == 0 ? "alice" : "bob", 1200));
        }
        GameRoom room = new GameRoom(players[0], players[1], GameMode.RANDOM, new InMemoryUserStore(), r -> { },
                new ChesslibRules(), new FrozenTimers(), Duration.ofSeconds(600), Duration.ofSeconds(30));
        players[0].startGame(room);
        players[1].startGame(room);
        room.start();
        room.handle(players[1], Messages.resign("1001-1002"));
        assertEquals(List.of(SessionState.IDLE, SessionState.IDLE), statesAtGameOver);
    }
}
