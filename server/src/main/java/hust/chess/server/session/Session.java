package hust.chess.server.session;

import hust.chess.common.protocol.Message;
import hust.chess.common.protocol.Values.PlayerStatus;
import hust.chess.server.auth.UserAccount;
import hust.chess.server.game.GameRoom;
import hust.chess.server.net.MessageSink;

/**
 * One player connected to the server. The server knows who sent a line from the connection
 * it arrived on, so clients never send their own id.
 *
 * <p>The state is changed by the Lobby thread (login, queue, game start) and by a game room
 * under its lock (game over), and read by reader threads, so every accessor is synchronized.
 */
public final class Session {

    private final MessageSink sink;
    private SessionState state = SessionState.CONNECTED;
    private String id;
    private String username;
    private int rating;
    private GameRoom room;

    public Session(MessageSink sink) {
        this.sink = sink;
    }

    public void send(Message message) {
        sink.send(message);
    }

    /** A complete ONLINE_LIST line built by the Lobby (see {@link MessageSink#sendOnlineList}). */
    public void sendOnlineList(String line) {
        sink.sendOnlineList(line);
    }

    public void close() {
        sink.close();
    }

    /** CONNECTED → IDLE. Called by the Lobby on LOGIN_OK. */
    public synchronized void loggedIn(UserAccount account) {
        this.id = account.id();
        this.username = account.username();
        this.rating = account.rating();
        this.state = SessionState.IDLE;
        sink.identify(account.id() + "/" + account.username());
    }

    public synchronized SessionState state() {
        return state;
    }

    public synchronized void setState(SessionState state) {
        this.state = state;
    }

    /** Status shown in ONLINE_LIST (only meaningful once logged in). */
    public synchronized PlayerStatus status() {
        return switch (state) {
            case SEARCHING -> PlayerStatus.SEARCHING;
            case PLAYING -> PlayerStatus.PLAYING;
            default -> PlayerStatus.IDLE;
        };
    }

    /** @return the player id, or null before login */
    public synchronized String id() {
        return id;
    }

    /** @return the username, or null before login */
    public synchronized String username() {
        return username;
    }

    public synchronized int rating() {
        return rating;
    }

    public synchronized void setRating(int rating) {
        this.rating = rating;
    }

    /** @return the game room while PLAYING, otherwise null */
    public synchronized GameRoom room() {
        return room;
    }

    /** Enters a game: state PLAYING. */
    public synchronized void startGame(GameRoom room) {
        this.room = room;
        this.state = SessionState.PLAYING;
    }

    /** Leaves the game: back to IDLE, unless the connection is already gone. */
    public synchronized void endGame() {
        this.room = null;
        if (state == SessionState.PLAYING) {
            state = SessionState.IDLE;
        }
    }

    @Override
    public synchronized String toString() {
        return id == null ? "session(not logged in)" : "session(" + id + "/" + username + ")";
    }
}
