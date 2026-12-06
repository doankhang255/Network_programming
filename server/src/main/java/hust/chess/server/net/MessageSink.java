package hust.chess.server.net;

import hust.chess.common.protocol.Message;
import hust.chess.common.protocol.MessageCodec;
import hust.chess.common.protocol.ProtocolException;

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

    /**
     * Queues an ONLINE_LIST line the server built itself from checked data ({@code OnlinePlayer}), without
     * checking every element again (B1 is sent to everybody on every change, so that check would cost
     * O(N²) per change). The connection may drop an older ONLINE_LIST that is still waiting in its queue:
     * the list is always complete, so only the newest one matters. This default parses the line, so test
     * sinks still check it.
     */
    default void sendOnlineList(String line) {
        try {
            send(MessageCodec.parseServerMessage(line));
        } catch (ProtocolException e) {
            throw new IllegalArgumentException("invalid ONLINE_LIST: " + e.getMessage(), e);
        }
    }

    /** Sends what is already queued, then closes the connection. Safe to call twice. */
    void close();

    /** Tells the connection who is behind it, for the message log (e.g. after login). */
    default void identify(String name) {
    }
}
