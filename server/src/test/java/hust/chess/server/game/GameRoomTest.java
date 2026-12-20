package hust.chess.server.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import hust.chess.server.FakeSink;
import hust.chess.server.TestWorld;
import hust.chess.server.session.Session;
import hust.chess.server.session.SessionState;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** F1–F6 with the chesslib rules, the chess clock, Elo, ONLINE_LIST after the game. */
class GameRoomTest {

    private static final String ROOM = "R00000001";

    private TestWorld world;
    private FakeSink alice; // white, 1200
    private FakeSink bob;   // black, 1450
    private FakeSink carol; // added both as friends

    @BeforeEach
    void setUp() {
        world = new TestWorld().withExampleAccounts();
        alice = world.login("alice", "secret1");
        bob = world.login("bob", "secret2");
        carol = world.login("carol", "secret3");
        world.send(carol, "ADD_FRIEND|1001");
        world.send(alice, "ACCEPT_FRIEND|K7X2");
        world.send(carol, "ADD_FRIEND|1002");
        world.send(bob, "ACCEPT_FRIEND|K7X2");
    }

    private void startGame(String mode) {
        world.send(alice, "FIND_MATCH|" + mode);
        world.send(bob, "FIND_MATCH|" + mode);
        if (mode.equals("RANKED")) {
            world.clock.advanceSeconds(30); // gap 250 fits alice's range after 30 s
        } else {
            world.advanceRandomWindow();
        }
        assertEquals("MATCH_FOUND|" + ROOM + "|WHITE|bob|1450|" + mode + "|600", alice.lastOf("MATCH_FOUND"));
        TestWorld.clearAll(alice, bob, carol);
    }

    @Test
    void recordsOnlyLegalMovesInOrderBeforeGameOver() {
        startGame("RANDOM");
        world.send(bob, "MOVE|" + ROOM + "|e7e5");
        world.send(alice, "MOVE|" + ROOM + "|e2e5");
        world.send(alice, "MOVE|1001-1003|e2e4");
        assertEquals(0, world.users.moves().size());
        world.send(alice, "MOVE|" + ROOM + "|e2e4");
        world.send(bob, "MOVE|" + ROOM + "|e7e5");
        var moves = world.users.moves();
        assertEquals(2, moves.size());
        assertEquals(moves.get(0).matchId(), moves.get(1).matchId());
        assertEquals(2, moves.get(1).ply());
        assertEquals("1002", moves.get(1).player());
        assertEquals("e7e5", moves.get(1).uci());
        assertEquals("MOVED|" + ROOM + "|e7e5|" + moves.get(1).fen() + "|600000|600000", alice.lastOf("MOVED"));
    }

    @Test
    void resignOpponentWinsBothBackToIdle() {
        startGame("RANDOM");
        world.send(bob, "RESIGN|" + ROOM);
        assertEquals(List.of("GAME_OVER|R00000001|WHITE_WIN|RESIGN|0", "ONLINE_LIST|2|K7X2:carol:1500:IDLE:Y|1002:bob:1450:IDLE:N"),
                alice.lines(), "GAME_OVER, then the new list");
        assertEquals(List.of("GAME_OVER|R00000001|WHITE_WIN|RESIGN|0", "ONLINE_LIST|2|K7X2:carol:1500:IDLE:Y|1001:alice:1200:IDLE:N"),
                bob.lines());
        assertEquals(SessionState.IDLE, world.state(alice));
        assertEquals(SessionState.IDLE, world.state(bob));
        assertNull(world.session(alice).room());
        assertEquals(List.of("ONLINE_LIST|2|1001:alice:1200:IDLE:Y|1002:bob:1450:IDLE:Y"), carol.lines(),
                "one list for everybody after both changed");
        assertEquals(0, world.lobby.roomCount());
    }

