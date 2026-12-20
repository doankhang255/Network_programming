package hust.chess.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hust.chess.server.auth.IdGenerator;
import hust.chess.server.auth.InMemoryUserStore;
import hust.chess.server.lobby.LobbyConfig;
import hust.chess.server.session.SessionState;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * "Hướng dẫn test từng message" (30/11/2026), every step in the same order, with the same server options
 * ({@code --scan=1 --widen=2 --match-timeout=12 --invite-timeout=6 --first-move=120}, section 9b: {@code --clock=20})
 * and the same test accounts. The fake clock replaces the waiting. Each assertion message is the step code (A1, D8…).
 *
 * <p>Terminals: T2 khang (1001, 1500), T3 alice (registered here, id NQ1M as in the guide), T4 minh (1002, 1450),
 * T5 lan (1003, 1200). The first player (longer waiting / inviter) plays white.
 */
class TestGuideScenarioTest {

    private static final String E4 = "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1";

    private TestWorld world;
    private FakeSink t2;
    private FakeSink t3;
    private FakeSink t4;
    private FakeSink t5;

    private static LobbyConfig guideConfig(int clockSeconds, int firstMoveSeconds) {
        return new LobbyConfig(Duration.ofSeconds(1), Duration.ofSeconds(2), Duration.ofSeconds(12), Duration.ofSeconds(6),
                Duration.ofSeconds(clockSeconds), Duration.ofSeconds(firstMoveSeconds));
    }

    @BeforeEach
    void setUp() {
        world = new TestWorld(InMemoryUserStore.withTestAccounts(IdGenerator.of("NQ1M")), guideConfig(600, 120), true);
        t2 = world.connect();
        t3 = world.connect();
        t4 = world.connect();
        t5 = world.connect();
    }

    private void clear() {
        TestWorld.clearAll(t2, t3, t4, t5);
    }

    /** Sends a line and checks everything the sender got. */
    private void step(String code, FakeSink from, String line, String... expected) {
        clear();
        world.send(from, line);
        assertEquals(List.of(expected), from.lines(), code);
    }

    private void play(String code, FakeSink from, String room, String move) {
        world.send(from, "MOVE|" + room + "|" + move);
        assertTrue(from.last().startsWith("MOVED|") || from.last().startsWith("ONLINE_LIST|"), code + " " + move + ": " + from.last());
    }

    // ===================================================================== 3. A, 4. G, 5. B, 6. D, 7. F

