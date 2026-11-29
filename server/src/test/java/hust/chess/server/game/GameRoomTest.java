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

/** F2–F6 (no chess rules needed), Elo, ONLINE_LIST after the game, MOVE still TODO. */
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
    void moveIsStillTodo() {
        startGame("RANDOM");
        world.send(alice, "MOVE|" + ROOM + "|e2e4");
        // TODO(member 2): MOVED / MOVE_REJECTED once ChessRules (chesslib) exists
        assertEquals(List.of("ERROR|INVALID_STATE|MOVE"), alice.lines());
        assertEquals(List.of(), bob.lines());
        assertEquals(SessionState.PLAYING, world.state(alice));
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
