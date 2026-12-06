package hust.chess.server.db;

import hust.chess.common.net.MessageLog;
import hust.chess.common.protocol.Protocol;
import hust.chess.server.auth.InMemoryUserStore;
import hust.chess.server.auth.UserStore;
import hust.chess.server.dispatch.MessageDispatcher;
import hust.chess.server.friend.FriendStore;
import hust.chess.server.friend.InMemoryFriendStore;
import hust.chess.server.lobby.Lobby;
import hust.chess.server.lobby.LobbyConfig;
import hust.chess.server.net.Server;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * Benchmark of every case: password hashing, each store operation (memory / MySQL with pool /
 * MySQL without pool), ranking size, and the real server over TCP (LOGIN latency, logins while
 * many players are online, a burst of logins at once). Not a unit test: run it on purpose with
 * <pre>
 * CHESS_TEST_DB=db-test.properties mvn -q -pl server -am test -Dtest=StoreBenchmark -Dsurefire.failIfNoSpecifiedTests=false
 * </pre>
 * The report is printed and written to {@code server/target/benchmark.md}. Times: median and p95.
 */
@EnabledIfEnvironmentVariable(named = TestDb.ENV, matches = ".+")
class StoreBenchmark {

    private final StringBuilder report = new StringBuilder();

    // ------------------------------------------------------------------ timing

    record Stats(double median, double p95, int n) {
        String ms() {
            return String.format("%.2f ms | %.2f ms", median, p95);
        }
    }

    /** Runs {@code work} {@code warmup} times untimed, then {@code runs} times; result in ms. */
    static Stats time(int warmup, int runs, Runnable work) {
        for (int i = 0; i < warmup; i++) {
            work.run();
        }
        double[] ms = new double[runs];
        for (int i = 0; i < runs; i++) {
            long t = System.nanoTime();
            work.run();
            ms[i] = (System.nanoTime() - t) / 1e6;
        }
        return stats(ms);
    }

    static Stats stats(double[] ms) {
        double[] s = ms.clone();
        Arrays.sort(s);
        return new Stats(s[s.length / 2], s[Math.min(s.length - 1, (int) Math.ceil(s.length * 0.95) - 1)], s.length);
    }

    private void line(String s) {
        System.out.println(s);
        report.append(s).append('\n');
    }

    private static String id(int i) { // 4 characters: 'U' + 3 base-36 digits (up to 46 656 players)
        String b36 = Integer.toString(i, 36).toUpperCase();
        return "U" + "0".repeat(3 - b36.length()) + b36;
    }

    // ------------------------------------------------------------------ main

    @Test
    void run() throws Exception {
        line("# Benchmark – MySQL stores (" + java.time.LocalDateTime.now().withNano(0) + ")");
        line("");
        line("Java " + System.getProperty("java.version") + ", " + Runtime.getRuntime().availableProcessors()
                + " CPU, DB " + TestDb.config().url());
        hashing();
        storeOperations();
        rankingSize();
        tcpServer();
        Path out = Path.of("target", "benchmark.md");
        Files.createDirectories(out.getParent());
        Files.writeString(out, report);
        System.out.println("written to " + out.toAbsolutePath());
    }

    // ------------------------------------------------------------------ 1. hashing

    private void hashing() {
        line("");
        line("## 1. PBKDF2 (one LOGIN = one verify, one REGISTER = one hash)");
        line("");
        line("| iterations | median | p95 |");
        line("|---:|---:|---:|");
        for (int iterations : new int[] {1_000, 10_000, 50_000, 100_000, 210_000, 600_000}) {
            PasswordHasher h = new PasswordHasher(iterations);
            String stored = h.hash("secret1");
            int runs = iterations >= 210_000 ? 10 : 30;
            Stats s = time(10, runs, () -> h.verify("secret1", stored));
            line("| " + String.format("%,d", iterations) + " | " + s.ms().replace(" | ", " | ") + " |");
        }
    }

    // ------------------------------------------------------------------ 2. store operations

    private record Stores(String name, UserStore users, FriendStore friends, AutoCloseable closer) {
    }

