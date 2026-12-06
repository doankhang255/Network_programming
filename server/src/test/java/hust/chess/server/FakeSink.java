package hust.chess.server;

import hust.chess.common.protocol.Message;
import hust.chess.common.protocol.MessageCodec;
import hust.chess.common.protocol.MessageType;
import hust.chess.server.net.MessageSink;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Records what the server sends to one client, instead of writing to a socket.
 * Like the real connection, every message is checked against the protocol.
 */
public final class FakeSink implements MessageSink {

    private final List<String> lines = new CopyOnWriteArrayList<>();
    private final List<Message> sent = new CopyOnWriteArrayList<>();
    private volatile boolean closed;
    private volatile String identity;

    @Override
    public void send(Message message) {
        lines.add(MessageCodec.encodeServerMessage(message));
        sent.add(message);
    }

    @Override
    public void close() {
        closed = true;
    }

    @Override
    public void identify(String name) {
        identity = name;
    }

    /** Every line sent, as it would appear on the wire. */
    public List<String> lines() {
        return lines;
    }

    public String last() {
        return lines.get(lines.size() - 1);
    }

    /** The last line of this type, e.g. {@code lastOf("MATCH_FOUND")}. */
    public String lastOf(String type) {
        List<String> found = linesOf(type);
        if (found.isEmpty()) {
            throw new AssertionError("no " + type + " in " + lines);
        }
        return found.get(found.size() - 1);
    }

    /** The lines of one type, in order. */
    public List<String> linesOf(String type) {
        return lines.stream().filter(l -> l.equals(type) || l.startsWith(type + "|")).toList();
    }

    /** Every line except ONLINE_LIST (which is now sent to everybody on every change). */
    public List<String> withoutOnlineLists() {
        return lines.stream().filter(l -> !l.startsWith("ONLINE_LIST|")).toList();
    }

    public List<Message> ofType(MessageType type) {
        return sent.stream().filter(m -> m.type() == type).toList();
    }

    public void clear() {
        lines.clear();
        sent.clear();
    }

    public boolean isClosed() {
        return closed;
    }

    public String identity() {
        return identity;
    }
}