    @Test
    void addTheOpponentAsAFriendDuringTheGame() {
        startGame("RANDOM");
        world.send(alice, "ADD_FRIEND|1002");
        assertEquals("FRIEND_REQUEST|1001|alice", bob.last());
        TestWorld.clearAll(alice, bob);
        world.send(bob, "ACCEPT_FRIEND|1001");
        assertEquals(List.of("ADD_FRIEND_OK|1002|bob", "ONLINE_LIST|2|1002:bob:1450:PLAYING:Y|K7X2:carol:1500:IDLE:Y"),
                alice.lines(), "OK, then the list with bob marked as a friend");
        assertEquals("ADD_FRIEND_OK|1001|alice", bob.lines().get(0));
        assertEquals(List.of(), carol.lines());
        assertEquals(SessionState.PLAYING, world.state(alice), "still in the game");

        world.send(alice, "ADD_FRIEND|1002");
        assertEquals("ADD_FRIEND_FAIL|ALREADY_FRIEND", alice.last());
        world.send(alice, "MOVE|" + ROOM + "|e2e4");
        assertEquals("MOVED", alice.last().split("\\|")[0], "the game goes on");
        world.send(bob, "RESIGN|" + ROOM);
        assertEquals("ONLINE_LIST|2|1002:bob:1450:IDLE:Y|K7X2:carol:1500:IDLE:Y", alice.last(),
                "the friend is kept after the game");
    }

    @Test
    void messagesAfterTheEndAreInvalidAndGameOverIsNotSentTwice() {
        startGame("RANDOM");
        world.send(bob, "RESIGN|" + ROOM);
        world.send(alice, "RESIGN|" + ROOM);
        assertEquals("ERROR|INVALID_STATE|RESIGN", alice.last());
        assertEquals(1, bob.linesOf("GAME_OVER").size());
    }

    @Test
    void lateMessageToTheFinishedRoomIsInvalidState() {
        startGame("RANDOM");
        GameRoom room = world.session(alice).room();
        world.send(bob, "RESIGN|" + ROOM);
        room.handle(world.session(alice), hust.chess.common.protocol.Messages.offerDraw(ROOM));
        assertEquals("ERROR|INVALID_STATE|OFFER_DRAW", alice.last());
    }

    @Test
    void wrongRoomIsInvalidState() {
        startGame("RANDOM");
        world.send(alice, "OFFER_DRAW|1002-1001");
        world.send(alice, "RESIGN|1001-K7X2");
        assertEquals(List.of("ERROR|INVALID_STATE|OFFER_DRAW", "ERROR|INVALID_STATE|RESIGN"), alice.lines());
        assertEquals(List.of(), bob.lines());
        assertEquals(SessionState.PLAYING, world.state(alice));
    }

    @Test
    void roomIdIsNotCaseSensitive() {
        world.users.add("eve", "123456", "E00A", 1300);
        world.users.add("fay", "123456", "F00B", 1300);
        FakeSink eve = world.login("eve", "123456");
        FakeSink fay = world.login("fay", "123456");
        world.send(eve, "FIND_MATCH|RANDOM");
        world.send(fay, "FIND_MATCH|RANDOM");
        world.advanceRandomWindow();
        fay.clear();
        world.send(eve, "OFFER_DRAW|r00000001");
        assertEquals(List.of("DRAW_OFFERED|R00000001"), fay.lines());
    }

    @Test
    void drawOfferedThenDeclined() {
        startGame("RANDOM");
        world.send(bob, "OFFER_DRAW|" + ROOM);
        assertEquals(List.of("DRAW_OFFERED|R00000001"), alice.lines());
        assertEquals(List.of(), bob.lines(), "the player who offers gets nothing");
        world.send(alice, "DECLINE_DRAW|" + ROOM);
        assertEquals(List.of("DRAW_DECLINED|R00000001"), bob.lines());
        assertEquals(1, alice.lines().size(), "the player who refuses gets nothing");
        assertEquals(SessionState.PLAYING, world.state(alice));
    }

    @Test
    void drawAccepted() {
        startGame("RANDOM");
        world.send(alice, "OFFER_DRAW|" + ROOM);
        world.send(bob, "ACCEPT_DRAW|" + ROOM);
        assertEquals("GAME_OVER|R00000001|DRAW|AGREED|0", alice.lastOf("GAME_OVER"));
        assertEquals("GAME_OVER|R00000001|DRAW|AGREED|0", bob.lastOf("GAME_OVER"));
        assertEquals(SessionState.IDLE, world.state(bob));
    }

