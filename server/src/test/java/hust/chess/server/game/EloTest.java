package hust.chess.server.game;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** K = 32; numbers from the examples of the full message list (alice 1200, bob 1450). */
class EloTest {

    @Test
    void examplesOfTheMessageList() {
        assertEquals(26, Elo.change(1200, 1450, 1), "alice beats bob: +26");
        assertEquals(10, Elo.change(1200, 1450, 0.5), "draw: alice +10, bob -10");
        assertEquals(-6, Elo.change(1200, 1450, 0), "alice loses: -6, bob +6");
    }

    @Test
    void equalRatings() {
        assertEquals(16, Elo.change(1500, 1500, 1));
        assertEquals(0, Elo.change(1500, 1500, 0.5));
        assertEquals(-16, Elo.change(1500, 1500, 0));
    }

    @Test
    void beatingAStrongerPlayerGivesMore() {
        assertEquals(true, Elo.change(1200, 1600, 1) > Elo.change(1600, 1200, 1));
    }
}
