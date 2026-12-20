package hust.chess.server.game;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.Side;
import com.github.bhlangonijr.chesslib.move.Move;
import hust.chess.common.protocol.Values.Colour;
import hust.chess.common.protocol.Values.EndReason;
import java.util.Optional;

/**
 * {@link ChessRules} with the chesslib library (com.github.bhlangonijr:chesslib).
 * <ul>
 *   <li>a move is legal if it is one of {@code Board.legalMoves()} (same UCI text);</li>
 *   <li>after the move: no legal move and in check → CHECKMATE; no legal move, not in check → STALEMATE;
 *       threefold repetition, insufficient material or 50 moves without capture or pawn move → DRAW_RULE;</li>
 *   <li>FEN from {@code getFen(true, true)}: the en-passant square is written only when a capture there
 *       is possible, as in the examples of the message list ({@code ... b KQkq - 0 1}).</li>
 * </ul>
 */
public final class ChesslibRules implements ChessRules {

    private final Board board = new Board();

    /** The starting position. */
    public ChesslibRules() {
    }

    /** A given position (tests). */
    public ChesslibRules(String fen) {
        board.loadFromFen(fen);
    }

    @Override
    public Optional<Outcome> play(String uci) {
        Move move = null;
        for (Move legal : board.legalMoves()) {
            if (legal.toString().equals(uci)) {
                move = legal;
                break;
            }
        }
        if (move == null || !board.doMove(move)) {
            return Optional.empty();
        }
        return Optional.of(new Outcome(fen(), turn(), ending()));
    }

    @Override
    public void undoMove() {
        board.undoMove();
    }

    private Optional<EndReason> ending() {
        if (board.isMated()) {
            return Optional.of(EndReason.CHECKMATE);
        }
        if (board.isStaleMate()) {
            return Optional.of(EndReason.STALEMATE);
        }
        if (board.isDraw()) { // repetition, insufficient material, 50-move rule
            return Optional.of(EndReason.DRAW_RULE);
        }
        return Optional.empty();
    }

    @Override
    public Colour turn() {
        return board.getSideToMove() == Side.WHITE ? Colour.WHITE : Colour.BLACK;
    }

    @Override
    public String fen() {
        return board.getFen(true, true);
    }
}