    @Test
    void drawOfferErrors() {
        startGame("RANDOM");
        world.send(alice, "ACCEPT_DRAW|" + ROOM);
        assertEquals("ERROR|INVALID_STATE|ACCEPT_DRAW", alice.last(), "no offer");
        world.send(alice, "DECLINE_DRAW|" + ROOM);
        assertEquals("ERROR|INVALID_STATE|DECLINE_DRAW", alice.last(), "no offer");

        world.send(alice, "OFFER_DRAW|" + ROOM);
        world.send(alice, "OFFER_DRAW|" + ROOM);
        assertEquals("ERROR|INVALID_STATE|OFFER_DRAW", alice.last(), "own offer still pending");
        world.send(alice, "ACCEPT_DRAW|" + ROOM);
        assertEquals("ERROR|INVALID_STATE|ACCEPT_DRAW", alice.last(), "cannot accept own offer");
    }

    @Test
    void crossedOffersEndOnceAndLateActionsDoNotChangeTheResult() {
        startGame("RANDOM");
        world.send(alice, "OFFER_DRAW|" + ROOM);
        world.send(bob, "OFFER_DRAW|" + ROOM);
        world.send(alice, "ACCEPT_DRAW|" + ROOM);
        world.send(bob, "RESIGN|" + ROOM);
        for (FakeSink player : List.of(alice, bob)) {
            assertEquals(List.of("GAME_OVER|" + ROOM + "|DRAW|AGREED|0"), player.linesOf("GAME_OVER"));
            assertEquals(SessionState.IDLE, world.state(player));
        }
        assertEquals(0, world.lobby.roomCount());
    }

    @Test
    void firstResignationWinsTheRace() {
        startGame("RANDOM");
        world.send(bob, "RESIGN|" + ROOM);
        world.send(alice, "RESIGN|" + ROOM);
        for (FakeSink player : List.of(alice, bob)) {
            assertEquals(List.of("GAME_OVER|" + ROOM + "|WHITE_WIN|RESIGN|0"), player.linesOf("GAME_OVER"));
        }
    }

    @Test
    void rejectedMoveKeepsOfferButLegalReplyClearsIt() {
        startGame("RANDOM");
        world.send(bob, "OFFER_DRAW|" + ROOM);
        world.send(alice, "MOVE|" + ROOM + "|e2e5");
        assertEquals(List.of(), bob.linesOf("DRAW_DECLINED"));
        world.send(alice, "MOVE|" + ROOM + "|e2e4");
        assertEquals(List.of("DRAW_DECLINED|" + ROOM), bob.linesOf("DRAW_DECLINED"));
        world.send(alice, "OFFER_DRAW|" + ROOM);
        assertEquals(SessionState.PLAYING, world.state(alice));
        assertEquals("DRAW_OFFERED|" + ROOM, bob.last());
    }

    @Test
    void atMostThreeOffersPerPlayerAndRefusedOnesCount() {
        startGame("RANDOM");
        for (int i = 0; i < 3; i++) {
            world.send(alice, "OFFER_DRAW|" + ROOM);
            world.send(bob, "DECLINE_DRAW|" + ROOM);
        }
        alice.clear();
        world.send(alice, "OFFER_DRAW|" + ROOM);
        assertEquals(List.of("ERROR|INVALID_STATE|OFFER_DRAW"), alice.lines());
        world.send(bob, "OFFER_DRAW|" + ROOM);
        assertEquals("DRAW_OFFERED|R00000001", alice.last(), "bob still has his own 3");
    }

    @Test
    void errorsDoNotCountAsOffers() {
        startGame("RANDOM");
        world.send(alice, "OFFER_DRAW|" + ROOM);
        world.send(alice, "OFFER_DRAW|" + ROOM); // ERROR, not counted
        world.send(alice, "OFFER_DRAW|" + ROOM); // ERROR, not counted
        world.send(bob, "DECLINE_DRAW|" + ROOM);
        world.send(alice, "OFFER_DRAW|" + ROOM);
        world.send(bob, "DECLINE_DRAW|" + ROOM);
        world.send(alice, "OFFER_DRAW|" + ROOM);
        bob.clear();
        world.send(bob, "ACCEPT_DRAW|" + ROOM);
        assertEquals("GAME_OVER|R00000001|DRAW|AGREED|0", bob.lastOf("GAME_OVER"), "third offer was allowed");
    }

