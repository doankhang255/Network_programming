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

    @Test
    void sanForTheMoveList() {
        LocalBoard board = new LocalBoard();
        assertEquals("e4", board.san("e2e4"));
        assertEquals("Nf3", board.san("g1f3"));
        assertEquals("e2e5", board.san("e2e5"), "an illegal move stays as it was");
        assertEquals(Colour.WHITE, board.sideToMove(), "san() does not change the board");

        board.load("rnbqkbnr/ppp1pppp/8/3p4/4P3/8/PPPP1PPP/RNBQKBNR w KQkq d6 0 2");
        assertEquals("exd5", board.san("e4d5"));
        board.load("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1");
        assertEquals("O-O", board.san("e1g1"));
        assertEquals("O-O-O", board.san("e1c1"));
        board.load("k7/8/8/8/8/8/8/R4R1K w - - 0 1");
        assertEquals("Rad1", board.san("a1d1"), "two rooks can reach d1: the file is added");
        board.load("8/4P3/8/8/8/8/8/k6K w - - 0 1");
        assertEquals("e8=Q", board.san("e7e8q"));
        board.load("rnbqkbnr/pppp1ppp/8/4p3/6P1/5P2/PPPPP2P/RNBQKBNR b KQkq - 0 2");
        assertEquals("Qh4#", board.san("d8h4"));
        board.load("4k3/8/8/8/8/8/8/4K2R w K - 0 1");
        assertEquals("Rh8+", board.san("h1h8"));
    }
}
