import java.awt.*;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.*;
import java.lang.reflect.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import javax.imageio.ImageIO;
import javax.swing.*;

/**
 * Live test of the client-side checks: the real Swing client (ChessClientApp) talks to a fake server inside this
 * program. The fake server sends normal lines and wrong ones (another room, a message that does not fit the state,
 * a broken line) and records every line the client sends. Clicks go to the real buttons, table and board.
 */
public class ClientCheck {
    static final List<String[]> results = new ArrayList<>(); // group, name, ok, detail
    static final LinkedBlockingQueue<String> sent = new LinkedBlockingQueue<>();
    static PrintWriter out;
    static Socket client;
    static Object app;
    static String group = "";
    static int shotNo = 0;
    static String ROOM = "T001-F001";

    // ------------------------------------------------------------------ fake server
    static void server(int port) throws Exception {
        ServerSocket ss = new ServerSocket(port);
        Thread t = new Thread(() -> {
            try {
                client = ss.accept();
                out = new PrintWriter(new OutputStreamWriter(client.getOutputStream(), StandardCharsets.UTF_8), true);
                BufferedReader in = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
                String line;
                while ((line = in.readLine()) != null) sent.add(line);
            } catch (IOException ignored) { }
        });
        t.setDaemon(true);
        t.start();
    }

    static void srv(String line) throws Exception { out.print(line + "\n"); out.flush(); Thread.sleep(450); }

    // ------------------------------------------------------------------ reflection and Swing
    static Object field(Object o, String n) throws Exception {
        Class<?> c = o.getClass();
        while (c != null) {
            try { Field f = c.getDeclaredField(n); f.setAccessible(true); return f.get(o); }
            catch (NoSuchFieldException e) { c = c.getSuperclass(); }
        }
        throw new NoSuchFieldException(n);
    }
    static Object call(Object o, String name, Class<?>[] t, Object... a) throws Exception {
        Method m = o.getClass().getDeclaredMethod(name, t); m.setAccessible(true); return m.invoke(o, a);
    }
    interface R { void run() throws Exception; }
    interface G<T> { T get() throws Exception; }
    static void edt(R r) throws Exception {
        SwingUtilities.invokeAndWait(() -> { try { r.run(); } catch (Exception e) { throw new RuntimeException(e); } });
    }
    static <T> T onEdt(G<T> g) throws Exception {
        Object[] box = new Object[1];
        edt(() -> box[0] = g.get());
        @SuppressWarnings("unchecked") T t = (T) box[0];
        return t;
    }
    static void later(R r) { SwingUtilities.invokeLater(() -> { try { r.run(); } catch (Exception e) { throw new RuntimeException(e); } }); }
    static void click(String ownerField, String button) throws Exception {
        Object owner = ownerField == null ? app : field(app, ownerField);
        AbstractButton b = (AbstractButton) field(owner, button);
        later(b::doClick);
        Thread.sleep(500);
    }
    static void clickText(String ownerField, String text) throws Exception {
        Container p = (Container) field(app, ownerField);
        edt(() -> { AbstractButton b = find(p, text); if (b == null) throw new RuntimeException("không thấy nút " + text); later(b::doClick); });
        Thread.sleep(500);
    }
    static AbstractButton find(Container c, String text) {
        for (Component x : c.getComponents()) {
            if (x instanceof AbstractButton b && b.isShowing() && text.equalsIgnoreCase(b.getText())) return b;
            if (x instanceof Container k) { AbstractButton r = find(k, text); if (r != null) return r; }
        }
        return null;
    }
    static boolean clickInDialog(String text) throws Exception {
        boolean[] done = {false};
        edt(() -> {
            for (Window w : Window.getWindows())
                if (w instanceof JDialog d && d.isVisible()) {
                    AbstractButton b = find(d.getContentPane(), text);
                    if (b != null) { later(b::doClick); done[0] = true; return; }
                }
        });
        Thread.sleep(600);
        return done[0];
    }
    static boolean dialogOpen() throws Exception {
        return onEdt(() -> { for (Window w : Window.getWindows()) if (w instanceof JDialog d && d.isVisible()) return true; return false; });
    }
    static String log() throws Exception { return onEdt(() -> ((JTextArea) field(app, "logArea")).getText()); }
    static String toast() throws Exception { return onEdt(() -> ((JLabel) field(field(app, "toast"), "text")).getText()); }
    static String screen() throws Exception { return onEdt(() -> (String) field(app, "screen")); }
    static Object gp() throws Exception { return field(app, "gamePanel"); }
    static Object lobby() throws Exception { return field(app, "lobbyPanel"); }
    static Object login() throws Exception { return field(app, "loginPanel"); }
    static String fen() throws Exception { return onEdt(() -> (String) call(field(gp(), "board"), "fen", new Class<?>[]{})); }
    static boolean flag(Object o, String f) throws Exception { return onEdt(() -> (Boolean) field(o, f)); }
    static String text(Object o, String f) throws Exception { return onEdt(() -> ((JLabel) field(o, f)).getText()); }
    static boolean enabled(Object o, String f) throws Exception { return onEdt(() -> ((Component) field(o, f)).isEnabled()); }
    static boolean visible(Object o, String f) throws Exception { return onEdt(() -> ((Component) field(o, f)).isVisible()); }

