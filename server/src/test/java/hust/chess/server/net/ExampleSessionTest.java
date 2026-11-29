package hust.chess.server.net;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * "Ví dụ một phiên đầy đủ" of the full message list, over real sockets, line for line,
 * with the short list's fields for group D.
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
        InMemoryUserStore users = new InMemoryUserStore();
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
            b.expect("ONLINE_LIST|1|0");

            a.send("REGISTER|alice|secret1|1002");
            a.expect("REGISTER_FAIL|ID_TAKEN");
            a.send("REGISTER|alice|secret1|1001");
            a.expect("REGISTER_OK");
            a.send("LOGIN|alice|secret1");
            a.expect("LOGIN_OK|1200|1001");
            a.expect("ONLINE_LIST|2|0");
            b.expect("ONLINE_LIST|2|0");
            a.send("ADD_FRIEND|1002");
            a.expect("ADD_FRIEND_OK|1002|bob");
            a.expect("ONLINE_LIST|2|1|1002:bob:1450:IDLE");
            a.send("INVITE|1002");
            a.expect("INVITE_OK|1002");
            b.expect("INVITED|1001|alice");
            b.send("ACCEPT_INVITE|1001");
            a.expect("MATCH_FOUND|1001-1002|WHITE|bob|1450|INVITE");
            b.expect("MATCH_FOUND|1001-1002|BLACK|alice|1200|INVITE");
            a.expect("ONLINE_LIST|2|1|1002:bob:1450:PLAYING");
            a.send("MOVE|1001-1002|e2e4");
            a.expect("MOVED|1001-1002|e2e4|rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1|BLACK");
            b.expect("MOVED|1001-1002|e2e4|rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1|BLACK");
            a.send("MOVE|1001-1002|d2d4");
            a.expect("MOVE_REJECTED|1001-1002|NOT_YOUR_TURN");
            b.send("OFFER_DRAW|1001-1002");
            a.expect("DRAW_OFFERED|1001-1002");
            a.send("DECLINE_DRAW|1001-1002");
            b.expect("DRAW_DECLINED|1001-1002");
            b.send("RESIGN|1001-1002");
            a.expect("GAME_OVER|1001-1002|WHITE_WIN|RESIGN|0");
            b.expect("GAME_OVER|1001-1002|WHITE_WIN|RESIGN|0");
            a.expect("ONLINE_LIST|2|1|1002:bob:1450:IDLE");
            a.send("LOGOUT");
            assertNull(a.in.readLine(), "LOGOUT: no answer, connection closed");
            b.expect("ONLINE_LIST|1|0");
            b.expectNothing();
        }
    }
}
