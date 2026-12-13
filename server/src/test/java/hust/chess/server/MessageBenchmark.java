package hust.chess.server;

import hust.chess.common.net.MessageLog;
import hust.chess.common.protocol.Message;
import hust.chess.common.protocol.MessageCodec;
import hust.chess.common.protocol.Messages;
import hust.chess.common.protocol.OnlinePlayer;
import hust.chess.common.protocol.Protocol;
import hust.chess.common.protocol.Values.PlayerStatus;
import hust.chess.server.auth.InMemoryUserStore;
import hust.chess.server.auth.UserStore;
import hust.chess.server.db.Database;
import hust.chess.server.db.MySqlFriendStore;
import hust.chess.server.db.MySqlUserStore;
import hust.chess.server.db.PasswordHasher;
import hust.chess.server.db.TestDb;
import hust.chess.server.dispatch.MessageDispatcher;
import hust.chess.server.friend.FriendStore;
import hust.chess.server.friend.InMemoryFriendStore;
import hust.chess.server.lobby.Lobby;
import hust.chess.server.lobby.LobbyConfig;
import hust.chess.server.net.MessageSink;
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
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * Benchmark of every message and of each option (store: memory / MySQL; players online; table size).
 * Not a unit test: run it on purpose (MySQL columns only when CHESS_TEST_DB is set too):
 * <pre>
 * CHESS_BENCH=1 CHESS_TEST_DB=db-test.properties mvn -q -pl server -am test -Dtest=MessageBenchmark -Dsurefire.failIfNoSpecifiedTests=false
 * </pre>
 * Report: printed and written to {@code server/target/benchmark-messages.md}. Times: median / p95 in ms.
 */
@EnabledIfEnvironmentVariable(named = "CHESS_BENCH", matches = ".+")
class MessageBenchmark {

    private final StringBuilder report = new StringBuilder();
    private final boolean mysql = System.getenv(TestDb.ENV) != null && !System.getenv(TestDb.ENV).isBlank();

    private void line(String s) {
        System.out.println(s);
        report.append(s).append('\n');
    }

    static String stats(double[] ms) {
        double[] s = ms.clone();
        Arrays.sort(s);
        double median = s[s.length / 2];
        double p95 = s[Math.min(s.length - 1, (int) Math.ceil(s.length * 0.95) - 1)];
        return String.format("%.2f / %.2f", median, p95);
    }

    /** 4-character id in base 36 (0000 … ZZZZ), so more than 10 000 accounts fit. */
    static String id(int i) {
        String digits = Integer.toString(i, 36).toUpperCase();
        return "0".repeat(4 - digits.length()) + digits;
    }

    @Test
    void run() throws Exception {
        line("# Benchmark – từng message và từng lựa chọn (" + LocalDateTime.now().withNano(0) + ")");
        line("");
        line("Máy đo: " + Runtime.getRuntime().availableProcessors() + " CPU, Java " + System.getProperty("java.version")
                + (mysql ? ", MySQL cùng máy" : ", không có MySQL") + ". Số liệu: median / p95, mili giây.");
        String sections = System.getenv("BENCH_SECTIONS"); // e.g. "2,3" to run only some
        if (on(sections, 1)) {
            perMessage();
        }
        if (on(sections, 2)) {
            onlineListBroadcast();
        }
        if (on(sections, 3)) {
            loginBurst();
        }
        if (on(sections, 4)) {
            leaderboardSize();
        }
        if (on(sections, 5)) {
            matchmakingScan();
        }
        if (on(sections, 6)) {
            codec();
        }
        Path out = Path.of("target", "benchmark-messages.md");
        Files.createDirectories(out.getParent());
        Files.writeString(out, report.toString());
    }

    // ====================================================================== servers

    private record Running(Server server, Lobby lobby, AutoCloseable db) implements AutoCloseable {
        @Override
        public void close() throws Exception {
            server.close();
            lobby.stop();
            db.close();
        }

        int port() {
            return server.getPort();
        }
    }

    /** Accounts p0000 … p(n-1), password 123456, rating 1200. */
    private Running start(boolean useMysql, int iterations, int accounts) throws IOException {
        return start(useMysql, iterations, accounts, true);
    }