    private void storeOperations() throws Exception {
        line("");
        line("## 2. One store call (hash cost removed: 1 000 iterations), 1 000 players in the table");
        line("");
        line("Median | p95 per call. MySQL without pool = new connection every call.");
        line("");
        List<Supplier<Stores>> kinds = List.of(
                () -> {
                    InMemoryUserStore u = new InMemoryUserStore();
                    InMemoryFriendStore f = new InMemoryFriendStore();
                    for (int i = 0; i < 1000; i++) {
                        u.add("user" + i, "123456", id(i), 1000 + i % 800);
                    }
                    addFriends(f);
                    return new Stores("memory", u, f, () -> { });
                },
                () -> mysqlStores("MySQL, pool 4", 4),
                () -> mysqlStores("MySQL, no pool", 0));
        String[] ops = {"authenticate (LOGIN)", "findById (ADD_FRIEND, INVITE)", "isFriend (INVITE)",
                "friendsOf (each ONLINE_LIST)", "followersOf (status change)", "register (REGISTER)",
                "updateRatings 2 players (RANKED GAME_OVER)", "ranking 1 000 rows (LEADERBOARD)"};
        List<List<String>> columns = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (Supplier<Stores> kind : kinds) {
            Stores s = kind.get();
            names.add(s.name());
            boolean noPool = s.name().contains("no pool");
            int runs = noPool ? 60 : 300;
            AtomicInteger next = new AtomicInteger(50_000);
            List<String> col = new ArrayList<>();
            col.add(time(20, runs, () -> s.users().authenticate("user7", "123456")).ms());
            col.add(time(20, runs, () -> s.users().findById(id(500))).ms());
            col.add(time(20, runs, () -> s.friends().isFriend(id(1), id(2))).ms());
            col.add(time(20, runs, () -> s.friends().friendsOf(id(1))).ms());
            col.add(time(20, runs, () -> s.friends().followersOf(id(2))).ms());
            col.add(time(5, runs, () -> {
                int n = next.getAndIncrement();
                s.users().register("new" + n, "123456");
            }).ms());
            col.add(time(20, runs, () -> s.users().updateRatings(Map.of(id(10), 1210, id(11), 1190))).ms());
            col.add(time(5, noPool ? 30 : 100, () -> s.users().ranking()).ms());
            columns.add(col);
            s.closer().close();
        }
        StringBuilder header = new StringBuilder("| operation |");
        StringBuilder rule = new StringBuilder("|---|");
        for (String n : names) {
            header.append(" ").append(n).append(" |");
            rule.append("---:|");
        }
        line(header.toString());
        line(rule.toString());
        for (int i = 0; i < ops.length; i++) {
            StringBuilder row = new StringBuilder("| " + ops[i] + " |");
            for (List<String> col : columns) {
                row.append(" ").append(col.get(i).replace(" | ", " / ")).append(" |");
            }
            line(row.toString());
        }
    }

    /** Each of the first 1 000 players adds 20 others. */
    private static void addFriends(FriendStore f) {
        for (int i = 0; i < 1000; i++) {
            for (int k = 1; k <= 20; k++) {
                f.add(id(i), id((i + k * 37) % 1000));
            }
        }
    }

    private Stores mysqlStores(String name, int pool) {
        Database db = TestDb.freshDatabase(TestDb.config().withPoolSize(pool));
        bulkInsertUsers(db, 1000);
        db.withConnection(c -> {
            try (PreparedStatement s = c.prepareStatement("INSERT INTO friends (user_id, friend_id) VALUES (?, ?)")) {
                for (int i = 0; i < 1000; i++) {
                    for (int k = 1; k <= 20; k++) {
                        s.setString(1, id(i));
                        s.setString(2, id((i + k * 37) % 1000));
                        s.addBatch();
                    }
                }
                s.executeBatch();
            }
            return null;
        });
        return new Stores(name, new MySqlUserStore(db, new PasswordHasher(TestDb.FAST_ITERATIONS)),
                new MySqlFriendStore(db), db);
    }

