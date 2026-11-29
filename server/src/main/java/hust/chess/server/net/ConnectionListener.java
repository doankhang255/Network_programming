package hust.chess.server.net;

import hust.chess.common.protocol.Message;
import hust.chess.common.protocol.ProtocolException;

/** Receives everything that happens on client connections. Called from each client's reader thread. */
public interface ConnectionListener {

    /** A client connected; called before its first message. */
    void onConnected(MessageSink connection);

    /** A well-formed client command arrived. */
    void onMessage(MessageSink connection, Message message);

    /** A line could not be parsed (unknown type, wrong field count, too long...). */
    void onProtocolError(MessageSink connection, ProtocolException error);

    /** The connection is gone; called exactly once. */
    void onDisconnected(MessageSink connection);
}
