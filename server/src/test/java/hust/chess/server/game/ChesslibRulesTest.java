package hust.chess.server.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hust.chess.common.protocol.FieldKind;
import hust.chess.common.protocol.Values.Colour;
import hust.chess.common.protocol.Values.EndReason;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The chesslib rules, and that every board they produce passes the protocol's FEN check. */
class ChesslibRulesTest {

    private static ChessRules.Outcome play(ChessRules rules, String... moves) {
        ChessRules.Outcome last = null;
        for (String move : moves) {
            last = rules.play(move).orElseThrow(() -> new AssertionError("illegal: " + move));
            assertTrue(FieldKind.FEN.accepts(last.fen()), "protocol rejects chesslib FEN " + last.fen());
            assertTrue(FieldKind.MOVE.accepts(move), move);
        }
        return last;
    }

    @Test
    void firstMoveGivesTheFenOfTheMessageList() {
        ChessRules rules = new ChesslibRules();
        assertEquals(Colour.WHITE, rules.turn());
        ChessRules.Outcome outcome = play(rules, "e2e4");
        assertEquals("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1", outcome.fen());
        assertEquals(Colour.BLACK, outcome.turn());
        assertEquals(Optional.empty(), outcome.ending());
    }

    @Test
    void illegalMovesLeaveTheBoardUnchanged() {
        ChessRules rules = new ChesslibRules();
        String before = rules.fen();
        assertEquals(Optional.empty(), rules.play("e7e4"), "black piece on white's turn");
        assertEquals(Optional.empty(), rules.play("e2e5"), "pawn cannot go 3 squares");
        assertEquals(Optional.empty(), rules.play("e1e2"), "square taken by own pawn");
        assertEquals(before, rules.fen());
        assertEquals(Colour.WHITE, rules.turn());
    }

    @Test
    void foolsMateIsCheckmate() {
        ChessRules.Outcome outcome = play(new ChesslibRules(), "f2f3", "e7e5", "g2g4", "d8h4");
        assertEquals(Optional.of(EndReason.CHECKMATE), outcome.ending());
    }

    @Test
    void stalemate() {
        ChessRules rules = new ChesslibRules("7k/8/5QK1/8/8/8/8/8 w - - 0 1");
        assertEquals(Optional.of(EndReason.STALEMATE), play(rules, "f6f7").ending());
    }

    @Test
    void onlyTwoKingsLeftIsADraw() {
        ChessRules rules = new ChesslibRules("8/8/8/4k3/8/8/3q4/4K3 w - - 0 1");
        assertEquals(Optional.of(EndReason.DRAW_RULE), play(rules, "e1d2").ending());
    }

    @Test
    void fiftyMovesWithoutCaptureOrPawnMoveIsADraw() {
        ChessRules rules = new ChesslibRules("8/8/8/4k3/8/8/8/R3K3 w - - 99 80");
        assertEquals(Optional.of(EndReason.DRAW_RULE), play(rules, "a1a2").ending());
    }

    @Test
    void threefoldRepetitionIsADraw() {
        ChessRules rules = new ChesslibRules();
        ChessRules.Outcome outcome = play(rules, "g1f3", "g8f6", "f3g1", "f6g8", "g1f3", "g8f6", "f3g1");
        assertEquals(Optional.empty(), outcome.ending());
        assertEquals(Optional.of(EndReason.DRAW_RULE), play(rules, "f6g8").ending());
    }

    @Test
    void promotionCastlingAndEnPassant() {
        ChessRules promo = new ChesslibRules("8/4P3/8/8/8/8/k7/4K3 w - - 0 1");
        assertEquals(Optional.empty(), promo.play("e7e8"), "a promotion needs the piece letter");
        assertTrue(play(promo, "e7e8n").fen().startsWith("4N3/"));

        ChessRules castle = new ChesslibRules("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1");
        assertTrue(play(castle, "e1g1").fen().startsWith("r3k2r/8/8/8/8/8/8/R4RK1 b kq"));

        ChessRules ep = new ChesslibRules();
        ChessRules.Outcome before = play(ep, "e2e4", "a7a6", "e4e5", "d7d5");
        assertTrue(before.fen().contains(" w KQkq d6 "), "capturable en-passant square is written: " + before.fen());
        assertTrue(play(ep, "e5d6").fen().startsWith("rnbqkbnr/1pp1pppp/p2P4/8/"));
    }
}
