package hust.chess.client.net;

import hust.chess.common.net.Connection;
import hust.chess.common.net.MessageLog;
import hust.chess.common.protocol.Message;
import hust.chess.common.protocol.MessageCodec;
import hust.chess.common.protocol.Protocol;
import hust.chess.common.protocol.ProtocolException;
import java.io.Closeable;
import java.io.IOException;
import java.net.Socket;

/**
 * The client's single TCP connection to the server, through the shared {@link Connection}
 * (which prints every line sent and received). A listener thread reads every line the server
 * pushes and hands it to the {@link Listener}; the UI must not touch Swing components from that
 * thread directly (use SwingUtilities.invokeLater).
 */
public final class ServerConnection implements Closeable {

    /** Receives what the server sends. Called on the listener thread, not on the Swing thread. */
    public interface Listener {
        void onMessage(Message message);

        /** The server sent a line the client cannot parse. */
        default void onInvalidLine(String line, ProtocolException error) {
        }

        /** The connection was closed (by the server, the network or {@link #close()}). */
        void onDisconnected();
    }

    private final Socket socket;
    private final Connection connection;
    private final Listener listener;

    private ServerConnection(Socket socket, Listener listener, MessageLog log) throws IOException {
        this.socket = socket;
        this.connection = new Connection(socket, Protocol.MAX_CLIENT_READ_LENGTH, log, "server");
        this.listener = listener;
    }

    /** Connects and prints every message on the console. */
    public static ServerConnection connect(String host, int port, Listener listener) throws IOException {
        return connect(host, port, listener, MessageLog.console());
    }

    public static ServerConnection connect(String host, int port, Listener listener, MessageLog log) throws IOException {
        Socket socket = new Socket(host, port);
        socket.setTcpNoDelay(true);
        ServerConnection connection = new ServerConnection(socket, listener, log);
        Thread thread = new Thread(connection::listen, "server-listener");
        thread.setDaemon(true);
        thread.start();
        return connection;
    }

    /** Sends one message, checked against the protocol first. */
    public void send(Message message) throws IOException {
        connection.writeLine(MessageCodec.encodeRequest(message));
    }

    /** Sends a line as typed, without checking it (console client, to try the server's error answers). */
    public void sendRaw(String line) throws IOException {
        connection.writeLine(line);
    }

    private void listen() {
        try {
            String line;
            while ((line = connection.readLine()) != null) {
                try {
                    listener.onMessage(MessageCodec.parseServerMessage(line));
                } catch (ProtocolException e) {
                    listener.onInvalidLine(line, e);
                }
            }
        } catch (IOException e) {
            // connection lost or closed
        } finally {
            connection.close();
            listener.onDisconnected();
        }
    }

    public boolean isOpen() {
        return !socket.isClosed();
    }

    @Override
    public void close() {
        connection.close();
    }
}
