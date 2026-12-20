package hust.chess.server.game;

import hust.chess.common.protocol.ErrorCode;
import hust.chess.common.protocol.Message;
import hust.chess.common.protocol.Messages;
import hust.chess.common.protocol.Protocol;
import hust.chess.common.protocol.Values.Colour;
import hust.chess.common.protocol.Values.EndReason;
import hust.chess.common.protocol.Values.GameMode;
import hust.chess.common.protocol.Values.GameResult;
import hust.chess.common.protocol.Values.MoveRejected;
import hust.chess.server.auth.UserStore;
import hust.chess.server.dispatch.ServerValidator;
import hust.chess.server.lobby.Scheduler;
import hust.chess.server.session.Session;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * One game (section F). Every message of the game, the handling of a lost connection and the chess clock
 * run under this room's lock (the {@code synchronized} methods), so two events of the same room are handled
 * one after the other, while different rooms never wait for each other. A room never takes another
 * lock and never waits for the network ({@link Session#send} only queues the line).
 *
 * <p>Chess clock (C2, F1): each side has {@code clock} (10 min), no increment. White's first move is not timed;
 * black's clock starts right after it. White must make the first move within {@code firstMoveTimeout} (30 s)
 * of MATCH_FOUND, or the game is ABORTED (NO_FIRST_MOVE). When the side to move runs out of time the server
 * ends the game at once (TIMEOUT), without waiting for a move.
 */
public final class GameRoom {

    private static final Logger LOG = Logger.getLogger(GameRoom.class.getName());

    /** Told when the game is over, after GAME_OVER was sent; the Lobby then sends ONLINE_LIST and drops the room. */
    public interface Listener {
        void gameEnded(GameRoom room);
    }

    private final UUID matchId = UUID.randomUUID();
    private int ply;
    private final String id;
    private final Session white;
    private final Session black;
    private final GameMode mode;
    private final UserStore users;
    private final Listener listener;
    private final ChessRules rules;
    private final Scheduler scheduler;
    private final Duration firstMoveTimeout;

    private boolean finished;
    private boolean endedByDisconnect;
    private Session drawOfferBy;
    private int whiteOffers;
    private int blackOffers;

    private long startedAt;
    private long whiteMs;
    private long blackMs;
    /** False until white's first move: until then no clock runs. */
    private boolean clockRunning;
    /** When the side to move started thinking (valid while the clock runs). */
    private long turnStartedAt;
    /** The running timer: first-move limit, or the flag of the side to move. */
    private Scheduler.Timer timer;
    /** Changes every time a timer is set, so an old timer that fires late does nothing. */
    private int timerToken;

    /** A new game from the starting position, with the chesslib rules. */
    public GameRoom(Session white, Session black, GameMode mode, UserStore users, Listener listener,
                    Scheduler scheduler, Duration clock, Duration firstMoveTimeout) {
        this(white, black, mode, users, listener, new ChesslibRules(), scheduler, clock, firstMoveTimeout);
    }

    public GameRoom(Session white, Session black, GameMode mode, UserStore users, Listener listener, ChessRules rules,
                    Scheduler scheduler, Duration clock, Duration firstMoveTimeout) {
        this(white, black, mode, users, listener, rules, scheduler, clock, firstMoveTimeout,
                Protocol.roomId(white.id(), black.id()));
    }

    public GameRoom(Session white, Session black, GameMode mode, UserStore users, Listener listener, ChessRules rules,
                    Scheduler scheduler, Duration clock, Duration firstMoveTimeout, String roomId) {
        this.id = roomId;
        this.white = white;
        this.black = black;
        this.mode = mode;
        this.users = users;
        this.listener = listener;
        this.rules = rules;
        this.scheduler = scheduler;
        this.firstMoveTimeout = firstMoveTimeout;
        this.whiteMs = clock.toMillis();
        this.blackMs = clock.toMillis();
    }

    /**
     * Called right before MATCH_FOUND is sent (a fast client may answer it with a MOVE at once):
     * white's 30 seconds for the first move start now.
     */
    public synchronized void start() {
        startedAt = scheduler.now();
        setTimer(firstMoveTimeout, this::noFirstMove);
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

    /** Milliseconds left for a side now (the clock of the side to move keeps running). */
    public synchronized long millisLeft(Colour side) {
        return left(side, scheduler.now());
    }

    /**
     * MOVE, OFFER_DRAW, ACCEPT_DRAW, DECLINE_DRAW, RESIGN from a player in state PLAYING.
     * Wrong room, or a message that arrives after the game ended → ERROR|INVALID_STATE|type.
     */
    public synchronized void handle(Session from, Message message) {
        if (finished || !ServerValidator.inRoom(from, white, black, id, message)) {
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
     * F1: (1) right turn, else MOVE_REJECTED|room|NOT_YOUR_TURN; the mover's time is up → GAME_OVER TIMEOUT
     * instead of the move; (2) legal move, else MOVE_REJECTED|room|ILLEGAL_MOVE (board and turn unchanged,
     * the clock keeps running); (3) take the time used off the mover's clock (not for white's first move),
     * start the opponent's clock; (4) MOVED|room|move|board|whiteMs|blackMs to both (the board is the FEN after the move;
     * the clients only draw it, they never apply a move by themselves); (5) a pending draw
     * offer of the opponent ends: the player who offered gets DRAW_DECLINED; (6) checkmate, stalemate or a
     * draw rule → GAME_OVER.
     */
    private void move(Session from, Message message) {
        String uci = message.field(1);
        Colour side = colourOf(from);
        if (rules.turn() != side) {
            from.send(Messages.moveRejected(id, MoveRejected.NOT_YOUR_TURN));
            return;
        }
        long now = scheduler.now();
        long left = left(side, now);
        if (clockRunning && left <= 0) {
            finish(winnerIs(opponentOf(from)), EndReason.TIMEOUT);
            return;
        }
        if (!clockRunning && firstMoveMillisLeft(now) <= 0) { // the 30 s timer is late: same rule as the clock
            finish(GameResult.ABORTED, EndReason.NO_FIRST_MOVE);
            return;
        }
        Optional<ChessRules.Outcome> outcome = rules.play(uci);
        if (outcome.isEmpty()) {
            from.send(Messages.moveRejected(id, MoveRejected.ILLEGAL_MOVE));
            return;
        }
        try {
            users.saveMove(new UserStore.MoveRecord(matchId, ply + 1, id, from.id(), uci, outcome.get().fen(),
                    side == Colour.WHITE ? left : whiteMs, side == Colour.BLACK ? left : blackMs));
        } catch (RuntimeException e) {
            rules.undoMove();
            LOG.log(Level.SEVERE, "Could not persist move in " + id, e);
            invalidState(from, message);
            return;
        }
        ply++;
        if (clockRunning) {
            setStored(side, left);
        }
        clockRunning = true;
        turnStartedAt = scheduler.now();
        setTimer(Duration.ofMillis(stored(side.opposite())), this::flagFall);

        Message moved = Messages.moved(id, uci, outcome.get().fen(), whiteMs, blackMs);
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

    /** Timer: the side to move may be out of time. A timer that fires a little early is set again. */
    private void flagFall() {
        if (finished || !clockRunning) {
            return;
        }
        Colour side = rules.turn();
        long left = left(side, scheduler.now());
        if (left > 0) {
            setTimer(Duration.ofMillis(left), this::flagFall);
            return;
        }
        setStored(side, 0);
        finish(side == Colour.WHITE ? GameResult.BLACK_WIN : GameResult.WHITE_WIN, EndReason.TIMEOUT);
    }

    /**
     * Timer: white made no first move in time → ABORTED, NO_FIRST_MOVE, no Elo, not saved.
     * A timer that fires a little early is set again (like {@link #flagFall}).
     */
    private void noFirstMove() {
        if (finished || clockRunning) {
            return;
        }
        long left = firstMoveMillisLeft(scheduler.now());
        if (left > 0) {
            setTimer(Duration.ofMillis(left), this::noFirstMove);
            return;
        }
        finish(GameResult.ABORTED, EndReason.NO_FIRST_MOVE);
    }

    /** Milliseconds white still has for the first move (meaningful until the clock runs). */
    private long firstMoveMillisLeft(long now) {
        return firstMoveTimeout.toMillis() - (now - startedAt);
    }

    /** F3: one offer at a time, at most 3 per player per game (refused ones count, ERRORs do not). */
    private void offerDraw(Session from, Message message) {
        int used = from == white ? whiteOffers : blackOffers;
        // Two independent offers in the same room express mutual consent.
        if (drawOfferBy == opponentOf(from)) {
            finish(GameResult.DRAW, EndReason.AGREED);
            return;
        }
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
     * F2: (1) room FINISHED, timers stopped; (2) except an aborted game: one row in games and, for RANKED,
     * Elo for both, saved together; (3) both back to IDLE; (4) GAME_OVER to each player with their own rating
     * change (RANDOM, INVITE, ABORTED: 0); then the Lobby is told (ONLINE_LIST, room dropped). Never runs twice.
     */
    private void finish(GameResult result, EndReason reason) {
        if (finished) {
            return;
        }
        finished = true;
        drawOfferBy = null;
        cancelTimer();
        int whiteChange = 0;
        if (result != GameResult.ABORTED) {
            int whiteRating = white.rating();
            int blackRating = black.rating();
            if (mode == GameMode.RANKED) {
                double whiteScore = result == GameResult.WHITE_WIN ? 1 : result == GameResult.DRAW ? 0.5 : 0;
                whiteChange = Elo.change(whiteRating, blackRating, whiteScore);
            }
            GameRecord record = new GameRecord(id, white.id(), black.id(), mode, result, reason,
                    whiteChange, -whiteChange, whiteRating + whiteChange, blackRating - whiteChange,
                    startedAt, scheduler.now());
            try {
                users.saveGame(record, matchId);
                white.setRating(whiteRating + whiteChange);
                black.setRating(blackRating - whiteChange);
            } catch (RuntimeException e) { // the transaction saved nothing: ratings stay as they were
                LOG.log(Level.SEVERE, "could not save game " + id, e);
                whiteChange = 0;
            }
        }
        // both IDLE before GAME_OVER leaves: a client may answer GAME_OVER at once (FIND_MATCH, INVITE), and that
        // request is checked on another thread; it must not find the player still PLAYING
        white.endGame();
        black.endGame();
        white.send(Messages.gameOver(id, result, reason, whiteChange));
        black.send(Messages.gameOver(id, result, reason, -whiteChange));
        listener.gameEnded(this);
    }

    // ----- clock helpers (under the lock) -----

    private long stored(Colour side) {
        return side == Colour.WHITE ? whiteMs : blackMs;
    }

    private void setStored(Colour side, long millis) {
        if (side == Colour.WHITE) {
            whiteMs = millis;
        } else {
            blackMs = millis;
        }
    }

    /** Time left for a side at {@code now}: the side to move loses the time since its turn started. */
    private long left(Colour side, long now) {
        long stored = stored(side);
        if (clockRunning && !finished && rules.turn() == side) {
            return Math.max(0, stored - (now - turnStartedAt));
        }
        return stored;
    }

    private void setTimer(Duration delay, Runnable action) {
        cancelTimer();
        int token = ++timerToken;
        timer = scheduler.schedule(delay, () -> fire(token, action));
    }

    /** A timer fired (timer thread): run its action under the room's lock, unless a newer timer replaced it. */
    private synchronized void fire(int token, Runnable action) {
        if (token == timerToken) {
            action.run();
        }
    }

    private void cancelTimer() {
        timerToken++;
        if (timer != null) {
            timer.cancel();
            timer = null;
        }
    }

    private GameResult winnerIs(Session winner) {
        return winner == white ? GameResult.WHITE_WIN : GameResult.BLACK_WIN;
    }

    private static void invalidState(Session to, Message message) {
        to.send(Messages.error(ErrorCode.INVALID_STATE, message.type().name()));
    }
}
