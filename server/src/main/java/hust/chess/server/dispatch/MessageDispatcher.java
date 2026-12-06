package hust.chess.server.dispatch;

import hust.chess.common.protocol.ErrorCode;
import hust.chess.common.protocol.Message;
import hust.chess.common.protocol.MessageType;
import hust.chess.common.protocol.Messages;
import hust.chess.common.protocol.ProtocolException;
import hust.chess.server.auth.UserAccount;
import hust.chess.server.game.GameRoom;
import hust.chess.server.lobby.Lobby;
import hust.chess.server.net.ConnectionListener;
import hust.chess.server.net.MessageSink;
import hust.chess.server.session.Session;
import hust.chess.server.session.SessionState;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Called on each connection's reader thread with the messages it has already parsed.
 * Requests of groups A–E go into the Lobby queue (the Lobby checks the state on its own thread);
 * game messages (F) are checked against the state here and then handled by the player's game room,
 * under the room's lock.
 *
 * <p>Option {@code hashOnReaderThread} (default on): REGISTER and the password check of LOGIN, which hash the
 * password (tens of ms with MySQL), run on the client's own reader thread, so the Lobby queue never waits for a
 * hash. Only the second half of LOGIN (already online? → IDLE, ONLINE_LIST) goes to the Lobby. One client's
 * messages stay in order because its reader thread handles them one after the other.
 */
public final class MessageDispatcher implements ConnectionListener {

    private final Lobby lobby;
    private final boolean hashOnReaderThread;
    private final Map<MessageSink, Session> byConnection = new ConcurrentHashMap<>();

    public MessageDispatcher(Lobby lobby) {
        this(lobby, true);
    }

    /** @param hashOnReaderThread false = everything of A1/A2 on the Lobby thread, as written in the message list */
    public MessageDispatcher(Lobby lobby, boolean hashOnReaderThread) {
        this.lobby = lobby;
        this.hashOnReaderThread = hashOnReaderThread;
    }

    @Override
    public void onConnected(MessageSink connection) {
        byConnection.put(connection, new Session(connection));
    }

    @Override
    public void onDisconnected(MessageSink connection) {
        Session session = byConnection.remove(connection);
        if (session != null) {
            lobby.submit(() -> lobby.disconnected(session));
        }
    }

    @Override
    public void onProtocolError(MessageSink connection, ProtocolException error) {
        connection.send(error.toErrorMessage());
    }

    @Override
    public void onMessage(MessageSink connection, Message message) {
        Session session = byConnection.get(connection);
        if (session == null) {
            return; // connection already closed
        }
        MessageType type = message.type();
        if (hashOnReaderThread && (type == MessageType.REGISTER || type == MessageType.LOGIN)
                && session.state() == SessionState.CONNECTED) {
            if (type == MessageType.REGISTER) {
                session.send(lobby.registerAnswer(message)); // stays CONNECTED: nothing shared changes
            } else {
                Optional<UserAccount> account = lobby.authenticate(message); // the slow part, on this thread
                lobby.submit(() -> lobby.completeLogin(session, account));
            }
            return;
        }
        if (StateTable.route(type) == StateTable.Route.LOBBY) {
            lobby.submit(() -> lobby.handle(session, message));
            return;
        }
        GameRoom room = session.room();
        if (!StateTable.isAllowed(session.state(), type) || room == null) {
            session.send(Messages.error(ErrorCode.INVALID_STATE, type.name()));
            return;
        }
        room.handle(session, message);
    }

    /** The session of a connection (tests). */
    public Optional<Session> sessionOf(MessageSink connection) {
        return Optional.ofNullable(byConnection.get(connection));
    }

    /** Number of open connections (logged in or not). */
    public int connectionCount() {
        return byConnection.size();
    }
}