    /** A real mouse press on a square of the board (file 0..7 = a..h, rank 0..7 = 1..8; white at the bottom). */
    static void square(String sq) throws Exception {
        int file = sq.charAt(0) - 'a', rank = sq.charAt(1) - '1';
        edt(() -> {
            JComponent view = (JComponent) field(gp(), "view");
            int c = (Integer) call(view, "cell", new Class<?>[]{});
            int ox = (Integer) call(view, "originX", new Class<?>[]{});
            int oy = (Integer) call(view, "originY", new Class<?>[]{});
            int x = ox + file * c + c / 2, y = oy + (7 - rank) * c + c / 2;
            view.dispatchEvent(new MouseEvent(view, MouseEvent.MOUSE_PRESSED, System.currentTimeMillis(),
                    MouseEvent.BUTTON1_DOWN_MASK, x, y, 1, false, MouseEvent.BUTTON1));
            view.dispatchEvent(new MouseEvent(view, MouseEvent.MOUSE_RELEASED, System.currentTimeMillis(),
                    0, x, y, 1, false, MouseEvent.BUTTON1));
        });
        Thread.sleep(250);
    }
    static void boardMove(String from, String to) throws Exception { square(from); square(to); Thread.sleep(300); }

    /** A real click on the action button of a row of the online table. */
    static void rowButton(String name) throws Exception {
        edt(() -> {
            JTable table = (JTable) field(lobby(), "table");
            for (int r = 0; r < table.getRowCount(); r++) {
                Object p = ((java.util.List<?>) field(field(lobby(), "players"), "rows")).get(table.convertRowIndexToModel(r));
                if (name.equals(p.getClass().getMethod("name").invoke(p))) {
                    Rectangle rect = table.getCellRect(r, 1, true);
                    int x = rect.x + rect.width / 2, y = rect.y + rect.height / 2;
                    table.dispatchEvent(new MouseEvent(table, MouseEvent.MOUSE_CLICKED, System.currentTimeMillis(), 0,
                            x, y, 1, false, MouseEvent.BUTTON1));
                    return;
                }
            }
            throw new RuntimeException("no row " + name);
        });
        Thread.sleep(500);
    }

    static void shot(String name) throws Exception {
        Thread.sleep(500);
        BufferedImage img = new Robot().createScreenCapture(new Rectangle(0, 0, 1150, 880));
        ImageIO.write(img, "png", new File(String.format("shots/%02d_%s.png", ++shotNo, name)));
    }

    // ------------------------------------------------------------------ checks
    static String expectSent(String exact) throws Exception {
        String s = sent.poll(2, TimeUnit.SECONDS);
        if (s == null) throw new AssertionError("client gửi gì cả, mong đợi: " + exact);
        if (!s.equals(exact)) throw new AssertionError("client gửi " + s + ", mong đợi: " + exact);
        return s;
    }
    static void expectNothingSent() throws Exception {
        String s = sent.poll(900, TimeUnit.MILLISECONDS);
        if (s != null) throw new AssertionError("client không được gửi, nhưng đã gửi: " + s);
    }
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
    static int logMark;
    static void markLog() throws Exception { logMark = log().length(); }
    static String newLog() throws Exception { return log().substring(logMark); }
    static String logHas(String part) throws Exception {
        String n = newLog();
        for (String l : n.split("\n")) if (l.contains(part)) return l.trim();
        throw new AssertionError("log không có dòng chứa: " + part + " | log mới: " + n.replace("\n", " / "));
    }