    @Test
    void sectionsAccountErrorsFriendsInvitationsGame() {
        // ---------------- 3. A – Tài khoản
        step("A1", t2, "LOGIN|khang|123456", "LOGIN_OK|1500|1001", "ONLINE_LIST|0");
        step("A2", t3, "REGISTER|al|secret1", "REGISTER_FAIL|INVALID_USERNAME");
        step("A3", t3, "REGISTER|alice|abc", "REGISTER_FAIL|INVALID_PASSWORD");
        step("A4", t3, "REGISTER|alice|secret1|1009", "ERROR|BAD_FORMAT|REGISTER");
        step("A5", t3, "REGISTER|khang|secret1", "REGISTER_FAIL|USERNAME_TAKEN");
        step("A5b", t3, "REGISTER|KHANG|secret1", "REGISTER_FAIL|USERNAME_TAKEN");
        step("A6", t3, "REGISTER|alice|secret1", "REGISTER_OK|NQ1M");
        assertEquals(SessionState.CONNECTED, world.state(t3), "A6: still not logged in");
        step("A7", t3, "LOGIN|alice|sai1", "LOGIN_FAIL|WRONG_CREDENTIALS");
        step("A8", t3, "LOGIN|alice|secret1", "LOGIN_OK|1200|NQ1M", "ONLINE_LIST|1|1001:khang:1500:IDLE:N");
        assertEquals(List.of("ONLINE_LIST|1|NQ1M:alice:1200:IDLE:N"), t2.lines(), "A8 T2");
        step("A10", t4, "LOGIN|khang|123456", "LOGIN_FAIL|ALREADY_ONLINE");
        assertEquals(SessionState.CONNECTED, world.state(t4), "A10: T4 stays open for minh");

        // ---------------- 4. G – Dòng sai (T3, alice IDLE)
        step("G1", t3, "HELLO", "ERROR|BAD_FORMAT|HELLO");
        step("G2", t3, "REGISTER|alice", "ERROR|BAD_FORMAT|REGISTER");
        step("G3", t3, "FIND_MATCH|ABC", "ERROR|BAD_FORMAT|FIND_MATCH");
        step("G4", t3, "", "ERROR|BAD_FORMAT|");
        step("G5", t3, "LOGIN|alice|secret1", "ERROR|INVALID_STATE|LOGIN");
        step("G6", t3, "MOVE|R00000001|e2e4", "ERROR|INVALID_STATE|MOVE");
        step("G7", t3, "CANCEL_MATCH", "ERROR|INVALID_STATE|CANCEL_MATCH");
        assertEquals(List.of(), t2.lines(), "G: errors go only to the sender");
        assertEquals(SessionState.IDLE, world.state(t3), "G: the state does not change");

        // ---------------- 5. B – Bạn bè, xếp hạng
        step("B1", t3, "ADD_FRIEND|1001", "FRIEND_SENT|1001");
        assertEquals(List.of("FRIEND_REQUEST|NQ1M|alice"), t2.lines());
        step("B1a", t2, "ACCEPT_FRIEND|NQ1M", "ADD_FRIEND_OK|NQ1M|alice", "ONLINE_LIST|1|NQ1M:alice:1200:IDLE:Y");
        step("B2", t3, "ADD_FRIEND|9999", "ADD_FRIEND_FAIL|USER_NOT_FOUND");
        step("B3", t3, "ADD_FRIEND|NQ1M", "ADD_FRIEND_FAIL|SELF_TARGET");
        step("B4", t3, "ADD_FRIEND|1001", "ADD_FRIEND_FAIL|ALREADY_FRIEND");
        step("B5", t3, "ADD_FRIEND|1004", "FRIEND_SENT|1004");
        step("B6", t2, "ADD_FRIEND|NQ1M", "ADD_FRIEND_FAIL|ALREADY_FRIEND");
        step("B7", t3, "LEADERBOARD", "LEADERBOARD|6|6|1:1005:binh:1610|2:1001:khang:1500|3:1002:minh:1450"
                + "|4:1004:anh:1320|5:1003:lan:1200|6:NQ1M:alice:1200");

        // ---------------- 6. D – Mời chơi
        step("D1", t3, "INVITE|9999", "INVITE_FAIL|USER_NOT_FOUND");
        step("D2", t3, "INVITE|NQ1M", "INVITE_FAIL|SELF_TARGET");
        step("D3", t3, "INVITE|1002", "INVITE_FAIL|NOT_FRIEND"); // minh: not added by alice
        step("D4", t3, "INVITE|1004", "INVITE_FAIL|NOT_FRIEND");
        step("D5", t3, "INVITE|1001", "INVITE_OK|1001");
        assertEquals(List.of("INVITED|NQ1M|alice"), t2.lines(), "D5 T2");
        step("D6", t3, "INVITE|1001", "INVITE_FAIL|INVITE_PENDING");
        step("D7", t2, "DECLINE_INVITE|NQ1M");
        assertEquals(List.of("INVITE_DECLINED|1001"), t3.lines(), "D7 T3");
        clear();
        world.send(t3, "INVITE|1001");
        world.clock.advanceSeconds(5);
        assertEquals(List.of("INVITE_OK|1001"), t3.lines(), "D8: not expired after 5 s");
        world.clock.advanceSeconds(1);
        assertEquals(List.of("INVITE_OK|1001", "INVITE_EXPIRED|1001|TIMEOUT"), t3.lines(), "D8 T3");
        assertEquals(List.of("INVITED|NQ1M|alice", "INVITE_EXPIRED|NQ1M|TIMEOUT"), t2.lines(), "D8 T2");
        step("D9", t2, "ACCEPT_INVITE|NQ1M", "ERROR|INVALID_STATE|ACCEPT_INVITE");
        clear();
        world.send(t3, "INVITE|1001");
        world.send(t2, "ACCEPT_INVITE|NQ1M");
        String room = "R00000001"; // alice invited: white
        assertEquals(List.of("INVITE_OK|1001", "MATCH_FOUND|" + room + "|WHITE|khang|1500|INVITE|600",
                "ONLINE_LIST|1|1001:khang:1500:PLAYING:Y"), t3.lines(), "D10 T3");
        assertEquals(List.of("INVITED|NQ1M|alice", "MATCH_FOUND|" + room + "|BLACK|alice|1200|INVITE|600",
                "ONLINE_LIST|1|NQ1M:alice:1200:PLAYING:Y"), t2.lines(), "D10 T2");

        // ---------------- 7. F – Ván cờ (W = alice / T3, B = khang / T2)
        FakeSink w = t3;
        FakeSink b = t2;
        String moved1 = "MOVED|" + room + "|e2e4|" + E4 + "|600000|600000";
        step("F1", w, "MOVE|" + room + "|e2e4", moved1);
        assertEquals(List.of(moved1), b.lines(), "F1 B");
        step("F2", w, "MOVE|" + room + "|d2d4", "MOVE_REJECTED|" + room + "|NOT_YOUR_TURN");
        assertEquals(List.of(), b.lines(), "F2: B gets nothing");
        step("F3", b, "MOVE|" + room + "|e7e4", "MOVE_REJECTED|" + room + "|ILLEGAL_MOVE");
        step("F4", b, "MOVE|" + room + "|z9", "ERROR|BAD_FORMAT|MOVE");
        world.clock.advance(Duration.ofMillis(7_250)); // black thinks from F1 to F5
        clear();
        world.send(b, "MOVE|" + room + "|e7e5");
        assertTrue(b.last().endsWith(" w KQkq - 0 2|600000|592750"), "F5: black's time is taken off: " + b.last());
        step("F6", w, "OFFER_DRAW|" + room);
        assertEquals(List.of("DRAW_OFFERED|" + room), b.lines(), "F6 B");
        step("F7", w, "OFFER_DRAW|" + room, "ERROR|INVALID_STATE|OFFER_DRAW");
        step("F8", b, "DECLINE_DRAW|" + room);
        assertEquals(List.of("DRAW_DECLINED|" + room), w.lines(), "F8 W");
        clear();
        world.send(w, "OFFER_DRAW|" + room);
        world.send(w, "MOVE|" + room + "|g1f3");
        world.send(b, "MOVE|" + room + "|b8c6");
        assertEquals("DRAW_DECLINED|" + room, w.last(), "F9: a move of the opponent declines the offer");
        step("F10", t3, "LOGOUT", "ERROR|INVALID_STATE|LOGOUT");
        step("F11", b, "RESIGN|" + room, "GAME_OVER|" + room + "|WHITE_WIN|RESIGN|0",
                "ONLINE_LIST|1|NQ1M:alice:1200:IDLE:Y");
        assertEquals(List.of("GAME_OVER|" + room + "|WHITE_WIN|RESIGN|0", "ONLINE_LIST|1|1001:khang:1500:IDLE:Y"),
                w.lines(), "F11 W");
        step("F12", b, "RESIGN|" + room, "ERROR|INVALID_STATE|RESIGN");

        // ---------------- 7. other endings: T3 then T2 FIND_MATCH|RANDOM (alice waits longer: white)
        playGame("checkmate", "GAME_OVER|R00000002|WHITE_WIN|CHECKMATE|0",
                "e2e4 e7e5 f1c4 b8c6 d1h5 g8f6 h5f7");
        playGame("stalemate", "GAME_OVER|R00000003|DRAW|STALEMATE|0",
                "e2e3 a7a5 d1h5 a8a6 h5a5 h7h5 h2h4 a6h6 a5c7 f7f6 c7d7 e8f7 d7b7 d8d3 b7b8 d3h7 b8c8 f7g6 c8e6");
        playGame("repetition", "GAME_OVER|R00000004|DRAW|DRAW_RULE|0",
                "g1f3 g8f6 f3g1 f6g8 g1f3 g8f6 f3g1 f6g8");

        // ---------------- 8. C – Ghép trận
        world.send(t4, "LOGIN|minh|123456");
        world.send(t5, "LOGIN|lan|123456");
        step("C1", t3, "FIND_MATCH|RANDOM", "FIND_MATCH_OK|RANDOM",
                "ONLINE_LIST|3|1001:khang:1500:IDLE:Y|1003:lan:1200:IDLE:N|1002:minh:1450:IDLE:N");
        assertTrue(t2.last().contains("NQ1M:alice:1200:SEARCHING:Y"), "C1 T2: " + t2.last());
        assertTrue(t4.last().contains("NQ1M:alice:1200:SEARCHING:N"), "C1 T4: " + t4.last());
        step("C2", t3, "CANCEL_MATCH", "CANCEL_MATCH_OK",
                "ONLINE_LIST|3|1001:khang:1500:IDLE:Y|1003:lan:1200:IDLE:N|1002:minh:1450:IDLE:N");
        assertTrue(t2.last().contains("NQ1M:alice:1200:IDLE:Y"), "C2 T2");
        step("C3", t3, "CANCEL_MATCH", "ERROR|INVALID_STATE|CANCEL_MATCH");
        clear();
        world.send(t5, "FIND_MATCH|RANKED");
        world.clock.advanceSeconds(11);
        assertEquals(List.of(), t5.linesOf("MATCH_TIMEOUT"), "C4: not yet");
        world.clock.advanceSeconds(1);
        assertEquals(List.of("FIND_MATCH_OK|RANKED", "MATCH_TIMEOUT|RANKED"), t5.withoutOnlineLists(), "C4");
        clear();
        world.send(t2, "FIND_MATCH|RANKED");
        world.send(t4, "FIND_MATCH|RANKED");
        assertEquals("MATCH_FOUND|R00000005|WHITE|minh|1450|RANKED|600", t2.lastOf("MATCH_FOUND"), "C5 T2 at once");
        assertEquals("MATCH_FOUND|R00000005|BLACK|khang|1500|RANKED|600", t4.lastOf("MATCH_FOUND"), "C5 T4");
        world.send(t5, "ADD_FRIEND|1001"); // INVITE needs a friend (NOT_FRIEND is checked before BUSY)
        world.send(t2, "ACCEPT_FRIEND|1003");
        t5.clear();
        step("C5b", t5, "INVITE|1001", "INVITE_FAIL|BUSY");
        clear();
        world.send(t2, "OFFER_DRAW|R00000005");
        world.send(t4, "ACCEPT_DRAW|R00000005");
        assertEquals("GAME_OVER|R00000005|DRAW|AGREED|-2", t2.lastOf("GAME_OVER"), "C6 T2");
        assertEquals("GAME_OVER|R00000005|DRAW|AGREED|+2", t4.lastOf("GAME_OVER"), "C6 T4");
        clear();
        world.send(t2, "LEADERBOARD");
        assertTrue(t2.last().contains(":1001:khang:1498") && t2.last().contains(":1002:minh:1452"), "C7 " + t2.last());
        clear();
        world.send(t5, "FIND_MATCH|RANKED");  // lan 1200
        world.send(t2, "FIND_MATCH|RANKED");  // khang 1498: gap 298
        world.clock.advanceSeconds(7);
        assertEquals(List.of(), t5.linesOf("MATCH_FOUND"), "C8: range 250 after 7 s");
        // range 300 from 8 s; the 1-second scan finds them at the next scan ("khoảng 8 giây")
        world.clock.advanceSeconds(2);
        assertEquals("MATCH_FOUND|R00000006|WHITE|khang|1498|RANKED|600", t5.lastOf("MATCH_FOUND"), "C8 after 8-9 s");
        clear();
        world.send(t2, "RESIGN|R00000006");
        String c9 = t2.lastOf("GAME_OVER");
        assertTrue(c9.startsWith("GAME_OVER|R00000006|WHITE_WIN|RESIGN|-") && !c9.endsWith("|0"), "C9 " + c9);

        // ---------------- 9. E – Thoát và mất kết nối
        clear();
        world.send(t5, "FIND_MATCH|RANDOM");
        world.send(t4, "FIND_MATCH|RANDOM");
        world.advanceRandomWindow();
        assertEquals("MATCH_FOUND|R00000007|BLACK|lan|" + world.session(t5).rating() + "|RANDOM|600",
                t4.lastOf("MATCH_FOUND"), "E1");
        clear();
        world.disconnect(t5);
        assertEquals("GAME_OVER|R00000007|BLACK_WIN|DISCONNECT|0", t4.lastOf("GAME_OVER"), "E2 T4");
        assertTrue(!t2.last().contains("lan") && !t3.last().contains("lan"), "E2: lan gone from the lists");
        clear();
        world.send(t4, "FIND_MATCH|RANDOM");
        world.send(t4, "LOGOUT");
        assertTrue(t4.isClosed(), "E3: closed, no LOGOUT_OK");
        assertEquals(List.of("FIND_MATCH_OK|RANDOM"), t4.withoutOnlineLists(), "E3 T4");
        assertTrue(!t2.last().contains("minh") && !t3.last().contains("minh"), "E3: minh gone from the lists");
        clear();
        world.send(t3, "INVITE|1001");
        world.send(t3, "LOGOUT");
        assertEquals(List.of("INVITED|NQ1M|alice", "INVITE_EXPIRED|NQ1M|LEFT"), t2.withoutOnlineLists(), "E4 T2");
    }