    private Running start(boolean useMysql, int iterations, int accounts, boolean hashOnReaderThread) throws IOException {
        UserStore users;
        FriendStore friends;
        AutoCloseable closer;
        if (useMysql) {
            Database db = TestDb.freshDatabase(TestDb.config().withPoolSize(4));
            String hash = new PasswordHasher(iterations).hash("123456");
            db.inTransaction(c -> {
                try (PreparedStatement s = c.prepareStatement(
                        "INSERT INTO users (id, username, password_hash, rating) VALUES (?, ?, ?, ?)")) {
                    for (int i = 0; i < accounts; i++) {
                        s.setString(1, id(i));
                        s.setString(2, "p" + id(i));
                        s.setString(3, hash);
                        s.setInt(4, 1200);
                        s.addBatch();
                        if (i % 1000 == 999) {
                            s.executeBatch();
                        }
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
            for (int i = 0; i < accounts; i++) {
                mem.add("p" + id(i), "123456", id(i), 1200);
            }
            users = mem;
            friends = new InMemoryFriendStore();
            closer = () -> { };
        }
        Lobby lobby = Lobby.start(users, friends, LobbyConfig.standard(), () -> true); // first player white
        Server server = new Server(0, new MessageDispatcher(lobby, hashOnReaderThread), MessageLog.none());
        server.start();
        return new Running(server, lobby, closer);
    }

    /** A client whose reader thread queues every line (or drops them, for the crowd of idle players). */
    static final class Client implements AutoCloseable {
        private final Socket socket;
        private final PrintWriter out;
        private final BlockingQueue<String> lines = new LinkedBlockingQueue<>();
        final AtomicLong bytes = new AtomicLong();
        /** False for the crowd of idle players once logged in: their lines are only counted, not kept. */
        volatile boolean keep;

        Client(int port, boolean keep) throws IOException {
            this.keep = keep;
            socket = new Socket("localhost", port);
            socket.setTcpNoDelay(true);
            out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), Protocol.CHARSET), false);
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), Protocol.CHARSET), 1 << 16);
            Thread reader = new Thread(() -> {
                try {
                    String l;
                    while ((l = in.readLine()) != null) {
                        bytes.addAndGet(l.length() + 1);
                        if (Client.this.keep) { // the field: false for the crowd once logged in
                            lines.add(l);
                        }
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

        String await(String prefix) throws InterruptedException {
            List<String> skipped = new ArrayList<>();
            while (true) {
                String l = lines.poll(30, TimeUnit.SECONDS);
                if (l == null) {
                    throw new IllegalStateException("no " + prefix + " within 30 s; got " + skipped);
                }
                if (skipped.size() < 20) {
                    skipped.add(l.length() > 80 ? l.substring(0, 80) : l);
                }
                if (l.startsWith(prefix)) {
                    return l;
                }
            }
        }

        void drain() throws InterruptedException {
            Thread.sleep(2);
            lines.clear();
        }

        Client login(String user) throws InterruptedException {
            send("LOGIN|" + user + "|123456");
            await("LOGIN_OK");
            return this;
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }

    /** Times {@code runs} rounds of {@code round}; each round returns its own measured time (ms). */
    interface Round {
        double run(int i) throws Exception;
    }

    private static String measure(int warmup, int runs, Round round) throws Exception {
        for (int i = 0; i < warmup; i++) {
            round.run(i);
        }
        double[] ms = new double[runs];
        for (int i = 0; i < runs; i++) {
            ms[i] = round.run(warmup + i);
        }
        return stats(ms);
    }

    private static double since(long start) {
        return (System.nanoTime() - start) / 1e6;
    }

    private static boolean on(String sections, int n) {
        return sections == null || sections.isBlank() || Arrays.asList(sections.split(",")).contains(String.valueOf(n));
    }

    /** Sizes from an environment variable such as "10,100,500", or the default. */
    private static int[] sizes(String env, String fallback) {
        String value = System.getenv(env);
        return Arrays.stream((value == null || value.isBlank() ? fallback : value).split(","))
                .mapToInt(v -> Integer.parseInt(v.trim())).toArray();
    }

    /** Players online besides the two measured ones; env BENCH_CROWDS, e.g. "0,200". */
    private static int[] crowds() {
        String env = System.getenv("BENCH_CROWDS");
        String value = env == null || env.isBlank() ? "0,200" : env;
        return Arrays.stream(value.split(",")).mapToInt(v -> Integer.parseInt(v.trim())).toArray();
    }

    // ====================================================================== 1. every message over TCP

    private void perMessage() throws Exception {
        line("");
        line("## 1. Từng message qua TCP (localhost)");
        line("");
        line("Thời gian từ lúc client gửi tới lúc nhận được message trả lời ghi ở cột \"Chờ\". Hai lựa chọn: nơi lưu"
                + " (RAM / MySQL, PBKDF2 100 000 vòng) và số người khác đang online (0 / 200; mỗi thay đổi trạng thái"
                + " gửi ONLINE_LIST cho tất cả).");
        line("");
        List<String> columns = new ArrayList<>();
        List<Map<String, String>> results = new ArrayList<>();
        for (boolean db : mysql ? new boolean[] {false, true} : new boolean[] {false}) {
            for (int crowd : crowds()) {
                columns.add((db ? "MySQL" : "RAM") + ", " + crowd + " online");
                results.add(messages(db, crowd));
            }
        }
        StringBuilder header = new StringBuilder("| Message | Chờ |");
        StringBuilder rule = new StringBuilder("|---|---|");
        for (String c : columns) {
            header.append(' ').append(c).append(" |");
            rule.append("---:|");
        }
        line(header.toString());
        line(rule.toString());
        for (String key : results.get(0).keySet()) {
            String[] parts = key.split("\t");
            StringBuilder row = new StringBuilder("| " + parts[0] + " | " + parts[1] + " |");
            for (Map<String, String> r : results) {
                row.append(' ').append(r.getOrDefault(key, "–")).append(" |");
            }
            line(row.toString());
        }
    }

    private Map<String, String> messages(boolean db, int crowd) throws Exception {
        int runs = db ? 100 : 300;
        int hashRuns = db ? 25 : 300;
        Map<String, String> r = new LinkedHashMap<>();
        try (Running s = start(db, 100_000, 20_000)) {
            int port = s.port();
            List<Client> bots = new ArrayList<>();
            for (int i = 0; i < crowd; i++) {
                bots.add(new Client(port, true).login("p" + id(10_000 + i)));
            }
            for (Client b : bots) {
                b.keep = false;
                b.lines.clear();
            }
            Client a = new Client(port, true).login("p" + id(0));
            Client b = new Client(port, true).login("p" + id(1));
            a.send("ADD_FRIEND|" + id(1)); // D: only a friend can be invited (INVITE_FAIL|NOT_FRIEND otherwise)
            a.await("ADD_FRIEND_"); // _OK, or _FAIL|ALREADY_FRIEND on a database kept from an earlier run
            int[] next = {2_000};

            r.put("ERROR (dòng sai)\tERROR", measure(20, runs, i -> {
                a.drain();
                long t = System.nanoTime();
                a.send("HELLO");
                a.await("ERROR");
                return since(t);
            }));
            r.put("LOGIN đúng\tLOGIN_OK", measure(3, hashRuns, i -> {
                try (Client c = new Client(port, true)) {
                    long t = System.nanoTime();
                    c.send("LOGIN|p" + id(next[0]++) + "|123456");
                    c.await("LOGIN_OK");
                    double ms = since(t);
                    c.send("LOGOUT");
                    return ms;
                }
            }));
            r.put("LOGIN sai mật khẩu\tLOGIN_FAIL", measure(3, hashRuns, i -> {
                try (Client c = new Client(port, true)) {
                    long t = System.nanoTime();
                    c.send("LOGIN|p" + id(5) + "|wrong1");
                    c.await("LOGIN_FAIL");
                    return since(t);
                }
            }));
            r.put("REGISTER mới\tREGISTER_OK", measure(3, hashRuns, i -> {
                try (Client c = new Client(port, true)) {
                    long t = System.nanoTime();
                    c.send("REGISTER|new" + crowd + "x" + i + "|secret1");
                    c.await("REGISTER_OK");
                    return since(t);
                }
            }));
            r.put("REGISTER trùng tên\tREGISTER_FAIL", measure(3, runs, i -> {
                try (Client c = new Client(port, true)) {
                    long t = System.nanoTime();
                    c.send("REGISTER|P0000|secret1");
                    c.await("REGISTER_FAIL");
                    return since(t);
                }
            }));
            r.put("ADD_FRIEND (offline)\tADD_FRIEND_OK", measure(5, runs, i -> {
                a.drain();
                long t = System.nanoTime();
                a.send("ADD_FRIEND|" + id(5_000 + i));
                a.await("ADD_FRIEND_OK");
                return since(t);
            }));
            r.put("ADD_FRIEND đã là bạn\tADD_FRIEND_FAIL", measure(5, runs, i -> {
                a.drain();
                long t = System.nanoTime();
                a.send("ADD_FRIEND|" + id(5_000));
                a.await("ADD_FRIEND_FAIL");
                return since(t);
            }));
            r.put("LEADERBOARD (20 000 tài khoản)\tLEADERBOARD", measure(5, db ? 50 : runs, i -> {
                a.drain();
                long t = System.nanoTime();
                a.send("LEADERBOARD");
                a.await("LEADERBOARD");
                return since(t);
            }));
            r.put("FIND_MATCH\tFIND_MATCH_OK", measure(5, runs, i -> {
                a.drain();
                long t = System.nanoTime();
                a.send("FIND_MATCH|RANDOM");
                a.await("FIND_MATCH_OK");
                double ms = since(t);
                a.send("CANCEL_MATCH");
                a.await("CANCEL_MATCH_OK");
                return ms;
            }));
            r.put("CANCEL_MATCH\tCANCEL_MATCH_OK", measure(5, runs, i -> {
                a.send("FIND_MATCH|RANDOM");
                a.await("FIND_MATCH_OK");
                a.drain();
                long t = System.nanoTime();
                a.send("CANCEL_MATCH");
                a.await("CANCEL_MATCH_OK");
                return since(t);
            }));
            r.put("INVITE\tINVITE_OK", measure(5, runs, i -> {
                a.drain();
                long t = System.nanoTime();
                a.send("INVITE|" + id(1));
                a.await("INVITE_OK");
                double ms = since(t);
                b.send("DECLINE_INVITE|" + id(0));
                a.await("INVITE_DECLINED");
                return ms;
            }));
            r.put("DECLINE_INVITE\tINVITE_DECLINED (người mời)", measure(5, runs, i -> {
                b.drain(); // no INVITED left from an earlier round
                a.send("INVITE|" + id(1));
                b.await("INVITED");
                a.drain();
                long t = System.nanoTime();
                b.send("DECLINE_INVITE|" + id(0));
                a.await("INVITE_DECLINED");
                return since(t);
            }));
            double[][] game = new double[7][runs];
            for (int i = 0; i < runs + 5; i++) {
                a.drain();
                b.drain();
                a.send("INVITE|" + id(1));
                b.await("INVITED");
                a.drain();
                b.drain();
                long t = System.nanoTime();
                b.send("ACCEPT_INVITE|" + id(0));
                a.await("MATCH_FOUND");
                double accept = since(t);
                String room = id(0) + "-" + id(1);
                t = System.nanoTime();
                a.send("MOVE|" + room + "|e2e4");
                a.await("MOVED");
                double move = since(t);
                b.await("MOVED");
                t = System.nanoTime();
                b.send("MOVE|" + room + "|e7e4");
                b.await("MOVE_REJECTED");
                double rejected = since(t);
                t = System.nanoTime();
                a.send("OFFER_DRAW|" + room);
                b.await("DRAW_OFFERED");
                double offer = since(t);
                t = System.nanoTime();
                b.send("DECLINE_DRAW|" + room);
                a.await("DRAW_DECLINED");
                double decline = since(t);
                t = System.nanoTime();
                a.send("OFFER_DRAW|" + room);
                b.await("DRAW_OFFERED");
                b.send("ACCEPT_DRAW|" + room);
                b.await("GAME_OVER");
                double acceptDraw = since(t);
                a.await("GAME_OVER");
                b.drain();
                a.send("INVITE|" + id(1));
                b.await("INVITED");
                b.send("ACCEPT_INVITE|" + id(0));
                a.await("MATCH_FOUND");
                a.send("MOVE|" + room + "|e2e4");
                b.await("MOVED");
                a.drain();
                t = System.nanoTime();
                a.send("RESIGN|" + room);
                a.await("GAME_OVER");
                double resign = since(t);
                b.await("GAME_OVER");
                if (i >= 5) {
                    double[] v = {accept, move, rejected, offer, decline, acceptDraw, resign};
                    for (int k = 0; k < v.length; k++) {
                        game[k][i - 5] = v[k];
                    }
                }
            }
            r.put("ACCEPT_INVITE\tMATCH_FOUND (người mời)", stats(game[0]));
            r.put("MOVE hợp lệ\tMOVED", stats(game[1]));
            r.put("MOVE sai luật\tMOVE_REJECTED", stats(game[2]));
            r.put("OFFER_DRAW\tDRAW_OFFERED (đối thủ)", stats(game[3]));
            r.put("DECLINE_DRAW\tDRAW_DECLINED (người đề nghị)", stats(game[4]));
            r.put("ACCEPT_DRAW (INVITE, ghi bảng games)\tGAME_OVER", stats(game[5]));
            r.put("RESIGN (INVITE, ghi bảng games)\tGAME_OVER", stats(game[6]));
            r.put("RESIGN (RANKED: games + 2 rating)\tGAME_OVER", measure(3, db ? 50 : runs, i -> {
                a.drain();
                b.drain();
                a.send("FIND_MATCH|RANKED");
                b.send("FIND_MATCH|RANKED");
                String found = a.await("MATCH_FOUND"); // who is white depends on who reached the queue first
                b.await("MATCH_FOUND");
                String room = found.split("\\|")[1];
                Client white = found.split("\\|")[2].equals("WHITE") ? a : b;
                Client black = white == a ? b : a;
                white.send("MOVE|" + room + "|e2e4");
                black.await("MOVED");
                Client loser = i % 2 == 0 ? a : b; // a and b lose in turn, so their ratings stay within range
                Client winner = loser == white ? black : white;
                loser.drain();
                long t = System.nanoTime();
                loser.send("RESIGN|" + room);
                loser.await("GAME_OVER");
                double ms = since(t);
                winner.await("GAME_OVER");
                return ms;
            }));
            r.put("LOGOUT\tONLINE_LIST (người khác)", measure(3, Math.min(runs, 100), i -> {
                Client c = new Client(port, true).login("p" + id(next[0]++));
                Thread.sleep(2);
                a.drain();
                long t = System.nanoTime();
                c.send("LOGOUT");
                String gone = ":p" + id(next[0] - 1) + ":";
                while (a.await("ONLINE_LIST").contains(gone)) {
                    // a list sent for the LOGIN may still arrive first
                }
                double ms = since(t);
                c.close();
                return ms;
            }));
            a.close();
            b.close();
            for (Client bot : bots) {
                bot.close();
            }
        }
        return r;
    }

    // ====================================================================== 2. ONLINE_LIST broadcast

    /** Like ClientConnection.send: the line is checked and built on the Lobby thread, then only queued. */
    static final class CountingSink implements MessageSink {
        long bytes;

        @Override
        public void send(Message message) {
            bytes += MessageCodec.encodeServerMessage(message).length() + 1;
        }

        @Override
        public void sendOnlineList(String line) { // like ClientConnection: queued as built, no second check
            bytes += line.length() + 1;
        }

        @Override
        public void close() {
        }

        @Override
        public void identify(String name) {
        }
    }

    /**
     * The first version of B1, kept here to compare: for every receiver, a list of OnlinePlayer records,
     * sorted, turned into a Message, then encoded with the full check of every element.
     */
    private static long oldOnlineListBroadcast(List<String> ids, List<String> names, List<Integer> ratings,
                                               Map<String, java.util.Set<String>> friendsOf) {
        java.util.Comparator<OnlinePlayer> order = java.util.Comparator
                .comparing((OnlinePlayer p) -> !p.friend())
                .thenComparing(p -> p.name().toLowerCase(java.util.Locale.ROOT))
                .thenComparing(OnlinePlayer::id);
        long bytes = 0;
        for (int r = 0; r < ids.size(); r++) {
            java.util.Set<String> mine = friendsOf.getOrDefault(ids.get(r), java.util.Set.of());
            List<OnlinePlayer> list = new ArrayList<>(ids.size());
            for (int i = 0; i < ids.size(); i++) {
                if (i != r) {
                    list.add(new OnlinePlayer(ids.get(i), names.get(i), ratings.get(i), PlayerStatus.IDLE,
                            mine.contains(ids.get(i))));
                }
            }
            list.sort(order);
            bytes += MessageCodec.encodeServerMessage(Messages.onlineList(list)).length() + 1;
        }
        return bytes;
    }

    private void onlineListBroadcast() {
        line("");
        line("## 2. ONLINE_LIST: một lần đổi trạng thái khi có N người online (trong Lobby thread, không mạng)");
        line("");
        line("Một người FIND_MATCH rồi CANCEL_MATCH = 2 lần gửi ONLINE_LIST cho cả N người; mỗi bản có N−1 người."
                + " Đo thời gian Lobby thread bận cho một lần gửi và số byte của một lần gửi.");
        line("");
        line("Cách cũ: với mỗi người nhận dựng danh sách OnlinePlayer, sắp xếp, rồi encode có kiểm tra lại từng phần tử"
                + " (O(N log N) + kiểm tra N phần tử, cho N người nhận). Cách mới: sắp xếp một lần, mỗi người chơi"
                + " encode một lần, mỗi người nhận chỉ ghép chuỗi (O(N)).");
        line("");
        line("| N online | cách cũ | cách mới | nhanh hơn | byte / lần gửi |");
        line("|---:|---:|---:|---:|---:|");
        for (int n : sizes("BENCH_N", "10,100,500,1000,2000")) {
            InMemoryUserStore users = new InMemoryUserStore();
            List<String> ids = new ArrayList<>();
            List<String> names = new ArrayList<>();
            List<Integer> ratings = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                int rating = 1000 + (i * 37) % 900;
                users.add("p" + id(i), "123456", id(i), rating);
                ids.add(id(i));
                names.add("p" + id(i));
                ratings.add(rating);
            }
            FakeScheduler clock = new FakeScheduler();
            Lobby lobby = new Lobby(users, new InMemoryFriendStore(), LobbyConfig.standard(), clock, Runnable::run, () -> true);
            MessageDispatcher dispatcher = new MessageDispatcher(lobby);
            List<CountingSink> sinks = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                CountingSink sink = new CountingSink();
                dispatcher.onConnected(sink);
                dispatcher.onMessage(sink, Messages.login("p" + id(i), "123456"));
                sinks.add(sink);
            }
            Map<String, java.util.Set<String>> friendsOf = new java.util.HashMap<>();
            for (int k = 0; k < 10; k++) { // each player adds 10 friends
                for (int i = 0; i < n; i++) {
                    String friend = id((i + 1 + k * 7) % n);
                    if (!friend.equals(id(i))) {
                        dispatcher.onMessage(sinks.get(i), Messages.addFriend(friend));
                        friendsOf.computeIfAbsent(id(i), x -> new java.util.HashSet<>()).add(friend);
                    }
                }
            }
            CountingSink mover = sinks.get(0);
            int runs = n >= 1_000 ? 10 : 50;
            double[] fresh = new double[runs];
            double[] old = new double[n >= 1_000 ? 3 : 10];
            long bytes = 0;
            for (int i = 0; i < runs + 3; i++) {
                long before = sinks.stream().mapToLong(x -> x.bytes).sum();
                long t = System.nanoTime();
                dispatcher.onMessage(mover, Messages.findMatch(hust.chess.common.protocol.Values.MatchMode.RANDOM));
                dispatcher.onMessage(mover, Messages.cancelMatch());
                double took = since(t) / 2;
                if (i >= 3) {
                    fresh[i - 3] = took;
                    bytes = (sinks.stream().mapToLong(x -> x.bytes).sum() - before) / 2;
                }
            }
            for (int i = 0; i < old.length + 1; i++) {
                long t = System.nanoTime();
                oldOnlineListBroadcast(ids, names, ratings, friendsOf);
                if (i >= 1) {
                    old[i - 1] = since(t);
                }
            }
            double[] so = old.clone();
            double[] sf = fresh.clone();
            Arrays.sort(so);
            Arrays.sort(sf);
            line("| " + String.format("%,d", n) + " | " + stats(old) + " | " + stats(fresh) + " | "
                    + String.format("%.0f×", so[so.length / 2] / sf[sf.length / 2]) + " | " + String.format("%,d", bytes) + " |");
        }
    }

    // ====================================================================== 3. LOGIN burst

    private void loginBurst() throws Exception {
        line("");
        line("## 3. Nhiều LOGIN cùng lúc (PBKDF2 100 000 vòng) và một LEADERBOARD gửi giữa lúc đó");
        line("");
        line("LEADERBOARD do một người đã online gửi ngay sau khi các LOGIN bắt đầu: cho thấy request nhóm A–E phải"
                + " chờ sau các LOGIN trong hàng đợi của Lobby thread hay không.");
        line("");
        line("Hai lựa chọn: kiểm tra mật khẩu trong Lobby thread (như message list ghi) hoặc trên thread đọc của"
                + " chính client đó (Lobby chỉ làm phần \"đã online chưa → IDLE\").");
        line("");
        line("| Nơi lưu | Băm mật khẩu ở | LOGIN cùng lúc | tổng thời gian | LOGIN chậm nhất | LEADERBOARD chờ |");
        line("|---|---|---:|---:|---:|---:|");
        for (boolean db : mysql ? new boolean[] {true} : new boolean[] {false}) {
            for (boolean onReader : new boolean[] {false, true}) {
            for (int n : new int[] {20, 100}) {
                try (Running s = start(db, 100_000, n + 10, onReader)) {
                    Client watcher = new Client(s.port(), true).login("p" + id(n + 1));
                    List<Client> clients = new ArrayList<>();
                    for (int i = 0; i < n; i++) {
                        clients.add(new Client(s.port(), true));
                    }
                    CountDownLatch go = new CountDownLatch(1);
                    double[] each = new double[n];
                    List<Thread> threads = new ArrayList<>();
                    for (int i = 0; i < n; i++) {
                        int k = i;
                        Thread t = new Thread(() -> {
                            try {
                                go.await();
                                long start = System.nanoTime();
                                clients.get(k).send("LOGIN|p" + id(k) + "|123456");
                                clients.get(k).await("LOGIN_OK");
                                each[k] = since(start);
                            } catch (Exception e) {
                                each[k] = Double.NaN;
                            }
                        });
                        t.start();
                        threads.add(t);
                    }
                    long start = System.nanoTime();
                    go.countDown();
                    Thread.sleep(3);
                    watcher.drain();
                    long t = System.nanoTime();
                    watcher.send("LEADERBOARD");
                    watcher.await("LEADERBOARD");
                    double board = since(t);
                    for (Thread th : threads) {
                        th.join(120_000);
                    }
                    double total = since(start);
                    line(String.format("| %s | %s | %d | %.0f | %.0f | %.1f |", db ? "MySQL" : "RAM",
                            onReader ? "thread đọc của client" : "Lobby thread", n, total,
                            Arrays.stream(each).max().orElse(Double.NaN), board));
                    for (Client c : clients) {
                        c.close();
                    }
                    watcher.close();
                }
            }
            }
        }
    }

    // ====================================================================== 4. LEADERBOARD by table size

    private void leaderboardSize() throws Exception {
        line("");
        line("## 4. LEADERBOARD theo số tài khoản (store, không mạng)");
        line("");
        line("Cách cũ: đọc cả bảng đã sắp xếp (ranking) rồi lấy 20 dòng đầu và tìm hạng. Cách mới: RAM giữ 20 người"
                + " tốt nhất trong một lượt duyệt + đếm người xếp trên; MySQL dùng index: LIMIT 20 và COUNT(*) người"
                + " xếp trên (đúng cách message list mô tả).");
        line("");
        line("| tài khoản | RAM cũ | RAM mới | MySQL cũ | MySQL mới |");
        line("|---:|---:|---:|---:|---:|");
        for (int n : new int[] {1_000, 10_000, 40_000}) {
            InMemoryUserStore mem = new InMemoryUserStore();
            for (int i = 0; i < n; i++) {
                mem.add("p" + id(i), "x", id(i), 1000 + (i * 37) % 900);
            }
            String memOld = measure(5, 30, i -> {
                long t = System.nanoTime();
                oldLeaderboard(mem, id(i % n));
                return since(t);
            });
            String memCell = measure(5, 30, i -> {
                long t = System.nanoTime();
                mem.leaderboard(id(i % n), Protocol.LEADERBOARD_SIZE);
                return since(t);
            });
            String dbOld = "–";
            String dbCell = "–";
            if (mysql) {
                try (Running s = start(true, PasswordHasher.MIN_ITERATIONS, n)) {
                    Database db = (Database) s.db();
                    db.withConnection(c -> {
                        try (PreparedStatement p = c.prepareStatement("UPDATE users SET rating = 1000 + (CONV(id, 36, 10) * 37) % 900")) {
                            p.executeUpdate();
                        }
                        return null;
                    });
                    MySqlUserStore users = new MySqlUserStore(db, new PasswordHasher(PasswordHasher.MIN_ITERATIONS));
                    dbOld = measure(3, n >= 10_000 ? 10 : 20, i -> {
                        long t = System.nanoTime();
                        oldLeaderboard(users, id(i % n));
                        return since(t);
                    });
                    dbCell = measure(3, n >= 10_000 ? 20 : 30, i -> {
                        long t = System.nanoTime();
                        users.leaderboard(id(i % n), Protocol.LEADERBOARD_SIZE);
                        return since(t);
                    });
                }
            }
            line("| " + String.format("%,d", n) + " | " + memOld + " | " + memCell + " | " + dbOld + " | " + dbCell + " |");
        }
    }

    /** The first version of B3: the whole ranking, then the top 20 and the player's position in it. */
    private static UserStore.Leaderboard oldLeaderboard(UserStore store, String id) {
        List<hust.chess.server.auth.UserAccount> all = store.ranking();
        int myRank = 0;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id().equals(id)) {
                myRank = i + 1;
                break;
            }
        }
        return new UserStore.Leaderboard(myRank, all.subList(0, Math.min(Protocol.LEADERBOARD_SIZE, all.size())));
    }