    interface Case { String run() throws Exception; }
    static void test(String name, Case c) {
        try {
            sent.clear();
            String d = c.run();
            results.add(new String[] {group, name, "ĐẠT", d == null ? "" : d});
        } catch (Throwable e) {
            Throwable t = e instanceof InvocationTargetException i ? i.getCause() : e;
            results.add(new String[] {group, name, "LỖI", String.valueOf(t.getMessage())});
        }
    }

    static void fill(boolean register, String user, String pass, String confirm) throws Exception {
        edt(() -> {
            Object lp = login();
            call(lp, "setMode", new Class<?>[]{boolean.class}, register);
            ((JTextField) field(lp, "username")).setText(user);
            ((JPasswordField) field(lp, "password")).setText(pass);
            if (confirm != null) ((JPasswordField) field(lp, "confirm")).setText(confirm);
        });
        Thread.sleep(200);
    }
    static String loginNotes() throws Exception {
        Object lp = login();
        return onEdt(() -> ((JLabel) field(lp, "userNote")).getText() + " | " + ((JLabel) field(lp, "passNote")).getText()
                + " | " + ((JLabel) field(lp, "confirmNote")).getText() + " | " + ((JLabel) field(lp, "message")).getText())
                .replaceAll("<[^>]+>", "").replaceAll("\\s+", " ").trim();
    }

    static final String FEN0 = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";
    static final String FEN1 = "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1";
    static final String FEN2 = "rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2";

