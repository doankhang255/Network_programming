package hust.chess.client.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hust.chess.common.protocol.Values.Colour;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The client's board copy: read from the FEN of MOVED, used to draw and to help click a move. */
class LocalBoardTest {

    @Test
    void startPosition() {
        LocalBoard board = new LocalBoard();
        assertEquals(Colour.WHITE, board.sideToMove());
        assertEquals(new LocalBoard.PieceOnSquare(Colour.WHITE, 'K'), board.pieceAt(4, 0));
        assertEquals(new LocalBoard.PieceOnSquare(Colour.BLACK, 'Q'), board.pieceAt(3, 7));
        assertNull(board.pieceAt(4, 3));
    }

    @Test
    void loadsTheFenOfMoved() {
        LocalBoard board = new LocalBoard();
        board.load("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1");
        assertEquals(Colour.BLACK, board.sideToMove());
        assertEquals(new LocalBoard.PieceOnSquare(Colour.WHITE, 'P'), board.pieceAt(4, 3));
        assertNull(board.pieceAt(4, 1));
    }

    @Test
    void targetsOfAPawnAndAKnight() {
        LocalBoard board = new LocalBoard();
        List<int[]> pawn = board.targetsFrom(4, 1);
        assertEquals(2, pawn.size()); // e3, e4
        assertEquals(2, board.targetsFrom(6, 0).size()); // g1: f3, h3
        assertTrue(board.targetsFrom(4, 6).isEmpty(), "black cannot move: white to play");
    }

    @Test
    void promotionIsDetected() {
        LocalBoard board = new LocalBoard();
        board.load("8/4P3/8/8/8/8/k7/4K3 w - - 0 1");
        assertTrue(board.isPromotion(4, 6, 4, 7));
        assertFalse(board.isPromotion(4, 0, 4, 1));
        assertEquals("e7e8q", LocalBoard.uci(4, 6, 4, 7, 'Q'));
    }

    @Test
    void checkedKing() {
        LocalBoard board = new LocalBoard();
        assertNull(board.checkedKing());
        board.load("rnb1kbnr/pppp1ppp/8/4p3/6Pq/5P2/PPPPP2P/RNBQKBNR w KQkq - 1 3"); // fool's mate
        int[] king = board.checkedKing();
        assertEquals(4, king[0]);
        assertEquals(0, king[1]);
    }

    @Test
    void squareNames() {
        assertEquals("e2", LocalBoard.name(4, 1));
        assertEquals(7, LocalBoard.parse("h8")[0]);
        assertEquals(7, LocalBoard.parse("h8")[1]);
    }
}
