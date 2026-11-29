package hust.chess.server.game;

import hust.chess.common.protocol.Values.Colour;
import hust.chess.common.protocol.Values.EndReason;
import java.util.Optional;

/**
 * TODO(member 2, chesslib): the rules of chess for one game, needed by MOVE (F1).
 * Not implemented yet, so {@link GameRoom} answers MOVE with the temporary ERROR|INVALID_STATE|MOVE.
 *
 * <p>Planned use in GameRoom.move, under the room's lock: check the turn (else MOVE_REJECTED|room|NOT_YOUR_TURN),
 * call {@link #play}; illegal → MOVE_REJECTED|room|ILLEGAL_MOVE; legal → MOVED|room|move|board|turn to both,
 * a pending draw offer of the opponent ends with DRAW_DECLINED, and {@link Outcome#ending} → GAME_OVER.
 */
public interface ChessRules {

    /** Result of a legal move. {@code ending}: CHECKMATE, STALEMATE or DRAW_RULE if the game is over. */
    record Outcome(String fen, Colour turn, Optional<EndReason> ending) {
    }

    /** @return the outcome, or empty if the UCI move is illegal for the side to move */
    Optional<Outcome> play(String uci);

    Colour turn();

    String fen();
}
