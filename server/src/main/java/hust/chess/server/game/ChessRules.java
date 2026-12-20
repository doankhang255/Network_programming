package hust.chess.server.game;

import hust.chess.common.protocol.Values.Colour;
import hust.chess.common.protocol.Values.EndReason;
import java.util.Optional;

/**
 * The rules of chess for one game, used by {@link GameRoom} for MOVE (F1).
 * {@link ChesslibRules} is the implementation (chesslib); tests may use others.
 * Called only under the room's lock, so implementations need not be thread-safe.
 */
public interface ChessRules {

    /**
     * Result of a legal move.
     *
     * @param fen    the board after the move (the {@code board} field of MOVED)
     * @param turn   side to move next (also the 2nd field of the FEN; not sent separately)
     * @param ending CHECKMATE, STALEMATE or DRAW_RULE if this move ends the game
     */
    record Outcome(String fen, Colour turn, Optional<EndReason> ending) {
    }

    /**
     * Plays a move of the side to move.
     *
     * @param uci from square + to square, plus q/r/b/n for a promotion; castling is the king's move (e1g1)
     * @return the outcome, or empty if the move is illegal (the board does not change)
     */
    Optional<Outcome> play(String uci);

    /** Roll back the last legal move if persistence failed before MOVED. */
    void undoMove();

    /** Side to move. */
    Colour turn();

    /** Current board as FEN. */
    String fen();
}
