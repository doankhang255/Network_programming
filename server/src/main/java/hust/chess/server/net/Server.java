package hust.chess.server.net;

import hust.chess.common.net.MessageLog;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.logging.Logger;

/** Accepts TCP connections and starts a {@link ClientConnection} (reader + writer thread) for each. */
public final class Server implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(Server.class.getName());

    private final ServerSocket serverSocket;
    private final ConnectionListener listener;
    private final MessageLog messageLog;
    private volatile boolean running;

    /** Prints every message to the console. */
    public Server(int port, ConnectionListener listener) throws IOException {
        this(port, listener, MessageLog.console());
    }

    /**
     * @param port       TCP port; 0 picks a free port (used by tests)
     * @param messageLog where every message sent and received is printed
     */
    public Server(int port, ConnectionListener listener, MessageLog messageLog) throws IOException {
        this.serverSocket = new ServerSocket(port);
        this.listener = listener;
        this.messageLog = messageLog;
    }

    public int getPort() {
        return serverSocket.getLocalPort();
    }

    public void start() {
        running = true;
        Thread acceptThread = new Thread(this::acceptLoop, "accept");
        acceptThread.start();
    }

    private void acceptLoop() {
        while (running) {
            try {
                Socket socket = serverSocket.accept();
                socket.setTcpNoDelay(true);
                ClientConnection connection = new ClientConnection(socket, listener, messageLog);
                LOG.info(() -> "connected: " + connection);
                listener.onConnected(connection);
                connection.start();
            } catch (SocketException e) {
                if (running) {
                    LOG.warning("accept failed: " + e.getMessage());
                }
            } catch (IOException e) {
                LOG.warning("accept failed: " + e.getMessage());
            }
        }
    }

    @Override
    public void close() throws IOException {
        running = false;
        serverSocket.close();
    }
}