    /** Fast bulk insert: one hash reused (the benchmark does not test the hash here). */
    private static void bulkInsertUsers(Database db, int count) {
        String hash = new PasswordHasher(TestDb.FAST_ITERATIONS).hash("123456");
        db.inTransaction(c -> {
            try (PreparedStatement s = c.prepareStatement(
                    "INSERT INTO users (id, username, password_hash, rating) VALUES (?, ?, ?, ?)")) {
                for (int i = 0; i < count; i++) {
                    s.setString(1, id(i));
                    s.setString(2, "user" + i);
                    s.setString(3, hash);
                    s.setInt(4, 1000 + i % 800);
                    s.addBatch();
                    if (i % 1000 == 999) {
                        s.executeBatch();
                    }
                }
                s.executeBatch();
            }
            return null;
        });
    }

    // ------------------------------------------------------------------ 3. ranking size

    private void rankingSize() {
        line("");
        line("## 3. LEADERBOARD: ranking() reads the whole table, the Lobby keeps the top 20");
        line("");
        line("| players | memory | MySQL (pool) |");
        line("|---:|---:|---:|");
        for (int n : new int[] {5, 100, 1_000, 10_000, 40_000}) {
            InMemoryUserStore mem = new InMemoryUserStore();
            for (int i = 0; i < n; i++) {
                mem.add("user" + i, "x", id(i), 1000 + i % 800);
            }
            Stats m = time(5, 30, mem::ranking);
            try (Database db = TestDb.freshDatabase()) {
                bulkInsertUsers(db, n);
                MySqlUserStore u = new MySqlUserStore(db, new PasswordHasher(TestDb.FAST_ITERATIONS));
                Stats s = time(3, n >= 10_000 ? 10 : 30, u::ranking);
                line("| " + String.format("%,d", n) + " | " + m.ms().replace(" | ", " / ") + " | "
                        + s.ms().replace(" | ", " / ") + " |");
            }
        }
    }

    // ------------------------------------------------------------------ 4. real server over TCP

    private record Running(Server server, Lobby lobby, AutoCloseable db) implements AutoCloseable {
        @Override
        public void close() throws Exception {
            server.close();
            lobby.stop();
            db.close();
        }
    }

    private Running startServer(boolean mysql, int iterations, int players) throws IOException {
        UserStore users;
        FriendStore friends;
        AutoCloseable closer;
        if (mysql) {
            Database db = TestDb.freshDatabase(TestDb.config().withPoolSize(4));
            String hash = new PasswordHasher(iterations).hash("123456");
            db.inTransaction(c -> {
                try (PreparedStatement s = c.prepareStatement(
                        "INSERT INTO users (id, username, password_hash, rating) VALUES (?, ?, ?, ?)")) {
                    for (int i = 0; i < players; i++) {
                        s.setString(1, id(i));
                        s.setString(2, "user" + i);
                        s.setString(3, hash);
                        s.setInt(4, 1200);
                        s.addBatch();
                    }
                    s.executeBatch();
                }
                return null;
            });
            users = new MySqlUserStore(db, new PasswordHasher(iterations));
            friends = new MySqlFriendStore(db);
            closer = db;
        } else {
            InMemoryUserStore mem = new InMemoryUserStore();
            for (int i = 0; i < players; i++) {
                mem.add("user" + i, "123456", id(i), 1200);
            }
            users = mem;
            friends = new InMemoryFriendStore();
            closer = () -> { };
        }
        Lobby lobby = Lobby.start(users, friends, LobbyConfig.standard());
        Server server = new Server(0, new MessageDispatcher(lobby), MessageLog.none());
        server.start();
        return new Running(server, lobby, closer);
    }