    @Test
    void lostConnectionWhilePlayingLosesAndEverybodyGetsTheNewTotalOnce() {
        startGame("RANDOM");
        Session bobSession = world.session(bob);
        world.disconnect(bob);
        assertEquals(List.of("GAME_OVER|R00000001|WHITE_WIN|DISCONNECT|0", "ONLINE_LIST|1|K7X2:carol:1500:IDLE:Y"),
                alice.lines());
        assertEquals(List.of("ONLINE_LIST|1|1001:alice:1200:IDLE:Y"), carol.lines(), "once, with alice IDLE and bob gone");
        assertEquals(SessionState.IDLE, world.state(alice));
        assertEquals(SessionState.DISCONNECTED, bobSession.state());
        assertEquals(0, world.lobby.roomCount());
    }

    @Test
    void rankedGameChangesRatingsWithElo() {
        startGame("RANKED");
        world.disconnect(bob);
        assertEquals("GAME_OVER|R00000001|WHITE_WIN|DISCONNECT|+26", alice.lines().get(0));
        assertEquals(1226, world.session(alice).rating());
        assertEquals(1424, world.users.findById("1002").orElseThrow().rating(), "saved for both players");

        world.send(alice, "LEADERBOARD");
        assertEquals("LEADERBOARD|4|4|1:K7X2:carol:1500|2:2001:dung:1480|3:1002:bob:1424|4:1001:alice:1226", alice.last());
    }

    @Test
    void rankedDrawAndResignExamples() {
        startGame("RANKED");
        world.send(alice, "OFFER_DRAW|" + ROOM);
        world.send(bob, "ACCEPT_DRAW|" + ROOM);
        assertEquals("GAME_OVER|R00000001|DRAW|AGREED|+10", alice.lastOf("GAME_OVER"));
        assertEquals("GAME_OVER|R00000001|DRAW|AGREED|-10", bob.lastOf("GAME_OVER"));
    }

    @Test
    void rankedResignExample() {
        startGame("RANKED");
        world.send(alice, "RESIGN|" + ROOM);
        assertEquals("GAME_OVER|R00000001|BLACK_WIN|RESIGN|-6", alice.lastOf("GAME_OVER"));
        assertEquals("GAME_OVER|R00000001|BLACK_WIN|RESIGN|+6", bob.lastOf("GAME_OVER"));
    }

    @Test
    void inviteGamesAreUnrated() {
        world.send(alice, "ADD_FRIEND|1002");
        world.send(bob, "ACCEPT_FRIEND|1001");
        world.send(alice, "INVITE|1002");
        world.send(bob, "ACCEPT_INVITE|1001");
        alice.clear();
        world.send(bob, "RESIGN|" + ROOM);
        assertEquals(List.of("GAME_OVER|R00000001|WHITE_WIN|RESIGN|0", "ONLINE_LIST|2|1002:bob:1450:IDLE:Y|K7X2:carol:1500:IDLE:Y"),
                alice.lines());
        assertEquals(1200, world.session(alice).rating());
    }

    @Test
    void movesLikeTheExampleSession() {
        startGame("RANDOM");
        world.send(alice, "MOVE|" + ROOM + "|e2e4");
        String moved = "MOVED|R00000001|e2e4|rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1|600000|600000";
        assertEquals(List.of(moved), alice.lines());
        assertEquals(List.of(moved), bob.lines());

        world.send(alice, "MOVE|" + ROOM + "|d2d4");
        assertEquals("MOVE_REJECTED|R00000001|NOT_YOUR_TURN", alice.last());
        assertEquals(1, bob.lines().size(), "a rejected move goes only to the player who sent it");

        world.send(bob, "MOVE|" + ROOM + "|e7e4");
        assertEquals("MOVE_REJECTED|R00000001|ILLEGAL_MOVE", bob.last());
        world.clock.advance(java.time.Duration.ofMillis(4_321)); // black thinks 4.321 s
        world.send(bob, "MOVE|" + ROOM + "|e7e5");
        assertEquals("MOVED|R00000001|e7e5|rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2|600000|595679",
                alice.last(), "black's time is taken off black's clock");
        assertEquals(SessionState.PLAYING, world.state(alice));
    }

    @Test
    void blackMovesFirstIsNotYourTurn() {
        startGame("RANDOM");
        world.send(bob, "MOVE|" + ROOM + "|e7e5");
        assertEquals(List.of("MOVE_REJECTED|R00000001|NOT_YOUR_TURN"), bob.lines());
    }

