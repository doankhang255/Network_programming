package hust.chess.server.net;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hust.chess.common.net.MessageLog;
import hust.chess.common.protocol.Protocol;
import hust.chess.server.auth.InMemoryUserStore;
import hust.chess.server.dispatch.MessageDispatcher;
import hust.chess.server.friend.InMemoryFriendStore;
import hust.chess.server.lobby.Lobby;
import hust.chess.server.lobby.LobbyConfig;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Real server on a free port (port 0), real TCP sockets as clients, like typing into nc. */
class ServerIntegrationTest {

    private Server server;
    private Lobby lobby;
    private final List<String> serverLog = new CopyOnWriteArrayList<>();

    /** A raw text client. */
    private static final class RawClient implements AutoCloseable {
        private final Socket socket;
        private final BufferedReader in;
        private final PrintWriter out;

        RawClient(int port) throws IOException {
            socket = new Socket("localhost", port);
            socket.setSoTimeout(5000);
            in = new BufferedReader(new InputStreamReader(socket.getInputStream(), Protocol.CHARSET));
            out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), Protocol.CHARSET), true);
        }

        void send(String line) {
            out.print(line + "\n");
            out.flush();
        }

        String read() throws IOException {
            return in.readLine();
        }

        void assertClosedByServer() throws IOException {
            try {
                assertNull(in.readLine(), "server should have closed the connection");
            } catch (SocketTimeoutException e) {
                throw new AssertionError("connection was not closed", e);
            }
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }

    @BeforeEach
    void startServer() throws IOException {
        MessageLog log = new MessageLog() {
            @Override
            public void sent(String peer, String line) {
                serverLog.add("[" + peer + "] SEND " + line);
            }

            @Override
            public void received(String peer, String line) {
                serverLog.add("[" + peer + "] RECV " + line);
            }
        };
        lobby = Lobby.start(testUsers(), new InMemoryFriendStore(), LobbyConfig.standard(), () -> true);
        server = new Server(0, new MessageDispatcher(lobby), log);
        server.start();
    }

    /** The README test accounts (khang 1001 … binh 1005). */
    private static InMemoryUserStore testUsers() {
        return InMemoryUserStore.withTestAccounts();
    }

    @AfterEach
    void stopServer() throws IOException {
        server.close();
        lobby.stop();
    }

    @Test
    void twoPlayersLogInAndEveryoneGetsTheNewTotal() throws IOException {
        try (RawClient khang = new RawClient(server.getPort());
             RawClient minh = new RawClient(server.getPort())) {
            khang.send("LOGIN|khang|123456");
            assertEquals("LOGIN_OK|1500|1001", khang.read());
            assertEquals("ONLINE_LIST|0", khang.read());

            minh.send("LOGIN|minh|123456\r"); // telnet-style line ending
            assertEquals("LOGIN_OK|1450|1002", minh.read());
            assertEquals("ONLINE_LIST|1|1001:khang:1500:IDLE:N", minh.read());

            assertEquals("ONLINE_LIST|1|1002:minh:1450:IDLE:N", khang.read(), "pushed without asking");
        }
    }

    @Test
    void registerThenLogin() throws IOException {
        try (RawClient client = new RawClient(server.getPort())) {
            client.send("REGISTER|alice|secret1|1009");
            assertEquals("ERROR|BAD_FORMAT|REGISTER", client.read(), "test guide A4: no id field");
            client.send("REGISTER|KHANG|secret1");
            assertEquals("REGISTER_FAIL|USERNAME_TAKEN", client.read(), "test guide A5b");
            client.send("REGISTER|alice|secret1");
            String ok = client.read();
            assertTrue(ok.matches("REGISTER_OK\\|[A-Z0-9]{4}"), ok);
            client.send("LOGIN|alice|secret1");
            assertEquals("LOGIN_OK|1200|" + ok.substring("REGISTER_OK|".length()), client.read());
        }
    }

    @Test
    void secondLoginOfTheSameAccountIsRefused() throws IOException {
        try (RawClient first = new RawClient(server.getPort());
             RawClient second = new RawClient(server.getPort())) {
            first.send("LOGIN|khang|123456");
            first.read();
            first.read();

            second.send("LOGIN|khang|123456");
            assertEquals("LOGIN_FAIL|ALREADY_ONLINE", second.read());

            first.send("MOVE|1001-1002|e2e4");
            assertEquals("ERROR|INVALID_STATE|MOVE", first.read(), "first connection still works");
            second.send("LOGIN|minh|123456");
            assertEquals("LOGIN_OK|1450|1002", second.read(), "refused connection can log in as someone else");
        }
    }

    @Test
    void messagesInTheWrongStateGetInvalidState() throws IOException {
        try (RawClient client = new RawClient(server.getPort())) {
            client.send("ADD_FRIEND|1002");
            assertEquals("ERROR|INVALID_STATE|ADD_FRIEND", client.read());
            client.send("LOGIN|khang|123456");
            client.read();
            client.read();
            client.send("MOVE|1001-1002|e2e4");
            assertEquals("ERROR|INVALID_STATE|MOVE", client.read());
            client.send("REGISTER|x12|secret");
            assertEquals("ERROR|INVALID_STATE|REGISTER", client.read());
        }
    }

    @Test
    void badLinesGetBadFormatAndTheConnectionStaysOpen() throws IOException {
        try (RawClient client = new RawClient(server.getPort())) {
            client.send("HELLO");
            assertEquals("ERROR|BAD_FORMAT|HELLO", client.read());
            client.send("REGISTER|alice");
            assertEquals("ERROR|BAD_FORMAT|REGISTER", client.read());
            client.send("MOVE|1001-1002|z9");
            assertEquals("ERROR|BAD_FORMAT|MOVE", client.read());
            client.send("");
            assertEquals("ERROR|BAD_FORMAT|", client.read());
            client.send("MOVE|" + "x".repeat(2000));
            assertEquals("ERROR|BAD_FORMAT|MOVE", client.read());
            client.send("LOGIN|khang|123456");
            assertEquals("LOGIN_OK|1500|1001", client.read());
        }
    }

    @Test
    void logoutHasNoAnswerClosesTheConnectionAndTellsTheOthers() throws IOException {
        try (RawClient khang = new RawClient(server.getPort());
             RawClient minh = new RawClient(server.getPort())) {
            khang.send("LOGIN|khang|123456");
            khang.read();
            khang.read();
            minh.send("LOGIN|minh|123456");
            minh.read();
            minh.read();
            assertEquals("ONLINE_LIST|1|1002:minh:1450:IDLE:N", khang.read());

            khang.send("LOGOUT");
            khang.assertClosedByServer();
            assertEquals("ONLINE_LIST|0", minh.read());
        }
    }

    @Test
    void lostConnectionIsLikeLogout() throws IOException {
        try (RawClient minh = new RawClient(server.getPort())) {
            RawClient khang = new RawClient(server.getPort());
            khang.send("LOGIN|khang|123456");
            khang.read();
            khang.read();
            minh.send("LOGIN|minh|123456");
            minh.read();
            minh.read();

            khang.close();

            assertEquals("ONLINE_LIST|0", minh.read());
        }
    }

    @Test
    void serverPrintsEveryMessageVerbatimWithPasswords() throws IOException {
        try (RawClient client = new RawClient(server.getPort())) {
            client.send("HELLO");
            client.read();
            client.send("LOGIN|khang|123456");
            client.read();
            client.read();
        }
        int recvHello = indexOfEnding(" RECV HELLO");
        int sendError = indexOfEnding(" SEND ERROR|BAD_FORMAT|HELLO");
        int recvLogin = indexOfEnding(" RECV LOGIN|khang|123456");
        int sendOk = indexOfEnding(" SEND LOGIN_OK|1500|1001");
        assertTrue(recvHello >= 0 && recvHello < sendError && sendError < recvLogin && recvLogin < sendOk, serverLog.toString());
        assertTrue(serverLog.get(sendOk).contains("1001/khang"), "after login the log shows who it is: " + serverLog.get(sendOk));
    }

    private int indexOfEnding(String suffix) {
        for (int i = 0; i < serverLog.size(); i++) {
            if (serverLog.get(i).endsWith(suffix)) {
                return i;
            }
        }
        return -1;
    }
}
