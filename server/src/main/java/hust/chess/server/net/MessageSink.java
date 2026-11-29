package hust.chess.server.net;

import hust.chess.common.protocol.Message;

/**
 * Where messages for one client go. {@link ClientConnection} is the real one;
 * tests use a fake so sessions can be tested without sockets.
 */
public interface MessageSink {

    /**
     * Queues a message for the client. Never blocks.
     *
     * @throws IllegalArgumentException if the message breaks the protocol (a programming error)
     */
    void send(Message message);

    /** Sends what is already queued, then closes the connection. Safe to call twice. */
    void close();

    /** Tells the connection who is behind it, for the message log (e.g. after login). */
    default void identify(String name) {
    }
}
