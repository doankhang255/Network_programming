package hust.chess.client.ui;

import hust.chess.client.net.ServerConnection;
import hust.chess.common.net.MessageLog;
import hust.chess.common.protocol.Message;
import hust.chess.common.protocol.MessageType;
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
    private final JTextArea logArea = new JTextArea(5, 80);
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
    private final java.util.Set<String> sentFriends = new java.util.HashSet<>();
    private final java.util.Map<String, String> inviteRooms = new java.util.HashMap<>();
    private final java.util.Map<String, JDialog> prompts = new java.util.LinkedHashMap<>();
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
        logArea.setForeground(new Color(0xC4D5E9));
        logArea.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        logScroll.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER));
        logScroll.setVisible(false);
        logArea.setLineWrap(true);
        appBar.log.addActionListener(e -> {
            logScroll.setVisible(!logScroll.isVisible());
            appBar.log.setToolTipText(logScroll.isVisible() ? "Ẩn log" : "Log message");
            frame.getContentPane().revalidate();
        });
        appBar.inbox.addActionListener(e -> lobbyPanel.showIncoming());
        appBar.account.addActionListener(e -> {
            var signOut = Widgets.button("Đăng xuất", Widgets.Kind.SECONDARY).setGlyph(Icons.Glyph.LOGOUT, 18);
            var d = Dialogs.create(frame, "Tài khoản", Dialogs.text("<b>" + myName + "</b> · #" + myId
                    + " · " + myRating + " Elo"), signOut);
            signOut.addActionListener(event -> {
                d.dispose();
                if (LOBBY.equals(screen) && Dialogs.confirm(frame, "Đăng xuất?", myName + " · #" + myId,
                        "Đăng xuất", "Ở lại", false) && LOBBY.equals(screen)) {
                    logout();
                }
            });
            d.setVisible(true);
        });
        appBar.leaderboard.addActionListener(e -> leaderboard());
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Theme.BACKGROUND);
        root.add(appBar, BorderLayout.NORTH);
        root.add(screens, BorderLayout.CENTER);
        root.add(logScroll, BorderLayout.SOUTH);
        frame.setContentPane(root);
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                quit();
            }
        });
        var bounds = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        frame.setMinimumSize(new Dimension(Math.min(780, bounds.width), Math.min(595, bounds.height)));
        frame.setSize(Math.min(1024, bounds.width), Math.min(798, bounds.height));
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
        try {
            ClientValidator.check(message, myId, lobbyPanel.isSearching(),
                    gamePanel.isPlaying() ? gamePanel.room() : null);
        } catch (IllegalArgumentException e) {
            appendLog("!! không gửi " + message.type());
            error("INVALID_STATE", message.type().name());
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
        closeModals();
        closeInviteDialogs();
        gamePanel.leave();
        lobbyPanel.reset();
        resetRequests();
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
        appBar.connection.setVisible(name.equals(LOGIN));
        appBar.lobbyTools.setVisible(name.equals(LOBBY));
        appBar.revalidate();
        appBar.repaint();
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

    String playerId(String name) {
        return lobbyPanel.playerId(name);
    }

    boolean friendPending(String id) {
        return sentFriends.contains(id);
    }

    void toggleRoom(String room) {
        send(room == null ? Message.of(MessageType.CREATE_ROOM) : Message.of(MessageType.CLOSE_ROOM, room));
    }

    private void dismiss(String key) {
        JDialog dialog = prompts.remove(key);
        if (dialog != null) {
            dialog.dispose();
        }
    }

    private void resetRequests() {
        sentFriends.clear();
        inviteRooms.clear();
        prompts.values().forEach(JDialog::dispose);
        prompts.clear();
    }

    /** One modeless dialog per sender and request kind. The lobby list stays usable. */
    private void prompt(String key, String title, Runnable yes, Runnable no) {
        dismiss(key);
        boolean invite = key.startsWith("invite:");
        var accept = Widgets.button(invite ? "Vào đấu" : "Chấp nhận", Widgets.Kind.PRIMARY);
        var decline = Widgets.button("Từ chối", Widgets.Kind.SECONDARY);
        JDialog dialog = Dialogs.create(frame, invite ? "Lời mời chơi" : "Lời mời kết bạn",
                Dialogs.text(title), decline, accept);
        dialog.setModal(false);
        dialog.setDefaultCloseOperation(JDialog.DO_NOTHING_ON_CLOSE);
        accept.addActionListener(e -> { dismiss(key); yes.run(); });
        decline.addActionListener(e -> { dismiss(key); no.run(); });
        dialog.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosing(java.awt.event.WindowEvent e) {
                decline.doClick();
            }
        });
        int slot = prompts.size() % 4;
        int x = frame.getX() + (frame.getWidth() - dialog.getWidth()) / 2;
        int y = frame.getY() + (frame.getHeight() - dialog.getHeight()) / 2;
        dialog.setLocation(x + (slot / 2) * 34, y + (slot % 2 == 0 ? -1 : 1) * (dialog.getHeight() / 2 + 5));
        prompts.put(key, dialog);
        dialog.setVisible(true);
    }

    boolean showRequests() {
        for (JDialog dialog : prompts.values()) {
            dialog.toFront();
        }
        return !prompts.isEmpty();
    }

    void invitationsChanged(int count) {
        appBar.inbox.setText(count > 0 ? String.valueOf(count) : "");
    }

    void addFriend(String id) {
        if (sentFriends.contains(id) || prompts.containsKey("friend:" + id)) {
            lobbyPanel.info("Đã có lời mời kết bạn đang chờ.", true);
            return;
        }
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
        String room = lobbyPanel.waitingRoom();
        if (room == null || !isFriend(id)) {
            lobbyPanel.info("Cần tạo phòng và chọn bạn bè.", true);
            return;
        }
        send(Message.of(MessageType.INVITE, room, id));
    }

    void cancelInvite(String id) {
        send(Message.of(MessageType.CANCEL_INVITE, lobbyPanel.waitingRoom(), id));
    }

    void acceptInvite(String inviterId) {
        answerInvite(inviterId, MessageType.ACCEPT_INVITE);
    }

    void declineInvite(String inviterId) {
        answerInvite(inviterId, MessageType.DECLINE_INVITE);
    }

    private void answerInvite(String id, MessageType type) {
        dismiss("invite:" + id);
        lobbyPanel.removeIncoming(id);
        String room = inviteRooms.remove(id);
        send(room == null ? Message.of(type, id) : Message.of(type, room, id));
    }

    void logout() {
        loggingOut = true;
        send(Messages.logout()); // no answer: the server closes the connection
        resetRequests();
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
        boolean applicable = switch (m.type()) {
            case REGISTER_OK, REGISTER_FAIL, LOGIN_OK, LOGIN_FAIL -> myId == null;
            case MATCH_TIMEOUT, CANCEL_MATCH_OK -> lobbyPanel.isSearching();
            case INVITE_DECLINED, CANCEL_INVITE_OK -> m.field(0).equals(lobbyPanel.pendingInviteTo());
            case INVITE_OK, FIND_MATCH_OK, MATCH_FOUND, CREATE_ROOM_OK, CLOSE_ROOM_OK ->
                    myId != null && !gamePanel.isPlaying();
            case ERROR -> true;
            default -> myId != null;
        };
        if (!applicable) {
            ignored(m, "không đúng trạng thái hiện tại");
            return;
        }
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
                lobbyPanel.setHost(myName);
                show(LOBBY);
                toast("Xin chào " + myName + "!", Widgets.Toast.Type.SUCCESS);
            }
            case LOGIN_FAIL -> loginPanel.showError(Texts.loginFail(m.field(0)));
            case ONLINE_LIST -> {
                lobbyPanel.setPlayers(Messages.readOnlineList(m).players());
                gamePanel.friendsChanged();
            }
            case CREATE_ROOM_OK -> {
                lobbyPanel.roomCreated(m.field(0));
            }
            case CLOSE_ROOM_OK -> {
                if (m.field(0).equals(lobbyPanel.waitingRoom())) {
                    lobbyPanel.setWaitingRoom(null);
                    lobbyPanel.info("Đã đóng phòng.", false);
                } else {
                    ignored(m, "phòng chờ đã thay đổi");
                }
            }
            case CREATE_ROOM_FAIL -> lobbyPanel.roomFailed();
            case FRIEND_SENT -> {
                sentFriends.add(m.field(0));
                lobbyPanel.repaint();
                gamePanel.friendsChanged();
                toast("Đã gửi lời mời kết bạn tới " + m.field(0), Widgets.Toast.Type.INFO);
            }
            case FRIEND_REQUEST -> {
                String id = m.field(0);
                prompt("friend:" + id, m.field(1) + " (#" + id + ") muốn kết bạn",
                        () -> send(Message.of(MessageType.ACCEPT_FRIEND, id)),
                        () -> send(Message.of(MessageType.DECLINE_FRIEND, id)));
            }
            case FRIEND_DECLINED -> {
                lobbyPanel.repaint();
                sentFriends.remove(m.field(0));
                dismiss("friend:" + m.field(0));
                gamePanel.friendsChanged();
                toast("Đã từ chối kết bạn với " + m.field(0), Widgets.Toast.Type.INFO);
            }
            case ADD_FRIEND_OK -> {
                sentFriends.remove(m.field(0));
                dismiss("friend:" + m.field(0));
                toast("Đã thêm " + m.field(1) + " (" + m.field(0) + ") làm bạn.", Widgets.Toast.Type.SUCCESS);
                gamePanel.friendsChanged();
            }
            case ADD_FRIEND_FAIL -> {
                if (screen.equals(GAME)) { // "Kết bạn" with the opponent during the game
                    gamePanel.friendsChanged();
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
            case MATCH_TIMEOUT -> lobbyPanel.searchEnded("Hết thời gian tìm đối thủ.");
            case CANCEL_MATCH_OK -> lobbyPanel.searchEnded("Đã hủy tìm trận.");
            case MATCH_FOUND -> matchFound(m);
            case INVITE_OK -> lobbyPanel.inviteSent(m.field(0));
            case INVITE_FAIL -> lobbyPanel.info(Texts.inviteFail(m.field(0)), true);
            case INVITED -> {
                int offset = m.fields().size() - 2;
                invited(m.field(offset), m.field(offset + 1), offset == 1 ? m.field(0) : null);
            }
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
        if (gamePanel.isPlaying() && m.field(0).equals(gamePanel.room())) {
            return true;
        }
        ignored(m, "room " + m.field(0) + " không phải ván đang mở"
                + (gamePanel.room() == null ? "" : " (" + gamePanel.room() + ")"));
        return false;
    }

    private void ignored(Message m, String why) {
        appendLog("!! bỏ qua " + m.type() + ": " + why);
    }

    private void closeModals() {
        for (java.awt.Window child : frame.getOwnedWindows()) {
            if (child instanceof JDialog d && d.isModal() && d.isVisible()) {
                d.dispose();
            }
        }
    }

    private void matchFound(Message m) {
        if (gamePanel.isPlaying()) { // the server never starts a second game for a player who is playing
            ignored(m, "đang chơi ván " + gamePanel.room());
            return;
        }
        closeInviteDialogs();
        closeModals();
        lobbyPanel.setWaitingRoom(null);
        lobbyPanel.searchEnded(null);
        lobbyPanel.inviteEnded(null);
        Colour colour = m.enumField(1, Colour.class);
        gamePanel.start(m.field(0), colour, m.field(2), m.intField(3), m.enumField(4, GameMode.class), m.intField(5),
                myName, myRating);
        show(GAME);
        toast("Đã ghép trận · " + m.field(2), Widgets.Toast.Type.SUCCESS);
    }

    /**
     * D1 for the invitee: one more row in the "Lời mời chơi" card of the lobby (several at once), plus a short note,
     * which also says where to answer when the player is still on the result screen of a game.
     */
    private void invited(String inviterId, String inviterName, String room) {
        if (gamePanel.isPlaying() || lobbyPanel.isSearching()) { // the server only invites IDLE players
            appendLog("!! bỏ qua INVITED: không ở trạng thái rảnh");
            return;
        }
        inviteRooms.put(inviterId, room);
        String title = inviterName + (room == null ? "" : " · " + room);
        lobbyPanel.addIncoming(inviterId, title);
        prompt("invite:" + inviterId, title, () -> acceptInvite(inviterId), () -> declineInvite(inviterId));
    }

    /** D4: removes that invitation (received), or ends my own invitation (sent). */
    private void inviteExpired(String otherId, String reason) {
        String name = lobbyPanel.nameOf(otherId);
        dismiss("invite:" + otherId);
        inviteRooms.remove(otherId);
        if (lobbyPanel.removeIncoming(otherId)) {
            lobbyPanel.info(Texts.inviteExpired(name, reason, true), false);
        } else if (otherId.equals(lobbyPanel.pendingInviteTo())) {
            lobbyPanel.inviteEnded(Texts.inviteExpired(name, reason, false));
        } else {
            appendLog("!! bỏ qua INVITE_EXPIRED: không có lời mời nào với " + otherId);
        }
    }

    private void closeInviteDialogs() {
        inviteRooms.keySet().forEach(id -> dismiss("invite:" + id));
        inviteRooms.clear();
        lobbyPanel.clearIncoming();
    }

    /** G1. Late answers (a cancel after MATCH_FOUND, a draw answer after the game ended) are expected and harmless. */
    private void error(String code, String type) {
        switch (type) {
            case "CREATE_ROOM" -> lobbyPanel.roomFailed();
            case "ADD_FRIEND" -> {
                gamePanel.friendsChanged();
                toast("Đã có yêu cầu kết bạn hoặc trạng thái không hợp lệ.", Widgets.Toast.Type.INFO);
            }
            case "CANCEL_MATCH" -> {
                // MATCH_FOUND or MATCH_TIMEOUT came first (C3): nothing to do
            }
            case "OFFER_DRAW", "ACCEPT_DRAW", "DECLINE_DRAW" -> gamePanel.drawError(type.equals("OFFER_DRAW"));
            case "ACCEPT_INVITE", "DECLINE_INVITE" -> lobbyPanel.info("Lời mời không còn nữa.", true);
            case "CANCEL_INVITE" -> lobbyPanel.inviteEnded(null); // accepted, declined or expired just before
            case "MOVE" -> {
                gamePanel.moveAnswered();
                gamePanel.info("Không thể ghi nhận nước đi. Kiểm tra trạng thái ván.", true);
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

    private final class AppBar extends JPanel {
        final Widgets.FlatButton leaderboard = Widgets.iconButton(Icons.Glyph.PODIUM, Widgets.Kind.GHOST,
                "Bảng xếp hạng", 21);
        final Widgets.FlatButton log = Widgets.iconButton(Icons.Glyph.LOG, Widgets.Kind.GHOST, "Log message", 21);
        final Widgets.FlatButton inbox = Widgets.iconButton(Icons.Glyph.BELL, Widgets.Kind.GHOST, "Lời mời", 20);
        final Widgets.FlatButton account = Widgets.button("", Widgets.Kind.GHOST);
        final JPanel connection = loginPanel.connectionStatus();
        final JPanel lobbyTools = Widgets.clear(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        private final Widgets.Avatar avatar = new Widgets.Avatar(32);

        AppBar() {
            super(new BorderLayout());
            setBackground(Theme.BACKGROUND);
            setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER),
                    BorderFactory.createEmptyBorder(10, 22, 10, 22)));
            JPanel brand = Widgets.clear(new FlowLayout(FlowLayout.LEFT, 11, 1));
            brand.add(new LoginPanel.Logo(40));
            brand.add(Widgets.title("CỜ VUA ONLINE", 20));
            add(brand, BorderLayout.WEST);
            JPanel right = Widgets.clear(new FlowLayout(FlowLayout.RIGHT, 6, 0));
            right.add(connection);
            right.add(log);
            lobbyTools.add(leaderboard);
            lobbyTools.add(inbox);
            Widgets.Card me = new Widgets.Card(new FlowLayout(FlowLayout.LEFT, 4, 0), Theme.SURFACE, 42);
            me.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
            account.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 8));
            me.add(avatar);
            me.add(account);
            lobbyTools.add(me);
            right.add(lobbyTools);
            add(right, BorderLayout.EAST);
        }

        void setMe(String playerName, String playerId, int playerRating) {
            avatar.setPlayerName(playerName);
            account.setText(playerName + "   ·   " + playerRating + " Elo");
            account.setToolTipText("Tài khoản · #" + playerId);
        }
    }
}
