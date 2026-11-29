package hust.chess.server.game;

import hust.chess.common.protocol.ErrorCode;
import hust.chess.common.protocol.Message;
import hust.chess.common.protocol.Messages;
import hust.chess.common.protocol.Protocol;
import hust.chess.common.protocol.Values.Colour;
import hust.chess.common.protocol.Values.EndReason;
import hust.chess.common.protocol.Values.GameMode;
import hust.chess.common.protocol.Values.GameResult;
import hust.chess.server.auth.UserStore;
import hust.chess.server.session.Session;
import hust.chess.common.protocol.Values.MoveRejected;
import java.util.Map;
import java.util.Optional;

/**
 * One game (section F). Every message of the game and the handling of a lost connection run under
 * this room's lock (the {@code synchronized} methods), so two messages of the same room are handled
 * one after the other, while different rooms never wait for each other. A room never takes another
 * lock and never waits for the network ({@link Session#send} only queues the line).
 */
public final class GameRoom {

    /** Told when the game is over, after GAME_OVER was sent; the Lobby then sends ONLINE_LIST and drops the room. */
    public interface Listener {
        void gameEnded(GameRoom room);
    }

    private final String id;
    private final Session white;
    private final Session black;
    private final GameMode mode;
    private final UserStore users;
    private final Listener listener;
    private final ChessRules rules;

    private boolean finished;
    private boolean endedByDisconnect;
    private Session drawOfferBy;
    private int whiteOffers;
    private int blackOffers;

    /** A new game from the starting position, with the chesslib rules. */
    public GameRoom(Session white, Session black, GameMode mode, UserStore users, Listener listener) {
        this(white, black, mode, users, listener, new ChesslibRules());
    }

    public GameRoom(Session white, Session black, GameMode mode, UserStore users, Listener listener, ChessRules rules) {
        this.id = Protocol.roomId(white.id(), black.id());
        this.white = white;
        this.black = black;
        this.mode = mode;
        this.users = users;
        this.listener = listener;
        this.rules = rules;
    }

    public String id() {
        return id;
    }

    public Session white() {
        return white;
    }

    public Session black() {
        return black;
    }

    public GameMode mode() {
        return mode;
    }

    public Colour colourOf(Session player) {
        return player == white ? Colour.WHITE : Colour.BLACK;
    }

    public Session opponentOf(Session player) {
        return player == white ? black : white;
    }

    public synchronized boolean isFinished() {
        return finished;
    }

    /** True if the game ended because a player lost the connection. */
    public synchronized boolean endedByDisconnect() {
        return endedByDisconnect;
    }

    /**
     * MOVE, OFFER_DRAW, ACCEPT_DRAW, DECLINE_DRAW, RESIGN from a player in state PLAYING.
     * Wrong room, or a message that arrives after the game ended → ERROR|INVALID_STATE|type.
     */
    public synchronized void handle(Session from, Message message) {
        if (finished || (from != white && from != black) || !id.equals(message.field(0))) {
            invalidState(from, message);
            return;
        }
        switch (message.type()) {
            case MOVE -> move(from, message);
            case OFFER_DRAW -> offerDraw(from, message);
            case ACCEPT_DRAW -> acceptDraw(from, message);
            case DECLINE_DRAW -> declineDraw(from, message);
            case RESIGN -> finish(winnerIs(opponentOf(from)), EndReason.RESIGN);
            default -> invalidState(from, message);
        }
    }

    /** The player's connection is gone: they lose (reason DISCONNECT). Does nothing if the game is over. */
    public synchronized void playerDisconnected(Session player) {
        if (finished || (player != white && player != black)) {
            return;
        }
        endedByDisconnect = true;
        finish(winnerIs(opponentOf(player)), EndReason.DISCONNECT);
    }

