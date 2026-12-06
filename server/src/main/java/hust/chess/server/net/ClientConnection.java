package hust.chess.server.net;

import hust.chess.common.net.Connection;
import hust.chess.common.net.MessageLog;
import hust.chess.common.protocol.LineTooLongException;
import hust.chess.common.protocol.Message;
import hust.chess.common.protocol.MessageCodec;
import hust.chess.common.protocol.Protocol;
import hust.chess.common.protocol.ProtocolException;
import java.io.IOException;
import java.net.Socket;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * One connected client, served by two threads. Both use the shared {@link Connection},
 * which prints every line read and written.
 * <ul>
 *   <li>reader: reads one line, parses it and hands the message to the {@link ConnectionListener};</li>
 *   <li>writer: takes lines from the outbox queue and writes them to the socket.</li>
 * </ul>
 * {@link #send} only checks the message and puts the line into the outbox, so the Lobby or a
 * game room is never blocked by a slow network.
 *
 * <p>The outbox is protected against a client that reads too slowly: an ONLINE_LIST still waiting is
 * replaced by the newer one (it is always the whole list), and a client with more than
 * {@link #MAX_QUEUED_BYTES} waiting is disconnected (like a lost connection).
 */
public final class ClientConnection implements MessageSink {

    private static final Logger LOG = Logger.getLogger(ClientConnection.class.getName());
    private static final AtomicInteger NEXT_ID = new AtomicInteger(1);
    /** A client that has not read this much of what was sent is disconnected. */
    public static final long MAX_QUEUED_BYTES = 8L * 1024 * 1024;

    /**
     * One line waiting in the outbox. Either the writer claims it (to write it) or, for an ONLINE_LIST,
     * a newer list claims it (to drop it); whoever claims first wins, so a line is never both.
     */
    private static final class Outgoing {
        final String line;
        private final AtomicBoolean claimed = new AtomicBoolean();

        Outgoing(String line) {
            this.line = line;
        }

        boolean claim() {
            return claimed.compareAndSet(false, true);
        }
    }

    /** Put in the outbox by {@link #close()}: the writer stops when it reaches it. */
    private static final Outgoing CLOSE_MARKER = new Outgoing("<close>");

    private final int id = NEXT_ID.getAndIncrement();
    private final String name = "client-" + id;
    private final Socket socket;
    private final Connection connection;
    private final ConnectionListener listener;
    private final BlockingQueue<Outgoing> outbox = new LinkedBlockingQueue<>();
    private final AtomicReference<Outgoing> pendingList = new AtomicReference<>();
    private final AtomicLong queuedBytes = new AtomicLong();
    private final AtomicLong droppedLists = new AtomicLong();
    private final AtomicBoolean closed = new AtomicBoolean();
    private final AtomicBoolean disconnectReported = new AtomicBoolean();

    public ClientConnection(Socket socket, ConnectionListener listener, MessageLog log) throws IOException {
        this.socket = socket;
        this.connection = new Connection(socket, Protocol.MAX_LINE_LENGTH, log, name);
        this.listener = listener;
    }

    public void start() {
        Thread reader = new Thread(this::readLoop, "reader-" + id);
        Thread writer = new Thread(this::writeLoop, "writer-" + id);
        reader.setDaemon(true);
        writer.setDaemon(true);
        writer.start();
        reader.start();
    }

    @Override
    public void send(Message message) {
        enqueue(new Outgoing(MessageCodec.encodeServerMessage(message))); // throws on a malformed message (a bug)
    }

    /** B1: built by the Lobby from checked data; an older ONLINE_LIST still in the outbox is dropped. */
    @Override
    public void sendOnlineList(String line) {
        Outgoing list = new Outgoing(line);
        Outgoing older = pendingList.getAndSet(list);
        if (older != null && older.claim()) { // not written yet: drop it
            queuedBytes.addAndGet(-(older.line.length() + 1));
            droppedLists.incrementAndGet();
        }
        enqueue(list);
    }

    private void enqueue(Outgoing item) {
        if (closed.get()) {
            return;
        }
        long queued = queuedBytes.addAndGet(item.line.length() + 1);
        if (queued > MAX_QUEUED_BYTES) {
            LOG.warning(() -> name + " reads too slowly (" + queued + " bytes waiting): disconnected");
            close();
            connection.close(); // the reader sees the closed socket and reports a lost connection
            return;
        }
        outbox.add(item);
    }

    /** Number of ONLINE_LIST lines replaced by a newer one before they were written (tests, benchmark). */
    public long droppedOnlineLists() {
        return droppedLists.get();
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            outbox.add(CLOSE_MARKER);
        }
    }

    @Override
    public void identify(String player) {
        connection.setPeer(name + " " + player);
    }

    private void readLoop() {
        try {
            while (!closed.get()) {
                String line;
                try {
                    line = connection.readLine(); // printed by Connection
                } catch (LineTooLongException e) {
                    listener.onProtocolError(this, ProtocolException.badFormat(
                            MessageCodec.typeOf(e.prefix()), e.getMessage()));
                    continue;
                }
                if (line == null) {
                    break; // client closed the connection
                }
                handle(line);
            }
        } catch (IOException e) {
            LOG.fine(() -> name + " read failed: " + e.getMessage());
        } finally {
            close();
            if (disconnectReported.compareAndSet(false, true)) {
                listener.onDisconnected(this);
            }
        }
    }

    private void handle(String line) {
        Message message;
        try {
            message = MessageCodec.parseRequest(line);
        } catch (ProtocolException e) {
            listener.onProtocolError(this, e);
            return;
        }
        try {
            listener.onMessage(this, message);
        } catch (RuntimeException e) {
            // a bug in a handler must not kill the connection
            LOG.log(Level.SEVERE, name + " handler failed for " + message.type(), e);
        }
    }

    private void writeLoop() {
        try {
            while (true) {
                Outgoing item = outbox.take();
                if (item == CLOSE_MARKER) {
                    break;
                }
                pendingList.compareAndSet(item, null);
                if (!item.claim()) {
                    continue; // an ONLINE_LIST replaced by a newer one
                }
                queuedBytes.addAndGet(-(item.line.length() + 1));
                connection.writeLine(item.line); // printed by Connection just before writing
            }
        } catch (IOException e) {
            LOG.fine(() -> name + " write failed: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            closed.set(true);
            connection.close(); // also wakes up the reader thread
        }
    }

    @Override
    public String toString() {
        return connection.peer() + " " + socket.getRemoteSocketAddress();
    }
}