    public static void main(String[] args) throws Exception {
        int port = 5399;
        new File("shots").mkdirs();
        server(port);
        Class<?> c = Class.forName("hust.chess.client.ui.ChessClientApp");
        Constructor<?> k = c.getDeclaredConstructor(String.class, int.class);
        k.setAccessible(true);
        edt(() -> {
            app = k.newInstance("127.0.0.1", port);
            Method o = c.getDeclaredMethod("open"); o.setAccessible(true); o.invoke(app);
            ((JFrame) field(app, "frame")).setLocation(0, 0);
        });
        Thread.sleep(2500);

        // ================================================================== A: login screen
        group = "A. Màn đăng nhập / đăng ký";
        test("Tên để trống → báo lỗi dưới ô, KHÔNG gửi gì", () -> {
            fill(false, "", "123456", null); click("loginPanel", "submit");
            expectNothingSent(); return loginNotes();
        });
        test("Đăng ký tên 2 ký tự (ab) → báo lỗi, KHÔNG gửi REGISTER", () -> {
            fill(true, "ab", "123456", "123456"); click("loginPanel", "create");
            expectNothingSent(); String n = loginNotes(); shot("dang_ky_ten_sai"); return n;
        });
        test("Đăng ký mật khẩu 3 ký tự → báo lỗi, KHÔNG gửi", () -> {
            fill(true, "trieu99", "abc", "abc"); click("loginPanel", "create");
            expectNothingSent(); return loginNotes();
        });
        test("Đăng ký 2 mật khẩu không khớp → báo lỗi, KHÔNG gửi", () -> {
            fill(true, "trieu99", "123456", "654321"); click("loginPanel", "create");
            expectNothingSent(); String n = loginNotes(); shot("mat_khau_khong_khop"); return n;
        });
        test("Đăng nhập tên có ký tự | → báo lỗi, KHÔNG gửi (tránh vỡ giao thức)", () -> {
            fill(false, "tri|eu", "123456", null); click("loginPanel", "submit");
            expectNothingSent(); return loginNotes();
        });
        test("Đăng ký hợp lệ → gửi REGISTER; server trả USERNAME_TAKEN → lỗi hiện dưới ô tên", () -> {
            fill(true, "trieu99", "123456", "123456"); click("loginPanel", "create");
            String s = expectSent("REGISTER|trieu99|123456");
            srv("REGISTER_FAIL|USERNAME_TAKEN");
            String n = loginNotes(); check(n.length() > 3, "không thấy lỗi"); return s + " → " + n;
        });
        test("Đang chờ server trả lời đăng nhập → bấm lần 2 KHÔNG gửi thêm", () -> {
            fill(false, "trieu", "123456", null); click("loginPanel", "submit");
            String s = expectSent("LOGIN|trieu|123456");
            click("loginPanel", "submit");
            expectNothingSent(); return s + " (chỉ 1 lần)";
        });
        test("LOGIN_OK → sang sảnh; ONLINE_LIST hiện đủ người", () -> {
            srv("LOGIN_OK|1500|T001");
            srv("ONLINE_LIST|4|S001:lan:1400:IDLE:N|F001:minh:1450:IDLE:Y|F002:binh:1610:PLAYING:Y|F003:hoa:1380:IDLE:Y");
            check("LOBBY".equalsIgnoreCase(screen()), "màn hình = " + screen());
            int rows = onEdt(() -> ((JTable) field(lobby(), "table")).getRowCount());
            check(rows == 4, "số dòng = " + rows);
            shot("sanh");
            return "màn " + screen() + ", " + rows + " người";
        });

        // ================================================================== B: lobby
        group = "B. Sảnh: kết bạn, mời, tìm trận";
        test("Kết bạn bằng id sai mẫu (K7) → báo lỗi, KHÔNG gửi ADD_FRIEND", () -> {
            edt(() -> ((JTextField) field(lobby(), "friendId")).setText("K7"));
            click("lobbyPanel", "addFriendById");
            expectNothingSent(); return "toast: " + toast();
        });
        test("Kết bạn bằng id đúng (S001) → gửi ADD_FRIEND|S001", () -> {
            edt(() -> ((JTextField) field(lobby(), "friendId")).setText("S001"));
            click("lobbyPanel", "addFriendById");
            String s = expectSent("ADD_FRIEND|S001");
            srv("ADD_FRIEND_FAIL|ALREADY_FRIEND");
            return s;
        });
        test("Nút ở dòng người CHƯA là bạn (lan) → gửi ADD_FRIEND, KHÔNG gửi INVITE", () -> {
            rowButton("lan");
            return expectSent("ADD_FRIEND|S001");
        });
        test("Nút ở dòng bạn đang chơi (binh) → KHÔNG gửi INVITE, báo lý do", () -> {
            rowButton("binh");
            expectNothingSent(); return "toast: " + toast();
        });
        test("Nút ở dòng bạn đang tìm trận (hoa) → KHÔNG gửi INVITE, báo lý do", () -> {
            srv("ONLINE_LIST|4|S001:lan:1400:IDLE:N|F001:minh:1450:IDLE:Y|F002:binh:1610:PLAYING:Y|F003:hoa:1380:SEARCHING:Y");
            rowButton("hoa");
            expectNothingSent();
            String t = toast();
            srv("ONLINE_LIST|4|S001:lan:1400:IDLE:N|F001:minh:1450:IDLE:Y|F002:binh:1610:PLAYING:Y|F003:hoa:1380:IDLE:Y");
            return "toast: " + t;
        });
        test("Nút ở dòng bạn rảnh (minh) → gửi INVITE|F001", () -> {
            rowButton("minh");
            String s = expectSent("INVITE|F001");
            srv("INVITE_OK|F001");
            shot("dang_cho_minh_tra_loi");
            return s;
        });
        test("Đang chờ lời mời → mời người thứ hai (hoa) KHÔNG gửi; 2 nút tìm trận bị khóa", () -> {
            rowButton("hoa");
            expectNothingSent();
            check(!enabled(lobby(), "random") && !enabled(lobby(), "ranked"), "nút tìm trận vẫn bấm được");
            return "toast: " + toast();
        });
        test("INVITE_EXPIRED|F001|TIMEOUT → hết chờ, nút tìm trận mở lại", () -> {
            srv("INVITE_EXPIRED|F001|TIMEOUT");
            check(onEdt(() -> field(lobby(), "pendingInviteTo")) == null, "vẫn đang chờ");
            check(enabled(lobby(), "random"), "nút tìm trận vẫn khóa");
            return "toast: " + toast();
        });
        test("Nhận 2 lời mời cùng lúc → thẻ lời mời có 2 dòng", () -> {
            srv("INVITED|F001|minh");
            srv("INVITED|F003|hoa");
            int n = onEdt(() -> ((Map<?, ?>) field(field(lobby(), "incoming"), "rows")).size());
            check(n == 2, "số lời mời = " + n);
            shot("hai_loi_moi");
            return n + " lời mời";
        });
        test("INVITE_EXPIRED|F003|CANCELLED → còn 1 lời mời", () -> {
            srv("INVITE_EXPIRED|F003|CANCELLED");
            int n = onEdt(() -> ((Map<?, ?>) field(field(lobby(), "incoming"), "rows")).size());
            check(n == 1, "số lời mời = " + n);
            return n + " lời mời; toast: " + toast();
        });
        test("INVITE_EXPIRED cho người không mời mình (ZZZ9) → bỏ qua, ghi log", () -> {
            markLog();
            srv("INVITE_EXPIRED|ZZZ9|TIMEOUT");
            return logHas("bỏ qua INVITE_EXPIRED");
        });
        test("Bấm Đấu nhanh → gửi FIND_MATCH|RANDOM; FIND_MATCH_OK xóa hết lời mời đang nhận", () -> {
            click("lobbyPanel", "random");
            String s = expectSent("FIND_MATCH|RANDOM");
            srv("FIND_MATCH_OK|RANDOM");
            int n = onEdt(() -> ((Map<?, ?>) field(field(lobby(), "incoming"), "rows")).size());
            check(n == 0, "còn " + n + " lời mời");
            shot("dang_tim_tran");
            return s + "; còn " + n + " lời mời";
        });
        test("Đang tìm trận → nút mời/kết bạn KHÔNG gửi gì", () -> {
            rowButton("hoa");
            rowButton("lan");
            expectNothingSent();
            check(!enabled(lobby(), "addFriendById"), "ô kết bạn vẫn mở");
            return "không gửi INVITE / ADD_FRIEND";
        });
        test("Đang tìm trận mà có INVITED → bỏ qua, ghi log (server chỉ mời người rảnh)", () -> {
            markLog();
            srv("INVITED|F003|hoa");
            int n = onEdt(() -> ((Map<?, ?>) field(field(lobby(), "incoming"), "rows")).size());
            check(n == 0, "đã thêm lời mời");
            return logHas("bỏ qua INVITED");
        });
        test("Dòng sai giao thức từ server (MOVED|abc) → ghi log, client vẫn chạy", () -> {
            markLog();
            srv("MOVED|abc");
            srv("XYZ|1");
            String l = logHas("không đúng giao thức");
            check("LOBBY".equalsIgnoreCase(screen()), "màn hình đổi");
            return l;
        });
        test("MOVED khi đang ở sảnh (không có ván) → bỏ qua, ghi log", () -> {
            markLog();
            srv("MOVED|X001-Y001|e2e4|" + FEN1 + "|600000|600000");
            return logHas("bỏ qua MOVED");
        });
        test("Hủy tìm → gửi CANCEL_MATCH", () -> {
            click("lobbyPanel", "cancel");
            String s = expectSent("CANCEL_MATCH");
            srv("CANCEL_MATCH_OK");
            return s;
        });

        // ================================================================== C: in the game
        group = "C. Trong ván";
        test("MATCH_FOUND → sang màn ván, mình cầm trắng", () -> {
            srv("MATCH_FOUND|" + ROOM + "|WHITE|minh|1450|INVITE|600");
            check("GAME".equalsIgnoreCase(screen()), "màn hình = " + screen());
            shot("vao_van");
            return "màn " + screen() + ", phòng " + onEdt(() -> call(gp(), "room", new Class<?>[]{}));
        });
        test("Bấm quân đối thủ (e7) → không chọn được, KHÔNG gửi", () -> {
            boardMove("e7", "e5");
            expectNothingSent(); return "không gửi";
        });
        test("Nước sai luật (e2→e5) → client không cho đi, KHÔNG gửi MOVE", () -> {
            boardMove("e2", "e5");
            expectNothingSent(); return "không gửi";
        });
        test("Đi e2→e4 → gửi MOVE; bàn cờ CHƯA đổi tới khi server trả MOVED", () -> {
            boardMove("e2", "e4");
            String s = expectSent("MOVE|" + ROOM + "|e2e4");
            check(fen().startsWith("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/"), "bàn cờ đã đổi: " + fen());
            shot("cho_server_xac_nhan");
            return s + "; bàn cờ vẫn là thế ban đầu";
        });
        test("Đang chờ server → đi thêm nước d2→d4 bị khóa, KHÔNG gửi", () -> {
            check(flag(gp(), "waitingServer"), "bàn cờ không khóa");
            boardMove("d2", "d4");
            expectNothingSent(); return "bàn cờ khóa (waitingServer = true)";
        });
        test("MOVED|room|e2e4|FEN → bàn cờ vẽ theo FEN của server, mở khóa, tới lượt đen", () -> {
            srv("MOVED|" + ROOM + "|e2e4|" + FEN1 + "|598000|600000");
            check(fen().startsWith("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b"), "FEN = " + fen());
            check(!flag(gp(), "waitingServer"), "vẫn khóa");
            return fen();
        });
        test("Chưa tới lượt mình → bấm quân trắng (d2→d4) KHÔNG gửi", () -> {
            boardMove("d2", "d4");
            expectNothingSent(); return "không gửi";
        });
        test("MOVED của phòng KHÁC → bỏ qua, bàn cờ không đổi, ghi log", () -> {
            markLog();
            String before = fen();
            srv("MOVED|X001-Y001|d7d5|rnbqkbnr/ppp1pppp/8/3p4/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2|1|1");
            check(fen().equals(before), "bàn cờ đã đổi");
            return logHas("bỏ qua MOVED");
        });
        test("MOVED đúng phòng của đen (e7e5) → tới lượt mình", () -> {
            srv("MOVED|" + ROOM + "|e7e5|" + FEN2 + "|598000|597000");
            check(fen().equals(FEN2) || fen().startsWith("rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w"), fen());
            return fen();
        });
        test("Server trả MOVE_REJECTED → bàn cờ không đổi, mở khóa, báo lý do; đi lại được", () -> {
            boardMove("g1", "f3");
            expectSent("MOVE|" + ROOM + "|g1f3");
            srv("MOVE_REJECTED|" + ROOM + "|NOT_YOUR_TURN");
            check(!flag(gp(), "waitingServer"), "vẫn khóa");
            check(fen().startsWith("rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w"), "bàn cờ đã đổi");
            String st = text(gp(), "status").replaceAll("<[^>]+>", "");
            shot("bi_tu_choi");
            boardMove("g1", "f3");
            String again = expectSent("MOVE|" + ROOM + "|g1f3");
            srv("MOVED|" + ROOM + "|g1f3|rnbqkbnr/pppp1ppp/8/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R b KQkq - 1 2|590000|597000");
            return "báo: " + st + "; gửi lại: " + again;
        });
        test("DRAW_OFFERED của phòng khác → bỏ qua, không hiện hộp hòa", () -> {
            markLog();
            srv("DRAW_OFFERED|X001-Y001");
            check(!visible(gp(), "drawBox"), "hộp hòa hiện");
            return logHas("bỏ qua DRAW_OFFERED");
        });
        test("GAME_OVER của phòng khác → bỏ qua, ván vẫn tiếp tục", () -> {
            markLog();
            srv("GAME_OVER|X001-Y001|WHITE_WIN|RESIGN|0");
            check(onEdt(() -> (Boolean) call(gp(), "isPlaying", new Class<?>[]{})), "ván bị kết thúc");
            check(!dialogOpen(), "có hộp kết quả");
            return logHas("bỏ qua GAME_OVER");
        });
        test("MATCH_FOUND khi đang chơi → bỏ qua, không mở ván thứ hai", () -> {
            markLog();
            srv("MATCH_FOUND|Q001-T001|BLACK|lan|1400|RANDOM|600");
            check(ROOM.equals(onEdt(() -> call(gp(), "room", new Class<?>[]{}))), "đã đổi phòng");
            return logHas("bỏ qua MATCH_FOUND");
        });
        test("INVITED khi đang chơi → bỏ qua, ghi log", () -> {
            markLog();
            srv("INVITED|F003|hoa");
            return logHas("bỏ qua INVITED");
        });
        test("Đối thủ đề nghị hòa → hiện hộp hòa; bấm Không → gửi DECLINE_DRAW, hộp tắt", () -> {
            srv("MOVED|" + ROOM + "|b8c6|r1bqkbnr/pppp1ppp/2n5/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq - 2 3|590000|590000");
            srv("DRAW_OFFERED|" + ROOM);
            check(visible(gp(), "drawBox"), "không hiện hộp hòa");
            shot("doi_thu_de_nghi_hoa");
            clickText("gamePanel", "Không");
            String s = expectSent("DECLINE_DRAW|" + ROOM);
            check(!visible(gp(), "drawBox"), "hộp hòa chưa tắt");
            return "hộp hòa hiện; " + s;
        });
        test("Bấm ½ → gửi OFFER_DRAW; đang chờ trả lời thì nút ½ khóa, bấm lại KHÔNG gửi", () -> {
            click("gamePanel", "offerDraw");
            String s = expectSent("OFFER_DRAW|" + ROOM);
            check(!enabled(gp(), "offerDraw"), "nút ½ vẫn mở");
            click("gamePanel", "offerDraw");
            expectNothingSent();
            srv("DRAW_DECLINED|" + ROOM);
            check(enabled(gp(), "offerDraw"), "nút ½ không mở lại");
            return s + " (1 lần); DRAW_DECLINED → nút mở lại";
        });
        test("Đề nghị hòa đủ 3 lần → nút ½ khóa hẳn, KHÔNG gửi lần 4", () -> {
            for (int i = 0; i < 2; i++) {
                click("gamePanel", "offerDraw");
                expectSent("OFFER_DRAW|" + ROOM);
                srv("DRAW_DECLINED|" + ROOM);
            }
            check(!enabled(gp(), "offerDraw"), "nút ½ vẫn mở sau 3 lần");
            click("gamePanel", "offerDraw");
            expectNothingSent();
            return "tooltip: " + onEdt(() -> ((JComponent) field(gp(), "offerDraw")).getToolTipText());
        });
        test("Bấm cờ trắng → hỏi xác nhận; chọn Chơi tiếp → KHÔNG gửi RESIGN", () -> {
            click("gamePanel", "resign");
            check(dialogOpen(), "không có hộp xác nhận");
            shot("xac_nhan_xin_thua");
            check(clickInDialog("Chơi tiếp"), "không thấy nút Chơi tiếp");
            expectNothingSent();
            return "có hỏi lại, không gửi";
        });
        test("Xác nhận Xin thua → gửi RESIGN; GAME_OVER đúng phòng → hiện kết quả, bàn cờ khóa", () -> {
            click("gamePanel", "resign");
            check(clickInDialog("Xin thua"), "không thấy nút Xin thua");
            String s = expectSent("RESIGN|" + ROOM);
            srv("GAME_OVER|" + ROOM + "|BLACK_WIN|RESIGN|0");
            Thread.sleep(500);
            check(dialogOpen(), "không hiện kết quả");
            check(!onEdt(() -> (Boolean) call(gp(), "isPlaying", new Class<?>[]{})), "vẫn đang chơi");
            shot("ket_qua");
            for (String b : new String[] {"Về sảnh", "Đóng", "OK", "Xem lại bàn cờ"}) if (clickInDialog(b)) break;
            boardMove("f1", "c4");
            expectNothingSent();
            return s + " → kết quả hiện, đi quân sau đó không gửi";
        });
        test("Sau khi ván kết thúc, GAME_OVER đến lần nữa → không cộng điểm 2 lần", () -> {
            int before = onEdt(() -> (Integer) field(app, "myRating"));
            srv("GAME_OVER|" + ROOM + "|BLACK_WIN|RESIGN|-16");
            int after = onEdt(() -> (Integer) field(app, "myRating"));
            check(before == after, "rating đổi " + before + " → " + after);
            return "rating giữ " + after;
        });

        // ================================================================== D: connection
        group = "D. Kết nối";
        test("Server đóng kết nối → về màn đăng nhập, báo mất kết nối", () -> {
            edt(() -> call(app, "backToLobby", new Class<?>[]{}));
            client.close();
            Thread.sleep(1200);
            check("LOGIN".equalsIgnoreCase(screen()), "màn hình = " + screen());
            String n = loginNotes();
            check(n.contains("Mất kết nối"), n);
            shot("mat_ket_noi");
            return n;
        });

        // ------------------------------------------------------------------ report
        StringBuilder sb = new StringBuilder();
        String g = null;
        int ok = 0;
        for (String[] r : results) {
            if (!r[0].equals(g)) {
                g = r[0];
                String gg = g;
                long n = results.stream().filter(x -> x[0].equals(gg)).count();
                long p = results.stream().filter(x -> x[0].equals(gg) && x[2].equals("ĐẠT")).count();
                sb.append("\n== ").append(g).append(": ").append(p).append("/").append(n).append(" đạt\n");
            }
            if (r[2].equals("ĐẠT")) ok++;
            sb.append("  [").append(r[2]).append("] ").append(r[1]).append("\n");
            if (!r[3].isEmpty()) sb.append("         ").append(r[3]).append("\n");
        }
        sb.append("\nTỔNG: ").append(ok).append("/").append(results.size()).append(" trường hợp đạt\n");
        System.out.println(sb);
        try (Writer w = new OutputStreamWriter(new FileOutputStream("client_log.txt"), StandardCharsets.UTF_8)) { w.write(log()); }
        System.exit(0);
    }
}
