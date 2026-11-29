package hust.chess.server.dispatch;

import hust.chess.common.protocol.ErrorCode;
import hust.chess.common.protocol.Message;
import hust.chess.common.protocol.MessageType;
import hust.chess.common.protocol.Messages;
import hust.chess.common.protocol.ProtocolException;
import hust.chess.server.game.GameRoom;
import hust.chess.server.lobby.Lobby;
import hust.chess.server.net.ConnectionListener;
import hust.chess.server.net.MessageSink;
import hust.chess.server.session.Session;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Called on each connection's reader thread with the messages it has already parsed.
 * Requests of groups A–E go into the Lobby queue (the Lobby checks the state on its own thread);
 * game messages (F) are checked against the state here and then handled by the player's game room,
 * under the room's lock.
 */
public final class MessageDispatcher implements ConnectionListener {

    private final Lobby lobby;
    private final Map<MessageSink, Session> byConnection = new ConcurrentHashMap<>();

    public MessageDispatcher(Lobby lobby) {
        this.lobby = lobby;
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
