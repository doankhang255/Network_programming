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

/** F1–F6 with the chesslib rules, Elo, ONLINE_LIST after the game. */
class GameRoomTest {

    private static final String ROOM = "1001-1002";

    private TestWorld world;
    private FakeSink alice; // white, 1200
    private FakeSink bob;   // black, 1450
    private FakeSink carol; // follows both

    @BeforeEach
    void setUp() {
        world = new TestWorld().withExampleAccounts();
        alice = world.login("alice", "secret1");
        bob = world.login("bob", "secret2");
        carol = world.login("carol", "secret3");
        world.send(carol, "ADD_FRIEND|1001");
        world.send(carol, "ADD_FRIEND|1002");
    }

    private void startGame(String mode) {
        world.send(alice, "FIND_MATCH|" + mode);
        world.send(bob, "FIND_MATCH|" + mode);
        if (mode.equals("RANKED")) {
            world.clock.advanceSeconds(30); // gap 250 fits alice's range after 30 s
        }
        assertEquals("MATCH_FOUND|" + ROOM + "|WHITE|bob|1450|" + mode, alice.last());
        TestWorld.clearAll(alice, bob, carol);
    }

    @Test
    void resignOpponentWinsBothBackToIdle() {
        startGame("RANDOM");
        world.send(bob, "RESIGN|" + ROOM);
        assertEquals(List.of("GAME_OVER|1001-1002|WHITE_WIN|RESIGN|0"), alice.lines());
        assertEquals(List.of("GAME_OVER|1001-1002|WHITE_WIN|RESIGN|0"), bob.lines());
        assertEquals(SessionState.IDLE, world.state(alice));
        assertEquals(SessionState.IDLE, world.state(bob));
        assertNull(world.session(alice).room());
        assertEquals(List.of("ONLINE_LIST|3|2|1001:alice:1200:IDLE|1002:bob:1450:IDLE"), carol.lines(),
                "one list for a follower of both players");
        assertEquals(0, world.lobby.roomCount());
    }

    @Test
    void messagesAfterTheEndAreInvalidAndGameOverIsNotSentTwice() {
        startGame("RANDOM");
        world.send(bob, "RESIGN|" + ROOM);
        world.send(alice, "RESIGN|" + ROOM);
        assertEquals("ERROR|INVALID_STATE|RESIGN", alice.last());
        assertEquals(1, bob.lines().size());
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
        fay.clear();
        world.send(eve, "OFFER_DRAW|e00a-f00b");
        assertEquals(List.of("DRAW_OFFERED|E00A-F00B"), fay.lines());
    }

    @Test
    void drawOfferedThenDeclined() {
        startGame("RANDOM");
        world.send(bob, "OFFER_DRAW|" + ROOM);
        assertEquals(List.of("DRAW_OFFERED|1001-1002"), alice.lines());
        assertEquals(List.of(), bob.lines(), "the player who offers gets nothing");
        world.send(alice, "DECLINE_DRAW|" + ROOM);
        assertEquals(List.of("DRAW_DECLINED|1001-1002"), bob.lines());
        assertEquals(1, alice.lines().size(), "the player who refuses gets nothing");
        assertEquals(SessionState.PLAYING, world.state(alice));
    }

    @Test
    void drawAccepted() {
        startGame("RANDOM");
        world.send(alice, "OFFER_DRAW|" + ROOM);
        world.send(bob, "ACCEPT_DRAW|" + ROOM);
        assertEquals("GAME_OVER|1001-1002|DRAW|AGREED|0", alice.last());
        assertEquals("GAME_OVER|1001-1002|DRAW|AGREED|0", bob.last());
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
        world.send(bob, "OFFER_DRAW|" + ROOM);
        assertEquals("ERROR|INVALID_STATE|OFFER_DRAW", bob.last(), "the opponent's offer is waiting for bob");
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
        assertEquals("DRAW_OFFERED|1001-1002", alice.last(), "bob still has his own 3");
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
        assertEquals("GAME_OVER|1001-1002|DRAW|AGREED|0", bob.last(), "third offer was allowed");
    }

    @Test
    void lostConnectionWhilePlayingLosesAndEverybodyGetsTheNewTotalOnce() {
        startGame("RANDOM");
        Session bobSession = world.session(bob);
        world.disconnect(bob);
        assertEquals(List.of("GAME_OVER|1001-1002|WHITE_WIN|DISCONNECT|0", "ONLINE_LIST|2|0"), alice.lines());
        assertEquals(List.of("ONLINE_LIST|2|1|1001:alice:1200:IDLE"), carol.lines(), "once, with alice IDLE and bob gone");
        assertEquals(SessionState.IDLE, world.state(alice));
        assertEquals(SessionState.DISCONNECTED, bobSession.state());
        assertEquals(0, world.lobby.roomCount());
    }

    @Test
    void rankedGameChangesRatingsWithElo() {
        startGame("RANKED");
        world.disconnect(bob);
        assertEquals("GAME_OVER|1001-1002|WHITE_WIN|DISCONNECT|+26", alice.lines().get(0));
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
        assertEquals("GAME_OVER|1001-1002|DRAW|AGREED|+10", alice.last());
        assertEquals("GAME_OVER|1001-1002|DRAW|AGREED|-10", bob.last());
    }