    // ====================================================================== 5. matchmaking scan

    private void matchmakingScan() {
        line("");
        line("## 5. Quét hàng đợi RANKED khi Q người chờ mà không ghép được ai");
        line("");
        line("| Q đang chờ | một lần quét |");
        line("|---:|---:|");
        for (int q : new int[] {100, 500, 1_000}) { // setup sends ONLINE_LIST to everybody at each login: O(Q³), so no more than 1 000
            InMemoryUserStore users = new InMemoryUserStore();
            for (int i = 0; i < q; i++) {
                users.add("p" + id(i), "123456", id(i), 1000 + i * 400); // 400 apart: never within range
            }
            FakeScheduler clock = new FakeScheduler();
            Lobby lobby = new Lobby(users, new InMemoryFriendStore(), LobbyConfig.standard(), clock, Runnable::run, () -> true);
            lobby.startTimers();
            MessageDispatcher dispatcher = new MessageDispatcher(lobby);
            for (int i = 0; i < q; i++) {
                MessageSink sink = new CountingSink();
                dispatcher.onConnected(sink);
                dispatcher.onMessage(sink, Messages.login("p" + id(i), "123456"));
                dispatcher.onMessage(sink, Messages.findMatch(hust.chess.common.protocol.Values.MatchMode.RANKED));
            }
            double[] ms = new double[10];
            for (int i = 0; i < 10; i++) {
                long t = System.nanoTime();
                clock.advance(Duration.ofSeconds(5)); // one scan (timeouts are at 60 s)
                ms[i] = since(t);
            }
            line("| " + String.format("%,d", q) + " | " + stats(ms) + " |");
        }
    }