    @Test
    void checkmateEndsTheGame() {
        startGame("RANDOM");
        world.send(alice, "MOVE|" + ROOM + "|f2f3");
        world.send(bob, "MOVE|" + ROOM + "|e7e5");
        world.send(alice, "MOVE|" + ROOM + "|g2g4");
        TestWorld.clearAll(alice, bob, carol);
        world.send(bob, "MOVE|" + ROOM + "|d8h4");
        assertEquals(3, alice.lines().size());
        assertEquals("GAME_OVER|R00000001|BLACK_WIN|CHECKMATE|0", alice.lines().get(1), "MOVED first, then GAME_OVER");
        assertEquals("GAME_OVER|R00000001|BLACK_WIN|CHECKMATE|0", bob.lastOf("GAME_OVER"));
        assertEquals(SessionState.IDLE, world.state(alice));
        assertEquals(List.of("ONLINE_LIST|2|1001:alice:1200:IDLE:Y|1002:bob:1450:IDLE:Y"), carol.lines());
        world.send(alice, "MOVE|" + ROOM + "|e2e4");
        assertEquals("ERROR|INVALID_STATE|MOVE", alice.last(), "game is over");
    }

    @Test
    void rankedCheckmateChangesRatings() {
        startGame("RANKED");
        world.send(alice, "MOVE|" + ROOM + "|f2f3");
        world.send(bob, "MOVE|" + ROOM + "|e7e5");
        world.send(alice, "MOVE|" + ROOM + "|g2g4");
        world.send(bob, "MOVE|" + ROOM + "|d8h4");
        assertEquals("GAME_OVER|R00000001|BLACK_WIN|CHECKMATE|-6", alice.lastOf("GAME_OVER"));
        assertEquals("GAME_OVER|R00000001|BLACK_WIN|CHECKMATE|+6", bob.lastOf("GAME_OVER"));
    }

    @Test
    void repetitionEndsInADraw() {
        startGame("RANDOM");
        String[] moves = {"g1f3", "g8f6", "f3g1", "f6g8", "g1f3", "g8f6", "f3g1", "f6g8"};
        for (int i = 0; i < moves.length; i++) {
            world.send(i % 2 == 0 ? alice : bob, "MOVE|" + ROOM + "|" + moves[i]);
        }
        assertEquals("GAME_OVER|R00000001|DRAW|DRAW_RULE|0", alice.lastOf("GAME_OVER"));
    }

    @Test
    void movingWhileTheOpponentOffersADrawDeclinesIt() {
        startGame("RANDOM");
        world.send(bob, "OFFER_DRAW|" + ROOM);
        TestWorld.clearAll(alice, bob);
        world.send(alice, "MOVE|" + ROOM + "|e2e4");
        assertEquals(List.of(
                "MOVED|R00000001|e2e4|rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1|600000|600000",
                "DRAW_DECLINED|R00000001"), bob.lines());
        assertEquals(1, alice.lines().size());
        world.send(alice, "ACCEPT_DRAW|" + ROOM);
        assertEquals("ERROR|INVALID_STATE|ACCEPT_DRAW", alice.last(), "the offer is gone");
    }

    @Test
    void ownOfferStaysAfterOwnMove() {
        startGame("RANDOM");
        world.send(alice, "OFFER_DRAW|" + ROOM);
        world.send(alice, "MOVE|" + ROOM + "|e2e4");
        TestWorld.clearAll(alice, bob);
        world.send(bob, "ACCEPT_DRAW|" + ROOM);
        assertEquals("GAME_OVER|R00000001|DRAW|AGREED|0", bob.lastOf("GAME_OVER"));
    }

    @Test
    void afterTheGameBothCanPlayAgain() {
        startGame("RANDOM");
        world.send(bob, "RESIGN|" + ROOM);
        world.send(bob, "FIND_MATCH|RANDOM");
        world.send(alice, "FIND_MATCH|RANDOM");
        world.advanceRandomWindow();
        assertEquals("MATCH_FOUND|R00000002|WHITE|alice|1200|RANDOM|600", bob.lastOf("MATCH_FOUND"), "same two players, new room id");
    }

    // ---------------- chess clock (C2, F1, F2) ----------------