    @Test
    void rankedResignExample() {
        startGame("RANKED");
        world.send(alice, "RESIGN|" + ROOM);
        assertEquals("GAME_OVER|1001-1002|BLACK_WIN|RESIGN|-6", alice.last());
        assertEquals("GAME_OVER|1001-1002|BLACK_WIN|RESIGN|+6", bob.last());
    }

    @Test
    void inviteGamesAreUnrated() {
        world.send(alice, "ADD_FRIEND|1002");
        world.send(alice, "INVITE|1002");
        world.send(bob, "ACCEPT_INVITE|1001");
        alice.clear();
        world.send(bob, "RESIGN|" + ROOM);
        assertEquals(List.of("GAME_OVER|1001-1002|WHITE_WIN|RESIGN|0", "ONLINE_LIST|3|1|1002:bob:1450:IDLE"), alice.lines());
        assertEquals(1200, world.session(alice).rating());
    }

    @Test
    void movesLikeTheExampleSession() {
        startGame("RANDOM");
        world.send(alice, "MOVE|" + ROOM + "|e2e4");
        String moved = "MOVED|1001-1002|e2e4|rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1|BLACK";
        assertEquals(List.of(moved), alice.lines());
        assertEquals(List.of(moved), bob.lines());

        world.send(alice, "MOVE|" + ROOM + "|d2d4");
        assertEquals("MOVE_REJECTED|1001-1002|NOT_YOUR_TURN", alice.last());
        assertEquals(1, bob.lines().size(), "a rejected move goes only to the player who sent it");

        world.send(bob, "MOVE|" + ROOM + "|e7e4");
        assertEquals("MOVE_REJECTED|1001-1002|ILLEGAL_MOVE", bob.last());
        world.send(bob, "MOVE|" + ROOM + "|e7e5");
        assertEquals("MOVED|1001-1002|e7e5|rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2|WHITE", alice.last());
        assertEquals(SessionState.PLAYING, world.state(alice));
    }

    @Test
    void blackMovesFirstIsNotYourTurn() {
        startGame("RANDOM");
        world.send(bob, "MOVE|" + ROOM + "|e7e5");
        assertEquals(List.of("MOVE_REJECTED|1001-1002|NOT_YOUR_TURN"), bob.lines());
    }

    @Test
    void checkmateEndsTheGame() {
        startGame("RANDOM");
        world.send(alice, "MOVE|" + ROOM + "|f2f3");
        world.send(bob, "MOVE|" + ROOM + "|e7e5");
        world.send(alice, "MOVE|" + ROOM + "|g2g4");
        TestWorld.clearAll(alice, bob, carol);
        world.send(bob, "MOVE|" + ROOM + "|d8h4");
        assertEquals(2, alice.lines().size());
        assertEquals("GAME_OVER|1001-1002|BLACK_WIN|CHECKMATE|0", alice.lines().get(1), "MOVED first, then GAME_OVER");
        assertEquals("GAME_OVER|1001-1002|BLACK_WIN|CHECKMATE|0", bob.last());
        assertEquals(SessionState.IDLE, world.state(alice));
        assertEquals(List.of("ONLINE_LIST|3|2|1001:alice:1200:IDLE|1002:bob:1450:IDLE"), carol.lines());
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
        assertEquals("GAME_OVER|1001-1002|BLACK_WIN|CHECKMATE|-6", alice.last());
        assertEquals("GAME_OVER|1001-1002|BLACK_WIN|CHECKMATE|+6", bob.last());
    }

    @Test
    void repetitionEndsInADraw() {
        startGame("RANDOM");
        String[] moves = {"g1f3", "g8f6", "f3g1", "f6g8", "g1f3", "g8f6", "f3g1", "f6g8"};
        for (int i = 0; i < moves.length; i++) {
            world.send(i % 2 == 0 ? alice : bob, "MOVE|" + ROOM + "|" + moves[i]);
        }
        assertEquals("GAME_OVER|1001-1002|DRAW|DRAW_RULE|0", alice.last());
    }

    @Test
    void movingWhileTheOpponentOffersADrawDeclinesIt() {
        startGame("RANDOM");
        world.send(bob, "OFFER_DRAW|" + ROOM);
        TestWorld.clearAll(alice, bob);
        world.send(alice, "MOVE|" + ROOM + "|e2e4");
        assertEquals(List.of(
                "MOVED|1001-1002|e2e4|rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1|BLACK",
                "DRAW_DECLINED|1001-1002"), bob.lines());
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
        assertEquals("GAME_OVER|1001-1002|DRAW|AGREED|0", bob.last());
    }

    @Test
    void afterTheGameBothCanPlayAgain() {
        startGame("RANDOM");
        world.send(bob, "RESIGN|" + ROOM);
        world.send(bob, "FIND_MATCH|RANDOM");
        world.send(alice, "FIND_MATCH|RANDOM");
        assertEquals("MATCH_FOUND|1002-1001|WHITE|alice|1200|RANDOM", bob.last(), "same two players, room reused safely");
    }
}