    /**
     * F1: (1) right turn, else MOVE_REJECTED|room|NOT_YOUR_TURN; (2) legal move, else MOVE_REJECTED|room|ILLEGAL_MOVE
     * (board and turn unchanged); (3)+(4) MOVED|room|move|board|turn to both; (5) a pending draw offer of the
     * opponent ends: the player who offered gets DRAW_DECLINED (the mover's own offer stays); (6) checkmate,
     * stalemate or a draw rule → GAME_OVER.
     */
    private void move(Session from, Message message) {
        String uci = message.field(1);
        if (rules.turn() != colourOf(from)) {
            from.send(Messages.moveRejected(id, MoveRejected.NOT_YOUR_TURN));
            return;
        }
        Optional<ChessRules.Outcome> outcome = rules.play(uci);
        if (outcome.isEmpty()) {
            from.send(Messages.moveRejected(id, MoveRejected.ILLEGAL_MOVE));
            return;
        }
        Message moved = Messages.moved(id, uci, outcome.get().fen(), outcome.get().turn());
        white.send(moved);
        black.send(moved);
        Session opponent = opponentOf(from);
        if (drawOfferBy == opponent) {
            drawOfferBy = null;
            opponent.send(Messages.drawDeclined(id));
        }
        outcome.get().ending().ifPresent(reason -> finish(
                reason == EndReason.CHECKMATE ? winnerIs(from) : GameResult.DRAW, reason));
    }

    /** F3: one offer at a time, at most 3 per player per game (refused ones count, ERRORs do not). */
    private void offerDraw(Session from, Message message) {
        int used = from == white ? whiteOffers : blackOffers;
        if (drawOfferBy != null || used >= Protocol.MAX_DRAW_OFFERS_PER_GAME) {
            invalidState(from, message);
            return;
        }
        if (from == white) {
            whiteOffers++;
        } else {
            blackOffers++;
        }
        drawOfferBy = from;
        opponentOf(from).send(Messages.drawOffered(id));
    }

    /** F4: only if the opponent is offering a draw. */
    private void acceptDraw(Session from, Message message) {
        if (drawOfferBy != opponentOf(from)) {
            invalidState(from, message);
            return;
        }
        finish(GameResult.DRAW, EndReason.AGREED);
    }

    /** F5: the offer ends; the player who offered gets DRAW_DECLINED, the one who refused gets nothing. */
    private void declineDraw(Session from, Message message) {
        Session offeredBy = drawOfferBy;
        if (offeredBy != opponentOf(from)) {
            invalidState(from, message);
            return;
        }
        drawOfferBy = null;
        offeredBy.send(Messages.drawDeclined(id));
    }

    /**
     * F2: room FINISHED; RANKED → Elo for both, saved together; GAME_OVER to each player with their own
     * rating change (RANDOM and INVITE: 0); both back to IDLE; then the Lobby is told. Never runs twice.
     */
    private void finish(GameResult result, EndReason reason) {
        if (finished) {
            return;
        }
        finished = true;
        drawOfferBy = null;
        int whiteChange = 0;
        if (mode == GameMode.RANKED) {
            double whiteScore = result == GameResult.WHITE_WIN ? 1 : result == GameResult.DRAW ? 0.5 : 0;
            int whiteRating = white.rating();
            int blackRating = black.rating();
            whiteChange = Elo.change(whiteRating, blackRating, whiteScore);
            users.updateRatings(Map.of(white.id(), whiteRating + whiteChange, black.id(), blackRating - whiteChange));
            white.setRating(whiteRating + whiteChange);
            black.setRating(blackRating - whiteChange);
        }
        white.send(Messages.gameOver(id, result, reason, whiteChange));
        black.send(Messages.gameOver(id, result, reason, -whiteChange));
        white.endGame();
        black.endGame();
        listener.gameEnded(this);
    }

    private GameResult winnerIs(Session winner) {
        return winner == white ? GameResult.WHITE_WIN : GameResult.BLACK_WIN;
    }

    private static void invalidState(Session to, Message message) {
        to.send(Messages.error(ErrorCode.INVALID_STATE, message.type().name()));
    }
}
