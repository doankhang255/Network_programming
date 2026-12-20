package hust.chess.server.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hust.chess.common.net.MessageLog;
import hust.chess.common.protocol.MessageCodec;
import hust.chess.common.protocol.Protocol;
import hust.chess.common.protocol.ProtocolException;
import hust.chess.server.FakeScheduler;
import hust.chess.server.FakeSink;
import hust.chess.server.auth.IdGenerator;
import hust.chess.server.dispatch.MessageDispatcher;
import hust.chess.server.lobby.Lobby;
import hust.chess.server.lobby.LobbyConfig;
import hust.chess.server.net.Server;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.Socket;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/** The whole server (dispatcher + Lobby + game rooms) on the MySQL stores, message by message. */
@EnabledIfEnvironmentVariable(named = TestDb.ENV, matches = ".+")
class MySqlEndToEndTest {

    private Database db;
    private MySqlUserStore users;
    private MySqlFriendStore friends;
    private FakeScheduler clock;
    private Lobby lobby;
    private MessageDispatcher dispatcher;

    @BeforeEach
    void start() {
        db = TestDb.freshDatabase();
        users = new MySqlUserStore(db, new PasswordHasher(TestDb.FAST_ITERATIONS), IdGenerator.of("1009"));
        friends = new MySqlFriendStore(db);
        users.addTestAccountsIfEmpty();
        clock = new FakeScheduler();
        lobby = new Lobby(users, friends, LobbyConfig.standard(), clock, Runnable::run, () -> true);
        lobby.onTaskFailure(e -> {
            throw e;
        });
        lobby.startTimers();
        dispatcher = new MessageDispatcher(lobby);
    }

    @AfterEach
    void stop() {
        db.close();
    }

    private FakeSink connect() {
        FakeSink sink = new FakeSink();
        dispatcher.onConnected(sink);
        return sink;
    }

    private void send(FakeSink from, String line) {
        try {
            dispatcher.onMessage(from, MessageCodec.parseRequest(line));
        } catch (ProtocolException e) {
            dispatcher.onProtocolError(from, e);
        }
    }

    private FakeSink login(String user, String password) {
        FakeSink s = connect();
        send(s, "LOGIN|" + user + "|" + password);
        assertTrue(s.lines().get(0).startsWith("LOGIN_OK"), s.lines().toString());
        s.clear();
        return s;
    }

    /** The example session of PROTOCOL.md section 9, with bob = minh (1002, 1450). */
    @Test
    void exampleSessionOfTheSpec() {
        FakeSink minh = login("minh", "123456");
        FakeSink alice = connect();
        send(alice, "REGISTER|alice|secret1|1009");
        send(alice, "REGISTER|MINH|secret1");
        send(alice, "REGISTER|alice|secret1");
        send(alice, "LOGIN|ALICE|secret1");
        assertEquals(List.of("ERROR|BAD_FORMAT|REGISTER", "REGISTER_FAIL|USERNAME_TAKEN", "REGISTER_OK|1009",
                "LOGIN_OK|1200|1009", "ONLINE_LIST|1|1002:minh:1450:IDLE:N"), alice.lines());
        assertEquals(List.of("ONLINE_LIST|1|1009:alice:1200:IDLE:N"), minh.lines());
        alice.clear();
        minh.clear();

        send(alice, "ADD_FRIEND|1002");
        assertEquals("FRIEND_SENT|1002", alice.last());
        alice.clear();
        send(minh, "ACCEPT_FRIEND|1009");
        assertEquals(List.of("ADD_FRIEND_OK|1002|minh", "ONLINE_LIST|1|1002:minh:1450:IDLE:Y"), alice.lines());
        alice.clear();

        send(alice, "INVITE|1002");
        send(minh, "ACCEPT_INVITE|1009");
        assertTrue(alice.lines().contains("MATCH_FOUND|R00000001|WHITE|minh|1450|INVITE|600"), alice.lines().toString());
        alice.clear();
        minh.clear();

        send(alice, "MOVE|R00000001|e2e4");
        assertEquals("MOVED|R00000001|e2e4|rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1|600000|600000",
                minh.lines().get(0));
        send(minh, "RESIGN|R00000001");
        assertTrue(alice.lines().contains("GAME_OVER|R00000001|WHITE_WIN|RESIGN|0")); // INVITE: no Elo
        assertEquals(1200, users.findById("1009").orElseThrow().rating());
        assertEquals(1, users.gameCount(), "the INVITE game is saved in games");
    }