    private void play(FakeSink player, String move) {
        world.send(player, "MOVE|" + ROOM + "|" + move);
    }

    @Test
    void firstMoveOfWhiteIsNotTimedThenBlacksClockRuns() { // test guide K2
        startGame("RANDOM");
        world.clock.advanceSeconds(10);
        play(alice, "e2e4");
        assertEquals(List.of("MOVED|R00000001|e2e4|rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1|600000|600000"),
                alice.lines());
        world.clock.advanceSeconds(7);
        assertEquals(593_000, world.session(alice).room().millisLeft(hust.chess.common.protocol.Values.Colour.BLACK));
        assertEquals(600_000, world.session(alice).room().millisLeft(hust.chess.common.protocol.Values.Colour.WHITE));
    }

    @Test
    void noFirstMoveIn30SecondsAbortsTheGame() { // test guide K5
        startGame("RANDOM");
        world.clock.advanceSeconds(29);
        assertEquals(List.of(), alice.lines());
        world.clock.advanceSeconds(1);
        assertEquals(List.of("GAME_OVER|R00000001|ABORTED|NO_FIRST_MOVE|0", "ONLINE_LIST|2|K7X2:carol:1500:IDLE:Y|1002:bob:1450:IDLE:N"),
                alice.lines());
        assertEquals("GAME_OVER|R00000001|ABORTED|NO_FIRST_MOVE|0", bob.lastOf("GAME_OVER"));
        assertEquals(SessionState.IDLE, world.state(alice));
        assertEquals(0, world.lobby.roomCount());
        assertEquals(List.of(), world.users.games(), "an aborted game is not saved");
    }

    @Test
    void abortedRankedGameChangesNoRating() {
        startGame("RANKED");
        world.clock.advanceSeconds(30);
        assertEquals("GAME_OVER|R00000001|ABORTED|NO_FIRST_MOVE|0", alice.lastOf("GAME_OVER"));
        assertEquals(1450, world.users.findById("1002").orElseThrow().rating());
    }

    @Test
    void firstMoveJustInTimeKeepsTheGame() {
        startGame("RANDOM");
        world.clock.advance(java.time.Duration.ofMillis(29_999));
        play(alice, "e2e4");
        world.clock.advanceSeconds(60);
        assertEquals(List.of(), alice.linesOf("GAME_OVER"), "the 30-second timer was stopped");
    }

    /**
     * A client so fast that its first MOVE is handled (on its reader thread) while the Lobby is still in
     * startGame, right after MATCH_FOUND was queued: black's clock must run all the same.
     */
    @Test
    void firstMoveRightAfterMatchFoundStillStartsBlacksClock() {
        List<String> dungLines = new java.util.concurrent.CopyOnWriteArrayList<>();
        hust.chess.server.net.MessageSink fastDung = new hust.chess.server.net.MessageSink() {
            @Override
            public void send(hust.chess.common.protocol.Message message) {
                dungLines.add(hust.chess.common.protocol.MessageCodec.encodeServerMessage(message));
                if (message.type() == hust.chess.common.protocol.MessageType.MATCH_FOUND) {
                    world.dispatcher.onMessage(this, hust.chess.common.protocol.Messages.move(message.field(0), "e2e4"));
                }
            }

            @Override
            public void close() {
            }
        };
        world.dispatcher.onConnected(fastDung);
        world.dispatcher.onMessage(fastDung, hust.chess.common.protocol.Messages.login("dung", "secret4"));
        world.dispatcher.onMessage(fastDung, hust.chess.common.protocol.Messages.findMatch(
                hust.chess.common.protocol.Values.MatchMode.RANDOM));
        world.send(bob, "FIND_MATCH|RANDOM");
        world.clock.advance(java.time.Duration.ofMillis(500));
        assertEquals("MATCH_FOUND|R00000001|WHITE|bob|1450|RANDOM|600", dungLines.stream()
                .filter(l -> l.startsWith("MATCH_FOUND")).findFirst().orElseThrow());
        assertEquals(1, bob.linesOf("MOVED").size(), "e2e4 was played at once");
        world.clock.advanceSeconds(600);
        assertEquals("GAME_OVER|R00000001|WHITE_WIN|TIMEOUT|0", bob.lastOf("GAME_OVER"),
                "black's 10 minutes ran out: the first-move timer must not replace black's clock");
    }

