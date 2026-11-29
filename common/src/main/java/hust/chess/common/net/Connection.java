package hust.chess.common.net;

import hust.chess.common.protocol.BoundedLineReader;
import hust.chess.common.protocol.LineTooLongException;
import hust.chess.common.protocol.Protocol;
import java.io.BufferedWriter;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.Socket;

/**
 * One TCP connection carrying protocol lines. Client and server both read and write the socket
 * only through this class, so this is the single place where every message is printed:
 * <ul>
 *   <li>{@link #writeLine}: printed just before it is written;</li>
 *   <li>{@link #readLine}: printed just after it was read.</li>
 * </ul>
 * Lines are printed verbatim (no masking, no cutting); only the newline is not shown.
 */
public final class Connection implements Closeable {

    private final BoundedLineReader in;
    private final Writer out;
    private final Closeable resource;
    private final MessageLog log;
    private volatile String peer;

    /**
     * @param maxLineLength longest line accepted when reading
     * @param peer          name of the other side shown in the log, e.g. {@code client-3} or {@code server}
     */
    public Connection(Socket socket, int maxLineLength, MessageLog log, String peer) throws IOException {
        this(socket.getInputStream(), socket.getOutputStream(), socket, maxLineLength, log, peer);
    }

    /** For tests: streams instead of a socket; {@code resource} is closed by {@link #close()}. */
    public Connection(InputStream input, OutputStream output, Closeable resource,
                      int maxLineLength, MessageLog log, String peer) {
        this.in = new BoundedLineReader(input, maxLineLength);
        this.out = new BufferedWriter(new OutputStreamWriter(output, Protocol.CHARSET));
        this.resource = resource;
        this.log = log;
        this.peer = peer;
    }

    /**
     * Reads one line and prints it.
     *
     * @return the line without its newline (and without a trailing {@code \r}), or null when the other side closed
     * @throws LineTooLongException if the line was too long; its start is printed with a note, and
     *                              the connection can still be read
     */
    public String readLine() throws IOException {
        String line;
        try {
            line = in.readLine();
        } catch (LineTooLongException e) {
            log.received(peer, e.prefix() + " ... [" + e.length() + " characters, the rest was dropped]");
            throw e;
        }
        if (line != null) {
            log.received(peer, line);
        }
        return line;
    }

    /**
     * Prints the line, then writes it with a newline and flushes.
     * Synchronized so lines from different threads never mix and the log order is the write order.
     */
    public synchronized void writeLine(String line) throws IOException {
        if (line.indexOf('\n') >= 0 || line.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("a message line must not contain a line break");
        }
        log.sent(peer, line);
        out.write(line);
        out.write('\n');
        out.flush();
    }

    /** Changes the name shown in the log, e.g. after login: {@code client-3 1001/alice}. */
    public void setPeer(String peer) {
        this.peer = peer;
    }

    public String peer() {
        return peer;
    }

    @Override
    public void close() {
        try {
            resource.close();
        } catch (IOException ignored) {
            // already closed
        }
    }
}