    // ====================================================================== 6. codec

    private void codec() throws Exception {
        line("");
        line("## 6. Đọc / tạo một dòng (MessageCodec), micro giây");
        line("");
        line("| việc | µs |");
        line("|---|---:|");
        List<OnlinePlayer> hundred = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            hundred.add(new OnlinePlayer(id(i), "p" + id(i), 1200 + i, PlayerStatus.IDLE, i % 3 == 0));
        }
        Message list = Messages.onlineList(hundred);
        String listLine = MessageCodec.encodeServerMessage(list);
        Message moved = Messages.moved("1001-1002", "e2e4",
                "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1", 600000, 600000);
        Map<String, Round> cases = new LinkedHashMap<>();
        cases.put("parse MOVE (client gửi)", i -> {
            MessageCodec.parseRequest("MOVE|1001-1002|e2e4");
            return 0;
        });
        cases.put("encode MOVED (có FEN)", i -> {
            MessageCodec.encodeServerMessage(moved);
            return 0;
        });
        cases.put("encode ONLINE_LIST 100 người", i -> {
            MessageCodec.encodeServerMessage(list);
            return 0;
        });
        cases.put("parse ONLINE_LIST 100 người (client)", i -> {
            MessageCodec.parseServerMessage(listLine);
            return 0;
        });
        for (Map.Entry<String, Round> e : cases.entrySet()) {
            int n = 20_000;
            for (int i = 0; i < n; i++) {
                e.getValue().run(i);
            }
            long t = System.nanoTime();
            for (int i = 0; i < n; i++) {
                e.getValue().run(i);
            }
            line(String.format("| %s | %.2f |", e.getKey(), (System.nanoTime() - t) / 1e3 / n));
        }
    }
}
