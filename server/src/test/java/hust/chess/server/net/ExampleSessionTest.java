package hust.chess.server.net;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import hust.chess.common.net.MessageLog;
import hust.chess.common.protocol.Protocol;
import hust.chess.server.auth.IdGenerator;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * "Ví dụ một phiên đầy đủ" of the full message list (28/11), over real sockets, line for line.
 */
class ExampleSessionTest {

    private Server server;
    private Lobby lobby;

    private static final class Client implements AutoCloseable {
        private final Socket socket;
        private final BufferedReader in;
        private final PrintWriter out;

        Client(int port) throws IOException {
            socket = new Socket("localhost", port);
            socket.setSoTimeout(5000);
            in = new BufferedReader(new InputStreamReader(socket.getInputStream(), Protocol.CHARSET));
            out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), Protocol.CHARSET), true);
        }

        void send(String line) {
            out.print(line + "\n");
            out.flush();
        }

        void expect(String line) throws IOException {
            assertEquals(line, in.readLine());
        }

        /** Nothing else arrives for a short while. */
        void expectNothing() throws IOException {
            socket.setSoTimeout(300);
            try {
                String extra = in.readLine();
                throw new AssertionError("unexpected line: " + extra);
            } catch (SocketTimeoutException expected) {
                // good
            } finally {
                socket.setSoTimeout(5000);
            }
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }

    @BeforeEach
    void start() throws IOException {
        InMemoryUserStore users = new InMemoryUserStore(IdGenerator.of("1001")); // the example's id
        users.add("bob", "secret2", "1002", 1450);
        // the inviter (first player) plays white, as in the example
        lobby = Lobby.start(users, new InMemoryFriendStore(), LobbyConfig.standard(), () -> true);
        server = new Server(0, new MessageDispatcher(lobby), MessageLog.none());
        server.start();
    }

    @AfterEach
    void stop() throws IOException {
        server.close();
        lobby.stop();
    }

    @Test
    void fullExampleSession() throws IOException {
        try (Client a = new Client(server.getPort()); Client b = new Client(server.getPort())) {
            // bob (1002, 1450) logged in before and has no friend
            b.send("LOGIN|bob|secret2");
            b.expect("LOGIN_OK|1450|1002");
            b.expect("ONLINE_LIST|0");

            a.send("REGISTER|alice|secret1");
            a.expect("REGISTER_OK|1001");
            a.send("LOGIN|alice|secret1");
            a.expect("LOGIN_OK|1200|1001");
            a.expect("ONLINE_LIST|1|1002:bob:1450:IDLE:N");
            b.expect("ONLINE_LIST|1|1001:alice:1200:IDLE:N");
        a.send("ADD_FRIEND|1002");
            a.expect("FRIEND_SENT|1002");
            b.expect("FRIEND_REQUEST|1001|alice");
            b.send("ACCEPT_FRIEND|1001");
            b.expect("ADD_FRIEND_OK|1001|alice");
            b.expect("ONLINE_LIST|1|1001:alice:1200:IDLE:Y");
            a.expect("ADD_FRIEND_OK|1002|bob");
            a.expect("ONLINE_LIST|1|1002:bob:1450:IDLE:Y");
            a.send("INVITE|1002");
            a.expect("INVITE_OK|1002");
            b.expect("INVITED|1001|alice");
            b.send("ACCEPT_INVITE|1001");
            a.expect("MATCH_FOUND|R00000001|WHITE|bob|1450|INVITE|600");
            b.expect("MATCH_FOUND|R00000001|BLACK|alice|1200|INVITE|600");
            a.expect("ONLINE_LIST|1|1002:bob:1450:PLAYING:Y");
            b.expect("ONLINE_LIST|1|1001:alice:1200:PLAYING:Y");
            a.send("MOVE|R00000001|e2e4");
            String moved = "MOVED|R00000001|e2e4|rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1|600000|600000";
            a.expect(moved);
            b.expect(moved);
            a.send("MOVE|R00000001|d2d4");
            a.expect("MOVE_REJECTED|R00000001|NOT_YOUR_TURN");
            b.send("OFFER_DRAW|R00000001");
            a.expect("DRAW_OFFERED|R00000001");
            a.send("DECLINE_DRAW|R00000001");
            b.expect("DRAW_DECLINED|R00000001");
            b.send("RESIGN|R00000001");
            a.expect("GAME_OVER|R00000001|WHITE_WIN|RESIGN|0");
            b.expect("GAME_OVER|R00000001|WHITE_WIN|RESIGN|0");
            a.expect("ONLINE_LIST|1|1002:bob:1450:IDLE:Y");
            b.expect("ONLINE_LIST|1|1001:alice:1200:IDLE:Y");
            a.send("LOGOUT");
            assertNull(a.in.readLine(), "LOGOUT: no answer, connection closed");
            b.expect("ONLINE_LIST|0");
            b.expectNothing();
        }
    }
}
