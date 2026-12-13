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
        logArea.setFont(Theme.mono(Font.PLAIN, 13));
        logArea.setBackground(Theme.INPUT);
        logArea.setForeground(new Color(0xA8C68F));
        logArea.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        logScroll.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER));
        logScroll.setVisible(false);
        Widgets.FlatButton showLog = Widgets.button("Log message", Widgets.Kind.GHOST);
        showLog.setGlyph(Icons.Glyph.EYE, 16);
        showLog.setFont(Widgets.tracked(Theme.font(Font.BOLD, 13)));
        showLog.setBorder(BorderFactory.createEmptyBorder(4, 10, 5, 10));
        showLog.setToolTipText("Mọi dòng SEND / RECV, giống log trên terminal");
        showLog.addActionListener(e -> {
            logScroll.setVisible(!logScroll.isVisible());
            showLog.setText(logScroll.isVisible() ? "Ẩn log" : "Log message");
            frame.getContentPane().revalidate();
        });
        JPanel logBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 2));
        logBar.setBackground(Theme.BACKGROUND);
        logBar.add(showLog);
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
        frame.setMinimumSize(new Dimension(1000, 740));
        frame.setSize(new Dimension(1150, 880)); // a little taller than before: the board gets about 2/3 of the width
        frame.setLocationRelativeTo(null);
        show(LOGIN);
        frame.setVisible(true);
        connect();
    }

    // =========================== connection ===========================

    private void connect() {
        loginPanel.setServer(host + ":" + port);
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
                    loginPanel.clearMessage();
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
        appBar.setVisible(name.equals(LOBBY)); // the game screen gives the height to the board
        appBar.logout.setEnabled(name.equals(LOBBY));
        updateLeaderboardButton();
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

    /** Friend flag of an online player from the last ONLINE_LIST. */
    boolean isFriend(String id) {
        return lobbyPanel.isFriend(id);
    }

    /**
     * LEADERBOARD is only accepted when IDLE (B3): while searching the button is off, otherwise the server would
     * answer ERROR|INVALID_STATE|LEADERBOARD. Called when the screen changes and when a search starts or ends.
     */
    void updateLeaderboardButton() {
        if (appBar == null || lobbyPanel == null) {
            return; // still building the window (LobbyPanel's constructor)
        }
        boolean searching = lobbyPanel.isSearching();
        appBar.leaderboard.setEnabled(LOBBY.equals(screen) && !searching);
        appBar.leaderboard.setToolTipText(searching ? "Đang tìm trận: hủy tìm trận để xem bảng xếp hạng"
                : "Bảng xếp hạng");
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

    void acceptInvite(String inviterId) {
        send(Messages.acceptInvite(inviterId));
    }

    void declineInvite(String inviterId) {
        send(Messages.declineInvite(inviterId));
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
                loginPanel.registered();
                Dialogs.info(frame, "Tạo tài khoản thành công", "Id của bạn là <b style='color:#DADEE3;font-size:22px'>"
                        + m.field(0) + "</b><br>Đưa id này cho bạn bè để họ thêm bạn. Giờ hãy đăng nhập.");
            }
            case REGISTER_FAIL -> loginPanel.registerFailed(m.field(0));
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
            case ONLINE_LIST -> {
                lobbyPanel.setPlayers(Messages.readOnlineList(m).players());
                gamePanel.friendsChanged();
            }
            case ADD_FRIEND_OK -> {
                toast("Đã thêm " + m.field(1) + " (" + m.field(0) + ") làm bạn.", Widgets.Toast.Type.SUCCESS);
                gamePanel.friendAdded(m.field(0));
            }
            case ADD_FRIEND_FAIL -> {
                if (screen.equals(GAME)) { // "Kết bạn" with the opponent during the game
                    gamePanel.friendRequestFailed();
                    gamePanel.info(Texts.addFriendFail(m.field(0)), true);
                } else {
                    lobbyPanel.info(Texts.addFriendFail(m.field(0)), true);
                }
            }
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
     * D1 for the invitee: one more row in the "Lời mời chơi" card of the lobby (several at once), plus a short note,
     * which also says where to answer when the player is still on the result screen of a game.
     */
    private void invited(String inviterId, String inviterName) {
        if (gamePanel.isPlaying() || lobbyPanel.isSearching()) { // the server only invites IDLE players
            appendLog("!! bỏ qua INVITED: không ở trạng thái rảnh");
            return;
        }
        lobbyPanel.addIncoming(inviterId, inviterName);
        toast(inviterName + " mời bạn chơi" + (screen.equals(LOBBY) ? "." : " · về sảnh để trả lời."),
                Widgets.Toast.Type.INFO);
    }

    /** D4: removes that invitation (received), or ends my own invitation (sent). */
    private void inviteExpired(String otherId, String reason) {
        String name = lobbyPanel.nameOf(otherId);
        if (lobbyPanel.removeIncoming(otherId)) {
            lobbyPanel.info(Texts.inviteExpired(name, reason, true), false);
        } else if (otherId.equals(lobbyPanel.pendingInviteTo())) {
            lobbyPanel.inviteEnded(Texts.inviteExpired(name, reason, false));
        } else {
            appendLog("!! bỏ qua INVITE_EXPIRED: không có lời mời nào với " + otherId);
        }
    }

    private void closeInviteDialogs() {
        lobbyPanel.clearIncoming();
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

    /** Top bar on the lobby and game screens: logo, the player (avatar, name, id, rating), leaderboard, log out. */
    /** Top bar: logo, then the leaderboard and logout icon buttons and the player's chip (name, id, rating). */
    private static final class AppBar extends JPanel {
        final Widgets.FlatButton leaderboard = Widgets.iconButton(Icons.Glyph.PODIUM, Widgets.Kind.SECONDARY,
                "Bảng xếp hạng", 22);
        final Widgets.FlatButton logout = Widgets.iconButton(Icons.Glyph.LOGOUT, Widgets.Kind.SECONDARY, "Đăng xuất",
                22);
        private final Widgets.Avatar avatar = new Widgets.Avatar(36);
        private final JLabel name = Widgets.label(" ", Font.BOLD, 17, Theme.TEXT);
        private final JLabel rating = Widgets.label(" ", Font.BOLD, 17, Theme.TEXT);
        private final JLabel id = Widgets.label(" ", Font.BOLD, 16, Theme.TEXT_3);

        AppBar() {
            super(new BorderLayout());
            setBackground(Theme.BACKGROUND);
            setBorder(BorderFactory.createEmptyBorder(12, 22, 6, 22));
            JPanel brand = Widgets.clear(new FlowLayout(FlowLayout.LEFT, 12, 0));
            brand.add(new LoginPanel.Logo(42));
            brand.add(Widgets.title("Cờ vua Online", 22));
            add(brand, BorderLayout.WEST);

            JPanel right = Widgets.clear(new FlowLayout(FlowLayout.RIGHT, 10, 0));
            right.add(leaderboard);
            right.add(logout);
            Widgets.Card me = new Widgets.Card(new FlowLayout(FlowLayout.LEFT, 10, 0), Theme.SURFACE, 46);
            me.setBorder(BorderFactory.createEmptyBorder(5, 6, 5, 18));
            me.add(avatar);
            me.add(name);
            rating.setIcon(Icons.of(Icons.Glyph.TROPHY, 20, Theme.TEXT_2));
            rating.setIconTextGap(5);
            me.add(rating);
            me.add(id);
            right.add(me);
            add(right, BorderLayout.EAST);
        }

        void setMe(String playerName, String playerId, int playerRating) {
            avatar.setPlayerName(playerName);
            name.setText(playerName);
            rating.setText(String.valueOf(playerRating));
            id.setText("#" + playerId);
        }
    }
}
