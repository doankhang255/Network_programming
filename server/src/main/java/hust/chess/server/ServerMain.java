package hust.chess.server;

import hust.chess.common.net.MessageLog;
import hust.chess.common.protocol.Protocol;
import hust.chess.server.auth.InMemoryUserStore;
import hust.chess.server.auth.UserStore;
import hust.chess.server.db.Database;
import hust.chess.server.db.DbConfig;
import hust.chess.server.db.MySqlFriendStore;
import hust.chess.server.db.MySqlUserStore;
import hust.chess.server.db.PasswordHasher;
import hust.chess.server.db.Schema;
import hust.chess.server.dispatch.MessageDispatcher;
import hust.chess.server.friend.FriendStore;
import hust.chess.server.friend.InMemoryFriendStore;
import hust.chess.server.lobby.Lobby;
import hust.chess.server.lobby.LobbyConfig;
import hust.chess.server.net.Server;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;

/**
 * Starts the game server. Every message sent and received is printed on standard output (SEND / RECV).
 *
 * <pre>
 * java -jar chess-server.jar [port] [--db=db.properties] [--scan=S] [--widen=S] [--match-timeout=S]
 *                            [--invite-timeout=S] [--clock=S] [--first-move=S]
 * </pre>
 * The options change the timers (seconds) for a demo; without them the spec values are used
 * (scan 5, widen 10, match timeout 60, invite timeout 30, clock 600, first move 30).
 */
public final class ServerMain {

    private ServerMain() {
    }

    public static void main(String[] args) throws IOException {
        System.setProperty("java.util.logging.SimpleFormatter.format", "%1$tT %4$s %5$s%6$s%n");
        int port = Protocol.DEFAULT_PORT;
        LobbyConfig standard = LobbyConfig.standard();
        Duration scan = standard.scanInterval();
        Duration widen = standard.widenStep();
        Duration matchTimeout = standard.matchTimeout();
        Duration inviteTimeout = standard.inviteTimeout();
        Duration clock = standard.clock();
        Duration firstMove = standard.firstMoveTimeout();
        Path dbFile = null;
        for (String arg : args) {
            if (arg.startsWith("--db=")) {
                dbFile = Path.of(arg.substring("--db=".length()));
            } else if (arg.startsWith("--scan=")) {
                scan = seconds(arg);
            } else if (arg.startsWith("--widen=")) {
                widen = seconds(arg);
            } else if (arg.startsWith("--match-timeout=")) {
                matchTimeout = seconds(arg);
            } else if (arg.startsWith("--invite-timeout=")) {
                inviteTimeout = seconds(arg);
            } else if (arg.startsWith("--clock=")) {
                clock = seconds(arg);
            } else if (arg.startsWith("--first-move=")) {
                firstMove = seconds(arg);
            } else if (arg.matches("[0-9]{1,5}")) {
                port = Integer.parseInt(arg);
            } else {
                System.err.println("Unknown argument: " + arg);
                System.err.println("Usage: java -jar chess-server.jar [port] [--db=db.properties] [--scan=S] [--widen=S] "
                        + "[--match-timeout=S] [--invite-timeout=S] [--clock=S] [--first-move=S]");
                System.err.println("(Do not paste comments such as '# T1: server' after the command.)");
                System.exit(2);
                return;
            }
        }
        LobbyConfig config = new LobbyConfig(scan, widen, matchTimeout, inviteTimeout, clock, firstMove);

        UserStore users;
        FriendStore friends;
        Database db = null;
        String storeInfo;
        if (dbFile == null) {
            users = InMemoryUserStore.withTestAccounts();
            friends = new InMemoryFriendStore();
            storeInfo = "accounts in memory (lost when the server stops; use --db=db.properties for MySQL)";
        } else {
            DbConfig dbConfig = DbConfig.load(dbFile);
            db = Database.open(dbConfig);
            Schema.create(db);
            MySqlUserStore mysqlUsers = new MySqlUserStore(db, new PasswordHasher(dbConfig.hashIterations()));
            boolean seeded = mysqlUsers.addTestAccountsIfEmpty();
            users = mysqlUsers;
            friends = new MySqlFriendStore(db);
            storeInfo = "accounts in MySQL " + dbConfig.url() + ", " + mysqlUsers.count() + " players"
                    + (seeded ? " (test accounts added)" : "");
        }
        Database openedDb = db;

        Lobby lobby = Lobby.start(users, friends, config);
        Server server = new Server(port, new MessageDispatcher(lobby), MessageLog.console());
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            lobby.stop();
            if (openedDb != null) {
                openedDb.close();
            }
            try {
                server.close();
            } catch (IOException ignored) {
                // shutting down anyway
            }
        }));
        server.start();
        System.out.println("Chess server listening on port " + server.getPort()
                + " (scan " + scan.toSeconds() + " s, widen " + widen.toSeconds() + " s, match timeout "
                + matchTimeout.toSeconds() + " s, invite timeout " + inviteTimeout.toSeconds() + " s, clock "
                + clock.toSeconds() + " s, first move " + firstMove.toSeconds() + " s); " + storeInfo);
    }

    private static Duration seconds(String arg) {
        return Duration.ofSeconds(Long.parseLong(arg.substring(arg.indexOf('=') + 1)));
    }
}