    /** RANKED: the Elo change is saved in MySQL and shows in LEADERBOARD and at the next LOGIN. */
    @Test
    void rankedResultIsSaved() {
        FakeSink khang = login("khang", "123456"); // 1500
        FakeSink minh = login("minh", "123456");   // 1450
        send(khang, "FIND_MATCH|RANKED");
        send(minh, "FIND_MATCH|RANKED");
        clock.advanceSeconds(5); // scan
        assertTrue(khang.lines().contains("MATCH_FOUND|R00000001|WHITE|minh|1450|RANKED|600"), khang.lines().toString());
        khang.clear();

        send(khang, "RESIGN|R00000001"); // the favourite loses: minh gains
        String over = khang.lastOf("GAME_OVER");
        assertTrue(over.startsWith("GAME_OVER|R00000001|BLACK_WIN|RESIGN|-"), over);
        int change = -Integer.parseInt(over.substring(over.lastIndexOf('|') + 1));
        assertTrue(change > 16, "upset should be worth more than 16, got " + change);

        assertEquals(1500 - change, users.findById("1001").orElseThrow().rating());
        assertEquals(1450 + change, users.findById("1002").orElseThrow().rating());

        // a new store on the same database = after a server restart
        MySqlUserStore reopened = new MySqlUserStore(db, new PasswordHasher(TestDb.FAST_ITERATIONS));
        assertEquals(1450 + change, reopened.authenticate("minh", "123456").orElseThrow().rating());

        minh.clear();
        send(minh, "LEADERBOARD");
        String board = minh.last();
        assertTrue(board.startsWith("LEADERBOARD|"), board);
        // binh 1610 first; khang and minh now have 1500-change and 1450+change
        assertTrue(board.contains("1:1005:binh:1610"), board);
        assertTrue(board.contains(":1002:minh:" + (1450 + change)), board);
        assertEquals(1, users.gameCount());
    }

    /** Aborted game (no first move): nothing in games, no rating change. */
    @Test
    void abortedGameIsNotSaved() {
        FakeSink khang = login("khang", "123456");
        FakeSink minh = login("minh", "123456");
        send(khang, "FIND_MATCH|RANKED");
        send(minh, "FIND_MATCH|RANKED");
        clock.advanceSeconds(5);
        clock.advanceSeconds(30);
        assertEquals("GAME_OVER|R00000001|ABORTED|NO_FIRST_MOVE|0", khang.lastOf("GAME_OVER"));
        assertEquals(0, users.gameCount());
        assertEquals(1500, users.findById("1001").orElseThrow().rating());
    }

    @Test
    void friendsAreKeptInMySql() {
        FakeSink khang = login("khang", "123456");
        send(khang, "ADD_FRIEND|1002");
        assertEquals("FRIEND_SENT|1002", khang.last());
        FakeSink minh = login("minh", "123456");
        send(minh, "ACCEPT_FRIEND|1001");
        assertTrue(friends.isFriend("1002", "1001"));
        assertTrue(friends.isFriend("1001", "1002"));
        khang.clear();
        send(khang, "ADD_FRIEND|1002");
        assertEquals("ADD_FRIEND_FAIL|ALREADY_FRIEND", khang.lines().get(0));
        khang.clear();
        send(khang, "ADD_FRIEND|9999");
        assertEquals("ADD_FRIEND_FAIL|USER_NOT_FOUND", khang.lines().get(0));
    }

    /** Real TCP, then the server process is replaced: the account and the friend are still there. */
    @Test
    void serverRestartOverTcp() throws IOException {
        Lobby first = Lobby.start(users, friends, LobbyConfig.standard());
        try (Server server = new Server(0, new MessageDispatcher(first), MessageLog.none())) {
            server.start();
            try (RawClient c = new RawClient(server.getPort())) {
                c.send("REGISTER|alice|secret1");
                assertEquals("REGISTER_OK|1009", c.read());
                c.send("LOGIN|alice|secret1");
                assertEquals("LOGIN_OK|1200|1009", c.read());
                assertEquals("ONLINE_LIST|0", c.read());
                c.send("ADD_FRIEND|1001");
                assertEquals("FRIEND_SENT|1001", c.read());
            }
        } finally {
            first.stop();
        }
        db.close();

        try (Database again = Database.open(TestDb.config())) {
            MySqlUserStore u = new MySqlUserStore(again, new PasswordHasher(TestDb.FAST_ITERATIONS));
            Lobby second = Lobby.start(u, new MySqlFriendStore(again), LobbyConfig.standard());
            try (Server server = new Server(0, new MessageDispatcher(second), MessageLog.none())) {
                server.start();
                try (RawClient c = new RawClient(server.getPort())) {
                    c.send("REGISTER|Alice|other99");
                    assertEquals("REGISTER_FAIL|USERNAME_TAKEN", c.read());
                    c.send("LOGIN|alice|secret1");
                    assertEquals("LOGIN_OK|1200|1009", c.read());
                    assertEquals("ONLINE_LIST|0", c.read());
                    c.send("ADD_FRIEND|1001");
                    assertEquals("ERROR|INVALID_STATE|ADD_FRIEND", c.read());
                }
            } finally {
                second.stop();
            }
        }
    }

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

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }
}