    @Test
    void sideToMoveRunsOutOfTimeAndLosesAtOnce() { // test guide K3 with the full clock
        startGame("RANDOM");
        play(alice, "e2e4");
        TestWorld.clearAll(alice, bob, carol);
        world.clock.advance(java.time.Duration.ofMillis(599_999));
        assertEquals(List.of(), bob.lines());
        world.clock.advance(java.time.Duration.ofMillis(1));
        assertEquals("GAME_OVER|R00000001|WHITE_WIN|TIMEOUT|0", alice.lastOf("GAME_OVER"));
        assertEquals("GAME_OVER|R00000001|WHITE_WIN|TIMEOUT|0", bob.lastOf("GAME_OVER"));
        assertEquals(SessionState.IDLE, world.state(bob));
        play(bob, "e7e5");
        assertEquals("ERROR|INVALID_STATE|MOVE", bob.last(), "test guide K4: the game is over");
    }

    @Test
    void timeAddsUpOverSeveralMoves() {
        startGame("RANDOM");
        play(alice, "e2e4");
        world.clock.advanceSeconds(100);
        play(bob, "e7e5");                       // black 500 s left
        world.clock.advanceSeconds(200);
        play(alice, "g1f3");                     // white 400 s left
        assertEquals("400000|500000", alice.last().substring(alice.last().lastIndexOf('|', alice.last().lastIndexOf('|') - 1) + 1));
        world.clock.advanceSeconds(499);
        assertEquals(List.of(), alice.linesOf("GAME_OVER"));
        world.clock.advanceSeconds(1);
        assertEquals("GAME_OVER|R00000001|WHITE_WIN|TIMEOUT|0", alice.lastOf("GAME_OVER"));
    }

    @Test
    void rejectedMoveDoesNotStopTheClock() {
        startGame("RANDOM");
        play(alice, "e2e4");
        world.clock.advanceSeconds(300);
        play(bob, "e7e4"); // illegal
        world.clock.advanceSeconds(300);
        assertEquals("GAME_OVER|R00000001|WHITE_WIN|TIMEOUT|0", bob.lastOf("GAME_OVER"));
    }

    @Test
    void rankedTimeoutCountsLikeALoss() {
        startGame("RANKED");
        play(alice, "e2e4");
        world.clock.advanceSeconds(600);
        assertEquals("GAME_OVER|R00000001|WHITE_WIN|TIMEOUT|+26", alice.lastOf("GAME_OVER"));
        assertEquals("GAME_OVER|R00000001|WHITE_WIN|TIMEOUT|-26", bob.lastOf("GAME_OVER"));
    }

    @Test
    void shortClockFromTheConfig() { // test guide 9b: --clock=20
        world = new TestWorld(hust.chess.server.lobby.LobbyConfig.standard().withGameTimes(
                java.time.Duration.ofSeconds(20), java.time.Duration.ofSeconds(30)), true).withExampleAccounts();
        alice = world.login("alice", "secret1");
        bob = world.login("bob", "secret2");
        world.send(alice, "FIND_MATCH|RANDOM");
        world.send(bob, "FIND_MATCH|RANDOM");
        world.advanceRandomWindow();
        assertEquals("MATCH_FOUND|R00000001|WHITE|bob|1450|RANDOM|20", alice.lastOf("MATCH_FOUND"));
        world.clock.advanceSeconds(10);
        play(alice, "e2e4");
        assertEquals("MOVED|R00000001|e2e4|rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1|20000|20000",
                bob.last());
        world.clock.advanceSeconds(20);
        assertEquals("GAME_OVER|R00000001|WHITE_WIN|TIMEOUT|0", bob.lastOf("GAME_OVER"));
    }

    @Test
    void finishedGamesAreSavedWithBothRatingChanges() {
        startGame("RANKED");
        world.send(bob, "RESIGN|" + ROOM);
        GameRecord game = world.users.games().get(0);
        assertEquals(ROOM, game.room());
        assertEquals(hust.chess.common.protocol.Values.GameResult.WHITE_WIN, game.result());
        assertEquals(26, game.whiteChange());
        assertEquals(-26, game.blackChange());
        assertEquals(30_000, game.startedAt(), "MATCH_FOUND at t = 30 s");
    }
}
