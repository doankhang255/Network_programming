package hust.chess.client.ui;

import hust.chess.client.net.ServerConnection;
import hust.chess.common.net.MessageLog;
import hust.chess.common.protocol.Message;
import hust.chess.common.protocol.Messages;
import hust.chess.common.protocol.ProtocolException;
import hust.chess.common.protocol.Values.Colour;
import hust.chess.common.protocol.Values.EndReason;
import hust.chess.common.protocol.Values.GameMode;
import hust.chess.common.protocol.Values.GameResult;
import hust.chess.common.protocol.Values.MatchMode;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Point;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.swing.BorderFactory;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.WindowConstants;

/**
 * The Swing client: one window with three screens (log in, lobby, game) and the message log.
 *
 * <p>Threads: the connection's listener thread reads every line the server pushes; each message is handed
 * to the Swing thread ({@code invokeLater}) and handled in {@link #handle}, the only place that reacts to the
 * server. Lines are written by one sender thread, so the window never waits for the network.
 * Every line sent and received is printed by the shared Connection (console) and shown in the log panel.
 */
public final class ChessClientApp {

    private static final String LOGIN = "login";
    private static final String LOBBY = "lobby";
    private static final String GAME = "game";

    private final String host;
    private final int port;
    private final JFrame frame = new JFrame("Cờ vua Online");
    private final CardLayout cards = new CardLayout();
    private final JPanel screens = new JPanel(cards);
    private final LoginPanel loginPanel = new LoginPanel(this);
    private final LobbyPanel lobbyPanel = new LobbyPanel(this);
    private final GamePanel gamePanel = new GamePanel(this);
    private final JTextArea logArea = new JTextArea(8, 80);
    private final AppBar appBar = new AppBar();
    private final Widgets.Toast toast = new Widgets.Toast();
    private final JScrollPane logScroll = new JScrollPane(logArea);
    private final ExecutorService sender = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "sender");
        t.setDaemon(true);
        return t;
    });

    private volatile ServerConnection connection;
    private String screen = LOGIN;
    private String myId;
    private String myName;
    private int myRating;
    private boolean exiting;
    private boolean loggingOut;
    /** Username of the last LOGIN sent: the server does not send the player's own name back. */
    private String pendingUsername = "";
    /** One window per invitation received (several can be open at once), by inviter id. */
    private final Map<String, InviteDialog> inviteDialogs = new LinkedHashMap<>();

    private ChessClientApp(String host, int port) {
        this.host = host;
        this.port = port;
    }

    /** Opens the window and connects to the server. */
    public static void launch(String host, int port) {
        SwingUtilities.invokeLater(() -> {
            Theme.install();
            new ChessClientApp(host, port).open();
        });
    }

    private void open() {
        screens.add(loginPanel, LOGIN);
        screens.add(lobbyPanel, LOBBY);
        screens.add(gamePanel, GAME);

        logArea.setEditable(false);
        logArea.setFont(Theme.mono(Font.PLAIN, 12));
        logArea.setBackground(new Color(0x1B1A18));
        logArea.setForeground(new Color(0xA8C68F));
        logArea.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        logScroll.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER));
        logScroll.setVisible(false);
        Widgets.FlatButton showLog = Widgets.button("Hiện log message", Widgets.Kind.GHOST);
        showLog.setFont(Theme.font(Font.PLAIN, 12));
        showLog.setBorder(BorderFactory.createEmptyBorder(4, 10, 5, 10));
        showLog.addActionListener(e -> {
            logScroll.setVisible(!logScroll.isVisible());
            showLog.setText(logScroll.isVisible() ? "Ẩn log message" : "Hiện log message");
            frame.getContentPane().revalidate();
        });
        JPanel logBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        logBar.setBackground(Theme.SURFACE);
        logBar.add(showLog);
        JLabel logHint = Widgets.label("mọi dòng SEND / RECV, giống log trên terminal", Font.PLAIN, 12, Theme.TEXT_3);
        logBar.add(logHint);
        JPanel bottom = new JPanel(new BorderLayout());
        bottom.add(logBar, BorderLayout.NORTH);
        bottom.add(logScroll, BorderLayout.CENTER);

        appBar.leaderboard.addActionListener(e -> leaderboard());
        appBar.logout.addActionListener(e -> {
            if (Dialogs.confirm(frame, "Đăng xuất?", "Bạn sẽ rời sảnh và quay về màn hình đăng nhập.", "Đăng xuất",
                    "Ở lại", false)) {
                logout();
            }
        });

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Theme.BACKGROUND);
        root.add(appBar, BorderLayout.NORTH);
        root.add(screens, BorderLayout.CENTER);
        root.add(bottom, BorderLayout.SOUTH);
        frame.setContentPane(root);
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                quit();
            }
        });
        frame.setMinimumSize(new Dimension(1000, 700));
        frame.setSize(new Dimension(1180, 820));
        frame.setLocationRelativeTo(null);
        show(LOGIN);
        frame.setVisible(true);
        connect();
    }

    // =========================== connection ===========================

    private void connect() {
        loginPanel.setServer("Server " + host + ":" + port);
        loginPanel.setConnected(false);
        loginPanel.showInfo("Đang kết nối…");
        sender.execute(() -> {
            try {
                ServerConnection c = ServerConnection.connect(host, port, new ServerConnection.Listener() {
                    @Override
                    public void onMessage(Message message) {
                        SwingUtilities.invokeLater(() -> handle(message));
                    }

                    @Override
                    public void onInvalidLine(String line, ProtocolException error) {
                        SwingUtilities.invokeLater(() -> appendLog("!! dòng không đúng giao thức: " + error.getMessage()));
                    }

                    @Override
                    public void onDisconnected() {
                        SwingUtilities.invokeLater(() -> disconnected());
                    }
                }, MessageLog.tee(MessageLog.console(), uiLog()));
                connection = c;
                SwingUtilities.invokeLater(() -> {
                    loginPanel.setConnected(true);
                    loginPanel.showInfo("Đã kết nối tới " + host + ":" + port + ".");
                });
            } catch (IOException e) {
                SwingUtilities.invokeLater(() -> {
                    loginPanel.setConnected(false);
                    loginPanel.showError("Không kết nối được tới " + host + ":" + port + " (" + e.getMessage() + ").");
                });
            }
        });
    }

    void reconnect() {
        connect();
    }

    private MessageLog uiLog() {
        return new MessageLog() {
            @Override
            public void sent(String peer, String line) {
                SwingUtilities.invokeLater(() -> appendLog(stamp() + " SEND to   [" + peer + "] " + line));
            }

            @Override
            public void received(String peer, String line) {
                SwingUtilities.invokeLater(() -> appendLog(stamp() + " RECV from [" + peer + "] " + line));
            }
        };
    }

    private static String stamp() {
        return java.time.LocalTime.now().format(MessageLog.TIME);
    }

    private void appendLog(String line) {
        logArea.append(line + "\n");
        logArea.setCaretPosition(logArea.getDocument().getLength());
    }

    private void send(Message message) {
        ServerConnection c = connection;
        if (c == null) {
            return;
        }
        sender.execute(() -> {
            try {
                c.send(message);
            } catch (IOException e) {
                c.close(); // onDisconnected follows
            } catch (IllegalArgumentException e) { // a field the protocol does not allow
                SwingUtilities.invokeLater(() -> appendLog("!! không gửi được: " + e.getMessage()));
            }
        });
    }

    private void disconnected() {
        connection = null;
        closeInviteDialogs();
        gamePanel.leave();
        lobbyPanel.reset();
        myId = null;
        if (exiting) {
            return;
        }
        if (loggingOut) { // LOGOUT has no answer: the server just closes; open a new connection for the next login
            loggingOut = false;
            connect();
            return;
        }
        loginPanel.reset();
        loginPanel.setConnected(false);
        loginPanel.showError("Mất kết nối với server.");
        show(LOGIN);
    }

    /** Window closed: during a game RESIGN first (spec F6), then LOGOUT (E1), then exit. */
    private void quit() {
        if (gamePanel.isPlaying()) {
            if (!Dialogs.confirm(frame, "Thoát giữa ván?", "Thoát bây giờ sẽ tính là bạn xin thua.", "Thoát",
                    "Chơi tiếp", true)) {
                return;
            }
            send(Messages.resign(gamePanel.room()));
        } else if (myId != null) {
            send(Messages.logout());
        }
        exiting = true;
        ServerConnection c = connection;
        sender.execute(() -> {
            if (c != null) {
                c.close();
            }
            System.exit(0);
        });
    }

    /** Short message at the bottom of the window. */
    void toast(String text, Widgets.Toast.Type type) {
        toast.show(frame.getRootPane(), text, type);
    }

    private void show(String name) {
        screen = name;
        cards.show(screens, name);
        appBar.setVisible(!name.equals(LOGIN));
        appBar.leaderboard.setEnabled(name.equals(LOBBY));
        appBar.logout.setEnabled(name.equals(LOBBY));
        if (myId != null) {
            appBar.setMe(myName, myId, myRating);
        }
        frame.setTitle(switch (name) {
            case LOBBY -> "Cờ vua Online – Sảnh – " + myName + " (" + myId + ")";
            case GAME -> "Cờ vua Online – Ván " + gamePanel.room() + " – " + myName;
            default -> "Cờ vua Online";
        });
    }

    // =========================== actions from the screens ===========================

    void register(String user, String pass) {
        send(Messages.register(user, pass));
    }

    void login(String user, String pass) {
        pendingUsername = user;
        send(Messages.login(user, pass));
    }

    void addFriend(String id) {
        send(Messages.addFriend(id));
    }

    void leaderboard() {
        send(Messages.leaderboardRequest());
    }

    void findMatch(MatchMode mode) {
        send(Messages.findMatch(mode));
    }

    void cancelMatch() {
        send(Messages.cancelMatch());
    }

    void invite(String id) {
        send(Messages.invite(id));
    }

    void cancelInvite(String id) {
        send(Messages.cancelInvite(id));
    }

    void logout() {
        loggingOut = true;
        send(Messages.logout()); // no answer: the server closes the connection
        myId = null;
        lobbyPanel.reset();
        loginPanel.reset();
        show(LOGIN);
    }

    void move(String room, String uci) {
        send(Messages.move(room, uci));
    }

    void offerDraw(String room) {
        send(Messages.offerDraw(room));
    }

    void acceptDraw(String room) {
        send(Messages.acceptDraw(room));
    }

    void declineDraw(String room) {
        send(Messages.declineDraw(room));
    }

    void resign(String room) {
        send(Messages.resign(room));
    }

    void backToLobby() {
        gamePanel.leave();
        show(LOBBY);
    }

    // =========================== messages from the server (Swing thread) ===========================

    private void handle(Message m) {
        switch (m.type()) {
            case REGISTER_OK -> {
                loginPanel.showInfo("Đăng ký thành công! Hãy đăng nhập.");
                Dialogs.info(frame, "Tạo tài khoản thành công", "Id của bạn là <b style='color:#81b64c;font-size:18px'>"
                        + m.field(0) + "</b><br>Đưa id này cho bạn bè để họ thêm bạn. Giờ hãy đăng nhập.");
            }
            case REGISTER_FAIL -> loginPanel.showError(Texts.registerFail(m.field(0)));
            case LOGIN_OK -> {
                myRating = m.intField(0);
                myId = m.field(1);
                myName = pendingUsername;
                loginPanel.reset();
                lobbyPanel.reset();
                show(LOBBY);
                toast("Xin chào " + myName + "!", Widgets.Toast.Type.SUCCESS);
            }
            case LOGIN_FAIL -> loginPanel.showError(Texts.loginFail(m.field(0)));
            case ONLINE_LIST -> lobbyPanel.setPlayers(Messages.readOnlineList(m).players());
            case ADD_FRIEND_OK -> toast("Đã thêm " + m.field(1) + " (" + m.field(0) + ") làm bạn.", Widgets.Toast.Type.SUCCESS);
            case ADD_FRIEND_FAIL -> lobbyPanel.info(Texts.addFriendFail(m.field(0)), true);
            case LEADERBOARD -> {
                Messages.Leaderboard board = Messages.readLeaderboard(m);
                lobbyPanel.showLeaderboard(board.myRank(), board.rows(), myId);
            }
            case FIND_MATCH_OK -> { // the server ended all my invitations (C1)
                closeInviteDialogs();
                lobbyPanel.inviteEnded(null);
                lobbyPanel.searchStarted(m.enumField(0, MatchMode.class));
            }
            case MATCH_TIMEOUT -> lobbyPanel.searchEnded("Hết 60 giây mà chưa tìm được đối thủ.");
            case CANCEL_MATCH_OK -> lobbyPanel.searchEnded("Đã hủy tìm trận.");
            case MATCH_FOUND -> matchFound(m);
            case INVITE_OK -> lobbyPanel.inviteSent(m.field(0));
            case INVITE_FAIL -> lobbyPanel.info(Texts.inviteFail(m.field(0)), true);
            case INVITED -> invited(m.field(0), m.field(1));
            case INVITE_DECLINED -> lobbyPanel.inviteEnded(lobbyPanel.nameOf(m.field(0)) + " đã từ chối lời mời.");
            case INVITE_EXPIRED -> inviteExpired(m.field(0), m.field(1));
            case CANCEL_INVITE_OK -> {
                if (m.field(0).equals(lobbyPanel.pendingInviteTo())) {
                    lobbyPanel.inviteEnded("Đã hủy lời mời tới " + lobbyPanel.nameOf(m.field(0)) + ".");
                }
            }
            // F: only for the game on the screen. A message of another room (an old game, arriving late) is ignored.
            case MOVED -> {
                if (forMyGame(m)) {
                    gamePanel.moved(m.field(1), m.field(2), m.intField(3), m.intField(4));
                }
            }
            case MOVE_REJECTED -> {
                if (forMyGame(m)) {
                    gamePanel.moveRejected(m.field(1));
                }
            }
            case DRAW_OFFERED -> {
                if (forMyGame(m)) {
                    gamePanel.drawOffered();
                }
            }
            case DRAW_DECLINED -> {
                if (forMyGame(m)) {
                    gamePanel.drawDeclined();
                }
            }
            case GAME_OVER -> {
                if (forMyGame(m) && gamePanel.isPlaying()) {
                    int change = m.intField(3);
                    myRating += change;
                    gamePanel.gameOver(m.enumField(1, GameResult.class), m.enumField(2, EndReason.class), change);
                }
            }
            case ERROR -> error(m.field(0), m.field(1));
            default -> appendLog("!! message không dùng ở client: " + m.type());
        }
    }

    /**
     * Client-side check of a game message (F): its room must be the game on the screen. Otherwise it is ignored
     * and written to the log (the server already checks everything the client sends; this protects the screen
     * from a late message of an old game).
     */
    private boolean forMyGame(Message m) {
        if (gamePanel.room() != null && m.field(0).equals(gamePanel.room())) {
            return true;
        }
        ignored(m, "room " + m.field(0) + " không phải ván đang mở"
                + (gamePanel.room() == null ? "" : " (" + gamePanel.room() + ")"));
        return false;
    }

    private void ignored(Message m, String why) {
        appendLog("!! bỏ qua " + m.type() + ": " + why);
    }

    private void matchFound(Message m) {
        if (gamePanel.isPlaying()) { // the server never starts a second game for a player who is playing
            ignored(m, "đang chơi ván " + gamePanel.room());
            return;
        }
        closeInviteDialogs();
        lobbyPanel.searchEnded(null);
        lobbyPanel.inviteEnded(null);
        Colour colour = m.enumField(1, Colour.class);
        gamePanel.start(m.field(0), colour, m.field(2), m.intField(3), m.enumField(4, GameMode.class), m.intField(5),
                myName, myRating);
        show(GAME);
    }

    /**
     * D1 for the invitee: one small window per invitation, with Accept / Decline, stacked under each other;
     * each closes itself on its INVITE_EXPIRED, and all close on MATCH_FOUND or FIND_MATCH_OK.
     */
    private void invited(String inviterId, String inviterName) {
        if (gamePanel.isPlaying() || lobbyPanel.isSearching()) { // the server only invites IDLE players
            appendLog("!! bỏ qua INVITED: không ở trạng thái rảnh");
            return;
        }
        InviteDialog old = inviteDialogs.get(inviterId);
        if (old != null) {
            old.close();
        }
        InviteDialog dialog = new InviteDialog(inviterId, inviterName, inviteDialogs.size());
        inviteDialogs.put(inviterId, dialog);
        dialog.setVisible(true);
    }

    /** D4: closes the window of that invitation (received), or ends my own invitation (sent). */
    private void inviteExpired(String otherId, String reason) {
        String name = lobbyPanel.nameOf(otherId);
        InviteDialog dialog = inviteDialogs.get(otherId);
        if (dialog != null) {
            dialog.close();
            lobbyPanel.info(Texts.inviteExpired(name, reason, true), false);
        } else if (otherId.equals(lobbyPanel.pendingInviteTo())) {
            lobbyPanel.inviteEnded(Texts.inviteExpired(name, reason, false));
        } else {
            appendLog("!! bỏ qua INVITE_EXPIRED: không có lời mời nào với " + otherId);
        }
    }

    private void closeInviteDialogs() {
        for (InviteDialog dialog : inviteDialogs.values().toArray(new InviteDialog[0])) {
            dialog.close();
        }
        inviteDialogs.clear();
    }

    /** G1. Late answers (a cancel after MATCH_FOUND, a draw answer after the game ended) are expected and harmless. */
    private void error(String code, String type) {
        switch (type) {
            case "CANCEL_MATCH" -> {
                // MATCH_FOUND or MATCH_TIMEOUT came first (C3): nothing to do
            }
            case "OFFER_DRAW", "ACCEPT_DRAW", "DECLINE_DRAW" -> gamePanel.drawError(type.equals("OFFER_DRAW"));
            case "ACCEPT_INVITE", "DECLINE_INVITE" -> lobbyPanel.info("Lời mời không còn nữa.", true);
            case "CANCEL_INVITE" -> lobbyPanel.inviteEnded(null); // accepted, declined or expired just before
            case "MOVE" -> {
                gamePanel.moveAnswered();
                gamePanel.info("Ván đã kết thúc.", true);
            }
            case "RESIGN" -> gamePanel.info("Ván đã kết thúc.", true);
            default -> {
                String text = "Lỗi " + code + (type.isEmpty() ? "" : " cho " + type);
                if (screen.equals(LOGIN)) {
                    loginPanel.showError(text);
                } else if (screen.equals(LOBBY)) {
                    lobbyPanel.info(text, true);
                } else {
                    gamePanel.info(text, true);
                }
            }
        }
    }

    /** The invitation window of the invitee, with the seconds left (the server cancels after 30 s). */
    private final class InviteDialog extends JDialog {
        final String inviterId;
        private final Timer countdown;
        private int secondsLeft = hust.chess.common.protocol.Protocol.INVITE_TIMEOUT_SECONDS;

        InviteDialog(String inviterId, String inviterName, int slot) {
            super(frame, "Lời mời chơi", false);
            this.inviterId = inviterId;
            setUndecorated(true);
            JLabel text = Widgets.label(" ", Font.PLAIN, 14, Theme.TEXT_2);
            Widgets.FlatButton accept = Widgets.button("Chơi", Widgets.Kind.PRIMARY);
            Widgets.FlatButton decline = Widgets.button("Từ chối", Widgets.Kind.SECONDARY);
            Widgets.Avatar avatar = new Widgets.Avatar(48);
            avatar.setPlayerName(inviterName);
            JPanel content = new JPanel(new BorderLayout(14, 14));
            content.setBackground(Theme.SURFACE);
            content.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.GREEN, 2),
                    BorderFactory.createEmptyBorder(18, 20, 16, 20)));
            JPanel info = Widgets.clear(new java.awt.GridLayout(2, 1, 0, 2));
            info.add(Widgets.label(inviterName + " mời bạn chơi", Font.BOLD, 17, Theme.TEXT));
            info.add(text);
            content.add(avatar, BorderLayout.WEST);
            content.add(info, BorderLayout.CENTER);
            JPanel buttons = Widgets.clear(new java.awt.GridLayout(1, 2, 8, 0));
            buttons.add(decline);
            buttons.add(accept);
            content.add(buttons, BorderLayout.SOUTH);
            setContentPane(content);
            Runnable update = () -> text.setText("id " + inviterId + " · ván riêng, không tính Elo · còn "
                    + Math.max(0, secondsLeft) + " giây");
            update.run();
            countdown = new Timer(1000, e -> {
                secondsLeft--;
                update.run();
            });
            countdown.start();
            accept.addActionListener(e -> {
                send(Messages.acceptInvite(inviterId));
                close();
            });
            decline.addActionListener(e -> {
                send(Messages.declineInvite(inviterId));
                close();
                toast("Đã từ chối lời mời của " + inviterName + ".", Widgets.Toast.Type.INFO);
            });
            setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
            pack();
            setSize(Math.max(getWidth(), 420), getHeight());
            Point p = frame.getLocationOnScreen();
            setLocation(p.x + frame.getWidth() - getWidth() - 30, p.y + 90 + slot * (getHeight() + 10));
        }

        void close() {
            countdown.stop();
            dispose();
            inviteDialogs.remove(inviterId, this);
        }
    }

    /** Top bar on the lobby and game screens: logo, the player (avatar, name, id, rating), leaderboard, log out. */
    private static final class AppBar extends JPanel {
        final Widgets.FlatButton leaderboard = Widgets.button("Bảng xếp hạng", Widgets.Kind.GHOST);
        final Widgets.FlatButton logout = Widgets.button("Đăng xuất", Widgets.Kind.GHOST);
        private final Widgets.Avatar avatar = new Widgets.Avatar(36);
        private final JLabel name = Widgets.label(" ", Font.BOLD, 15, Theme.TEXT);
        private final JLabel detail = Widgets.label(" ", Font.PLAIN, 12, Theme.TEXT_3);

        AppBar() {
            super(new BorderLayout());
            setBackground(Theme.SURFACE);
            setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(0x1B1A18)),
                    BorderFactory.createEmptyBorder(8, 18, 8, 14)));
            JPanel brand = Widgets.clear(new FlowLayout(FlowLayout.LEFT, 10, 0));
            brand.add(new LoginPanel.Logo(34));
            brand.add(Widgets.label("Cờ vua Online", Font.BOLD, 19, Theme.TEXT));
            add(brand, BorderLayout.WEST);

            JPanel right = Widgets.clear(new FlowLayout(FlowLayout.RIGHT, 6, 0));
            right.add(leaderboard);
            right.add(logout);
            JPanel me = Widgets.clear(new FlowLayout(FlowLayout.LEFT, 10, 0));
            me.setBorder(BorderFactory.createEmptyBorder(0, 14, 0, 0));
            JPanel text = Widgets.clear(new java.awt.GridLayout(2, 1));
            text.add(name);
            text.add(detail);
            me.add(avatar);
            me.add(text);
            right.add(me);
            add(right, BorderLayout.EAST);
        }

        void setMe(String playerName, String id, int rating) {
            avatar.setPlayerName(playerName);
            name.setText(playerName);
            detail.setText("id " + id + "  ·  rating " + rating);
        }
    }
}