    /** One game started by FIND_MATCH|RANDOM (T3 first: white), the moves in turn, then the last line. */
    private void playGame(String name, String gameOver, String moves) {
        clear();
        world.send(t3, "FIND_MATCH|RANDOM");
        world.send(t2, "FIND_MATCH|RANDOM");
        world.advanceRandomWindow();
        String room = t3.lastOf("MATCH_FOUND").split("\\|")[1];
        String[] list = moves.split(" ");
        for (int i = 0; i < list.length; i++) {
            play(name, i % 2 == 0 ? t3 : t2, room, list[i]);
        }
        assertEquals(gameOver, t3.lastOf("GAME_OVER"), name + " (white)");
        assertEquals(gameOver, t2.lastOf("GAME_OVER"), name + " (black)");
    }

    // ===================================================================== 9b. clock (--clock=20, first move 30 s)

    @Test
    void sectionClock() {
        world = new TestWorld(InMemoryUserStore.withTestAccounts(), guideConfig(20, 30), true);
        t2 = world.login("khang", "123456");
        t4 = world.login("minh", "123456");
        world.send(t2, "FIND_MATCH|RANDOM");
        world.send(t4, "FIND_MATCH|RANDOM");
        world.advanceRandomWindow();
        assertEquals("MATCH_FOUND|R00000001|WHITE|minh|1450|RANDOM|20", t2.lastOf("MATCH_FOUND"), "K1 W");
        assertEquals("MATCH_FOUND|R00000001|BLACK|khang|1500|RANDOM|20", t4.lastOf("MATCH_FOUND"), "K1 B");
        world.clock.advanceSeconds(10);
        TestWorld.clearAll(t2, t4);
        world.send(t2, "MOVE|R00000001|e2e4");
        assertEquals(List.of("MOVED|R00000001|e2e4|" + E4 + "|20000|20000"), t4.lines(), "K2: first move not timed");
        world.clock.advance(Duration.ofMillis(19_999));
        assertEquals(List.of(), t4.linesOf("GAME_OVER"), "K3: 1 ms left");
        world.clock.advance(Duration.ofMillis(1));
        assertEquals("GAME_OVER|R00000001|WHITE_WIN|TIMEOUT|0", t4.lastOf("GAME_OVER"), "K3 B");
        assertEquals("GAME_OVER|R00000001|WHITE_WIN|TIMEOUT|0", t2.lastOf("GAME_OVER"), "K3 W");
        world.send(t4, "MOVE|R00000001|e7e5");
        assertEquals("ERROR|INVALID_STATE|MOVE", t4.last(), "K4");
        TestWorld.clearAll(t2, t4);
        world.send(t2, "FIND_MATCH|RANDOM");
        world.send(t4, "FIND_MATCH|RANDOM");
        world.advanceRandomWindow();
        world.clock.advanceSeconds(29);
        assertEquals(List.of(), t2.linesOf("GAME_OVER"), "K5: 29 s");
        world.clock.advanceSeconds(1);
        assertEquals("GAME_OVER|R00000002|ABORTED|NO_FIRST_MOVE|0", t2.lastOf("GAME_OVER"), "K5 W");
        assertEquals("GAME_OVER|R00000002|ABORTED|NO_FIRST_MOVE|0", t4.lastOf("GAME_OVER"), "K5 B");
    }
}