    private void tcpServer() throws Exception {
        line("");
        line("## 4. Real server over TCP (localhost), PBKDF2 100 000 iterations for MySQL");
        line("");
        line("LOGIN round trip = client sends LOGIN until it reads LOGIN_OK. Every LOGIN also sends");
        line("ONLINE_LIST to everybody online, and each copy calls friendsOf once (Lobby.broadcastOnlineList).");
        line("");
        line("| case | memory | MySQL |");
        line("|---|---:|---:|");
        for (int online : new int[] {0, 50, 200}) {
            String[] cells = new String[2];
            for (int k = 0; k < 2; k++) {
                boolean mysql = k == 1;
                try (Running r = startServer(mysql, 100_000, online + 40)) {
                    List<TcpClient> idle = new ArrayList<>();
                    for (int i = 0; i < online; i++) {
                        TcpClient c = new TcpClient(r.server().getPort());
                        c.send("LOGIN|user" + i + "|123456");
                        c.await("LOGIN_OK");
                        idle.add(c);
                    }
                    double[] ms = new double[30];
                    for (int i = 0; i < 30 + 5; i++) {
                        try (TcpClient c = new TcpClient(r.server().getPort())) {
                            long t = System.nanoTime();
                            c.send("LOGIN|user" + (online + i % 40) + "|123456");
                            c.await("LOGIN_OK");
                            if (i >= 5) {
                                ms[i - 5] = (System.nanoTime() - t) / 1e6;
                            }
                            c.send("LOGOUT");
                        }
                        Thread.sleep(5);
                    }
                    cells[k] = stats(ms).ms().replace(" | ", " / ");
                    for (TcpClient c : idle) {
                        c.close();
                    }
                }
            }
            line("| one LOGIN, " + online + " players online | " + cells[0] + " | " + cells[1] + " |");
        }
        for (int burst : new int[] {20, 100}) {
            String[] cells = new String[2];
            for (int k = 0; k < 2; k++) {
                try (Running r = startServer(k == 1, 100_000, burst)) {
                    cells[k] = burst(r.server().getPort(), burst);
                }
            }
            line("| " + burst + " LOGIN at the same moment: total / slowest | " + cells[0] + " | " + cells[1] + " |");
        }
        line("");
        line("While the Lobby thread runs a LOGIN, every other A–E request waits behind it (one queue).");
    }

    private static String burst(int port, int n) throws Exception {
        List<TcpClient> clients = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            clients.add(new TcpClient(port));
        }
        CountDownLatch go = new CountDownLatch(1);
        double[] each = new double[n];
        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            int index = i;
            Thread t = new Thread(() -> {
                try {
                    go.await();
                    long start = System.nanoTime();
                    clients.get(index).send("LOGIN|user" + index + "|123456");
                    clients.get(index).await("LOGIN_OK");
                    each[index] = (System.nanoTime() - start) / 1e6;
                } catch (Exception e) {
                    each[index] = Double.NaN;
                }
            });
            t.start();
            threads.add(t);
        }
        long start = System.nanoTime();
        go.countDown();
        for (Thread t : threads) {
            t.join(60_000);
        }
        double total = (System.nanoTime() - start) / 1e6;
        double slowest = Arrays.stream(each).max().orElse(Double.NaN);
        for (TcpClient c : clients) {
            c.close();
        }
        return String.format("%.0f ms / %.0f ms", total, slowest);
    }

    /** A client whose reader thread drains every pushed line (ONLINE_LIST), like a real client. */
    private static final class TcpClient implements AutoCloseable {
        private final Socket socket;
        private final PrintWriter out;
        private final BlockingQueue<String> lines = new LinkedBlockingQueue<>();

        TcpClient(int port) throws IOException {
            socket = new Socket("localhost", port);
            out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), Protocol.CHARSET), true);
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), Protocol.CHARSET));
            Thread reader = new Thread(() -> {
                try {
                    String l;
                    while ((l = in.readLine()) != null) {
                        lines.add(l);
                    }
                } catch (IOException ignored) {
                    // closed
                }
            });
            reader.setDaemon(true);
            reader.start();
        }

        void send(String line) {
            out.print(line + "\n");
            out.flush();
        }

        void await(String prefix) throws InterruptedException {
            while (true) {
                String l = lines.poll(30, TimeUnit.SECONDS);
                if (l == null) {
                    throw new IllegalStateException("no " + prefix + " within 30 s");
                }
                if (l.startsWith(prefix)) {
                    return;
                }
            }
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }
}
