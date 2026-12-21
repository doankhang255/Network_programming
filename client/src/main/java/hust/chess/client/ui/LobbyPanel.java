package hust.chess.client.ui;

import hust.chess.client.ui.Widgets.Card;
import hust.chess.client.ui.Widgets.FlatButton;
import hust.chess.client.ui.Widgets.Kind;
import hust.chess.client.ui.Widgets.Toast;
import hust.chess.common.protocol.LeaderboardRow;
import hust.chess.common.protocol.OnlinePlayer;
import hust.chess.common.protocol.Protocol;
import hust.chess.common.protocol.Values.MatchMode;
import hust.chess.common.protocol.Values.PlayerStatus;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.Timer;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableCellRenderer;

/**
 * The lobby. Left: the invitations received (D1, several at once), "Chơi" (find a RANDOM / RANKED match, C1/C3; my
 * own invitation, D1/D5) and adding a friend by id (B2). Right: everybody online (B1), friends first; each row has its
 * own action button, next to the player: "Mời" for a friend, "Kết bạn" for anybody else (only friends can be
 * invited), so the button is where the eye and the pointer already are (Fitts' law).
 */
final class LobbyPanel extends JPanel {

    private static final String IDLE_VIEW = "idle";
    private static final String WAIT_VIEW = "wait";

    private final ChessClientApp app;
    private final PlayersModel players = new PlayersModel();
    private final JTable table = new JTable(players);
    private final JLabel onlineTitle = Widgets.title("Đang online", 19);
    private final JLabel emptyHint = Widgets.label("Chưa có ai khác online", Font.BOLD, 17, Theme.TEXT_3);
    private final FlatButton roomButton = Widgets.bigButton("Tạo phòng", Kind.SECONDARY);
    private String waitingRoom;
    private String inviteAfterCreate;
    private boolean creating;
    private final FlatButton cancelInvite = Widgets.button("Hủy lời mời", Kind.SECONDARY);
    private final JPanel roomFooter = Widgets.clear(new BorderLayout());
    private final JLabel roomCode = Widgets.title(" ", 22);
    private final JPanel seats = Widgets.clear(new GridLayout(1, 2, 16, 0));
    private String hostName = "";
    private javax.swing.JDialog inboxDialog;

    void setHost(String name) {
        hostName = name;
    }

    private void createRoom(String friend) {
        if (!creating && waitingRoom == null && searching == null) {
            creating = true;
            inviteAfterCreate = friend;
            updateButtons();
            app.toggleRoom(null);
        }
    }

    void roomCreated(String code) {
        String id = inviteAfterCreate;
        setWaitingRoom(code);
        if (id != null) {
            if (isFriend(id)) {
                app.invite(id);
            } else {
                info("Bạn vừa chọn không còn online.", true);
            }
        }
    }

    void roomFailed() {
        creating = false;
        inviteAfterCreate = null;
        updateButtons();
        info("Không thể tạo phòng lúc này.", true);
    }


    String waitingRoom() {
        return waitingRoom;
    }

    void setWaitingRoom(String code) {
        creating = false;
        inviteAfterCreate = null;
        waitingRoom = code;
        roomButton.setText(code == null ? "Tạo phòng" : "Đóng phòng");
        roomButton.setGlyph(code == null ? Icons.Glyph.PLUS : Icons.Glyph.CLOSE, 18);
        refreshRoom();
        updateButtons();
    }

    private void refreshRoom() {
        if (waitingRoom == null) {
            playCards.show(playArea, searching == null ? IDLE_VIEW : WAIT_VIEW);
            return;
        }
        roomCode.setText(waitingRoom + "   ·   1/2");
        roomFooter.removeAll();
        if (pendingInviteTo == null) {
            JLabel hint = Widgets.label("Chọn bạn để mời", Font.PLAIN, 15, Theme.TEXT_2);
            hint.setHorizontalAlignment(SwingConstants.CENTER);
            roomFooter.add(hint);
        } else {
            cancelInvite.setEnabled(true);
            roomFooter.add(cancelInvite);
        }
        roomFooter.revalidate();
        roomFooter.repaint();
        seats.removeAll();
        seats.add(seat(hostName, "Chủ phòng"));
        seats.add(pendingInviteTo == null ? seat("", "Chỗ trống") : seat(nameOf(pendingInviteTo), "Đang chờ"));
        playCards.show(playArea, "room");
        seats.revalidate();
        seats.repaint();
    }

    private JPanel seat(String name, String role) {
        JPanel panel = Widgets.clear(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.insets = new Insets(4, 0, 4, 0);
        if (name.isEmpty()) {
            panel.add(new JLabel(Icons.of(Icons.Glyph.PLUS, 42, Theme.TEXT_3)), c);
        } else {
            Widgets.Avatar avatar = new Widgets.Avatar(42);
            avatar.setPlayerName(name);
            panel.add(avatar, c);
        }
        JLabel label = Widgets.title(name.isEmpty() ? "—" : name, 15);
        label.setPreferredSize(new Dimension(122, 23));
        label.setHorizontalAlignment(SwingConstants.CENTER);
        label.setToolTipText(name);
        panel.add(label, c);
        panel.add(Widgets.label(role, Font.PLAIN, 14, Theme.TEXT_3), c);
        return panel;
    }

    String playerId(String name) {
        return players.rows.stream().filter(p -> p.name().equals(name)).map(OnlinePlayer::id).findFirst().orElse(null);
    }

    private final IncomingCard incoming = new IncomingCard();
    private final JTextField friendId = Widgets.textField("ID người chơi", 8);
    private final FlatButton addFriendById = Widgets.iconButton(Icons.Glyph.USER_PLUS, Kind.SECONDARY,
            "Thêm bạn bằng ID", 24);
    private final ModeTile random = new ModeTile("Đấu nhanh", "Không tính Elo", Icons.Glyph.BOLT, Theme.GREEN,
            Theme.GREEN_DARK, Theme.INK);
    private final ModeTile ranked = new ModeTile("Đấu xếp hạng", "Tính Elo", Icons.Glyph.TROPHY,
            new Color(0x2A2E34), new Color(0x363C44), Theme.TEXT);
    private final FlatButton cancel = Widgets.bigButton("Hủy", Kind.SECONDARY);
    private final CardLayout playCards = new CardLayout();
    private final JPanel playArea = Widgets.clear(playCards);
    private final Widgets.Spinner spinner = new Widgets.Spinner(86);
    private final JLabel waitTitle = Widgets.label(" ", Font.BOLD, 22, Theme.TEXT);
    private final JLabel waitDetail = Widgets.label(" ", Font.BOLD, 17, Theme.TEXT_2);
    private final JLabel waitTime = new JLabel("0:00");
    private final Timer waitTimer;

    private MatchMode searching;
    private long waitStarted;
    private String pendingInviteTo;
    /** Row and column under the mouse, for the hover look of the action button. */
    private int hoverRow = -1;
    private int hoverColumn = -1;

    LobbyPanel(ChessClientApp app) {
        super(new GridLayout(1, 2, 20, 0));
        this.app = app;
        setBackground(Theme.BACKGROUND);
        setBorder(BorderFactory.createEmptyBorder(14, 22, 18, 22));

        add(leftColumn());
        add(playersCard());
        addFriendById.addActionListener(e -> showAddFriend());
        random.addActionListener(e -> app.findMatch(MatchMode.RANDOM));
        ranked.addActionListener(e -> app.findMatch(MatchMode.RANKED));
        cancel.setGlyph(Icons.Glyph.CLOSE, 20);
        waitTime.setFont(Theme.mono(Font.BOLD, 34));
        waitTime.setForeground(Theme.GOLD);
        cancel.addActionListener(e -> {
            if (searching != null) {
                cancel.setEnabled(false);
                app.cancelMatch();
            }
        });
        waitTimer = new Timer(250, e -> updateWait());
        updateButtons();
    }

    // ------------------------------------------------------------------ layout

    private JComponent leftColumn() {
        JPanel column = Widgets.clear(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.fill = GridBagConstraints.BOTH;
        c.weightx = 1;
        c.weighty = 1;                       // the two tiles share the height: the column ends with the list
        c.insets = new Insets(0, 0, 16, 0);
        column.add(playCard(), c);
        c.weighty = 0;
        c.insets = new Insets(0, 0, 0, 0);
        roomButton.setGlyph(Icons.Glyph.PLUS, 18);
        roomButton.addActionListener(e -> {
            String code = waitingRoom;
            if (code == null) {
                createRoom(null);
            } else if (Dialogs.confirm(this, "Đóng phòng chờ?", code, "Đóng phòng", "Hủy", false)
                    && code.equals(waitingRoom)) {
                app.toggleRoom(code);
            }
        });
        roomButton.setPreferredSize(new Dimension(300, 54));
        column.add(roomButton, c);
        return column;
    }

    /** Two big mode tiles; while searching or waiting for my invitation, a card with the timer and "Hủy". */
    private JComponent playCard() {
        JPanel idle = Widgets.clear(new GridLayout(2, 1, 0, 16));
        idle.add(random);
        idle.add(ranked);

        Card wait = new Card(new GridBagLayout(), Theme.SURFACE, 18);
        wait.setBorder(BorderFactory.createEmptyBorder(22, 22, 22, 22));
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.insets = new Insets(2, 0, 2, 0);
        wait.add(spinner, c);
        c.insets = new Insets(10, 0, 0, 0);
        wait.add(waitTitle, c);
        c.insets = new Insets(0, 0, 0, 0);
        wait.add(waitDetail, c);
        c.insets = new Insets(4, 0, 0, 0);
        wait.add(waitTime, c);
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        c.insets = new Insets(16, 0, 0, 0);
        wait.add(cancel, c);

        Card room = new Card(new BorderLayout(0, 14), Theme.SURFACE, 24);
        room.setBorder(BorderFactory.createEmptyBorder(24, 18, 24, 18));
        JPanel head = Widgets.clear(new GridLayout(2, 1, 0, 3));
        head.add(Widgets.label("Phòng chờ", Font.PLAIN, 14, Theme.TEXT_3));
        head.add(roomCode);
        room.add(head, BorderLayout.NORTH);
        room.add(seats, BorderLayout.CENTER);
        room.add(roomFooter, BorderLayout.SOUTH);
        cancelInvite.addActionListener(e -> {
            if (pendingInviteTo != null) {
                cancelInvite.setEnabled(false);
                app.cancelInvite(pendingInviteTo);
            }
        });
        playArea.add(room, "room");
        playArea.add(idle, IDLE_VIEW);
        playArea.add(wait, WAIT_VIEW);
        playArea.setPreferredSize(new Dimension(360, 400));
        return playArea;
    }

    private void showAddFriend() {
        FlatButton send = Widgets.button("Gửi", Kind.PRIMARY);
        JPanel body = Widgets.clear(new BorderLayout(10, 8));
        JLabel error = Widgets.label(" ", Font.PLAIN, 13, Theme.RED);
        body.add(friendId, BorderLayout.CENTER);
        body.add(send, BorderLayout.EAST);
        body.add(error, BorderLayout.SOUTH);
        body.setPreferredSize(new Dimension(335, 72));
        javax.swing.JDialog d = Dialogs.create(this, "Thêm bạn", body);
        send.addActionListener(e -> {
            String id = friendId.getText().trim();
            if (!Protocol.isValidId(id)) {
                error.setText("ID gồm 4 chữ cái hoặc chữ số.");
                return;
            }
            d.dispose();
            app.addFriend(id);
            friendId.setText("");
        });
        d.getRootPane().setDefaultButton(send);
        javax.swing.SwingUtilities.invokeLater(friendId::requestFocusInWindow);
        d.setVisible(true);
    }

    private void showFriends() {
        JPanel list = Widgets.clear(new GridLayout(0, 1, 0, 6));
        FlatButton add = Widgets.button("Thêm bạn", Kind.PRIMARY);
        JScrollPane scroll = new JScrollPane(list);
        scroll.setPreferredSize(new Dimension(360, Math.max(68, Math.min(310,
                (int) players.rows.stream().filter(OnlinePlayer::friend).count() * 56))));
        javax.swing.JDialog d = Dialogs.create(this, "Bạn bè online", scroll, add);
        for (OnlinePlayer p : players.rows) {
            if (!p.friend()) {
                continue;
            }
            JPanel row = Widgets.clear(new BorderLayout(12, 0));
            Widgets.Avatar avatar = new Widgets.Avatar(34);
            avatar.setPlayerName(p.name());
            row.add(avatar, BorderLayout.WEST);
            row.add(Widgets.label(p.name() + "  ·  #" + p.id(), Font.BOLD, 14, Theme.TEXT));
            FlatButton invite = Widgets.button("Mời", Kind.SECONDARY);
            invite.setEnabled(whyNoInvite(p) == null);
            invite.setToolTipText(whyNoInvite(p));
            invite.addActionListener(e -> {
                d.dispose();
                if (isFriend(p.id())) {
                    rowAction(p);
                }
            });
            row.add(invite, BorderLayout.EAST);
            list.add(row);
        }
        if (list.getComponentCount() == 0) {
            list.add(Widgets.label("Chưa có bạn online", Font.PLAIN, 15, Theme.TEXT_3));
        }
        add.addActionListener(e -> {
            d.dispose();
            showAddFriend();
        });
        d.pack();
        d.setVisible(true);
    }

    private static final class ModeTile extends javax.swing.JButton {
        private final Icons.Glyph glyph;
        private final Color face;
        private final Color edge;
        private final Color ink;
        private boolean hover;

        ModeTile(String title, String subtitle, Icons.Glyph glyph, Color face, Color edge, Color ink) {
            super(title);
            this.glyph = glyph;
            this.face = face;
            this.edge = edge;
            this.ink = ink;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            setPreferredSize(new Dimension(300, 120));
            setToolTipText(subtitle);
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    hover = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hover = false;
                    repaint();
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = Widgets.smooth(g);
            int w = getWidth();
            int h = getHeight();
            int shift = getModel().isPressed() ? 4 : 0;
            if (!isEnabled()) {
                g2.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, 0.4f));
            }
            g2.setColor(edge);
            g2.fillRoundRect(0, shift, w, h - shift, 22, 22);
            g2.setColor(hover && isEnabled() ? face.brighter() : face);
            g2.fillRoundRect(0, shift, w, h - 3 - shift + (shift > 0 ? 3 : 0), 22, 22);
            int iconSize = Math.min(46, h / 3);
            g2.setFont(Theme.font(Font.BOLD, 24));
            FontMetrics fm = g2.getFontMetrics();
            int top = shift + (h - iconSize - fm.getHeight() - 14) / 2;
            Icons.paint(g2, glyph, (w - iconSize) / 2f, top, iconSize,
                    glyph == Icons.Glyph.TROPHY ? Theme.GOLD : ink);
            g2.setColor(ink);
            g2.drawString(getText(), (w - fm.stringWidth(getText())) / 2, top + iconSize + 12 + fm.getAscent());
            g2.dispose();
        }
    }

    private JComponent playersCard() {
        Card card = new Card(new BorderLayout(0, 10), Theme.SURFACE, 18);
        card.setBorder(BorderFactory.createEmptyBorder(16, 18, 14, 18));

        JPanel header = Widgets.clear(new BorderLayout());
        header.add(onlineTitle, BorderLayout.CENTER);
        JPanel tools = Widgets.clear(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        FlatButton friends = Widgets.iconButton(Icons.Glyph.PEOPLE, Kind.SECONDARY, "Bạn bè online", 19);
        friends.addActionListener(e -> showFriends());
        tools.add(friends);
        tools.add(addFriendById);
        header.add(tools, BorderLayout.EAST);
        card.add(header, BorderLayout.NORTH);

        table.setRowHeight(66);
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setTableHeader(null);
        table.setBackground(Theme.SURFACE);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setFillsViewportHeight(true);
        PlayerRenderer renderer = new PlayerRenderer();
        for (int i = 0; i < players.getColumnCount(); i++) {
            table.getColumnModel().getColumn(i).setCellRenderer(renderer);
        }
        table.getColumnModel().getColumn(1).setMaxWidth(80);
        table.getColumnModel().getColumn(1).setMinWidth(80);
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                int row = table.rowAtPoint(e.getPoint());
                int column = table.columnAtPoint(e.getPoint());
                if (row < 0) {
                    return;
                }
                OnlinePlayer p = players.rows.get(table.convertRowIndexToModel(row));
                if (column == ACTION || e.getClickCount() == 2) { // the row's button, or a double click on the row
                    rowAction(p);
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hover(-1, -1, null);
            }
        });
        table.addMouseMotionListener(new java.awt.event.MouseMotionAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                int row = table.rowAtPoint(e.getPoint());
                int column = table.columnAtPoint(e.getPoint());
                OnlinePlayer p = row < 0 ? null : players.rows.get(table.convertRowIndexToModel(row));
                hover(row, column, p);
            }
        });
        JScrollPane scroll = new JScrollPane(table);
        scroll.getViewport().setBackground(Theme.SURFACE);
        scroll.setBorder(BorderFactory.createEmptyBorder());

        JPanel center = Widgets.clear(new CardLayout());
        JPanel empty = Widgets.clear(new GridBagLayout());
        empty.add(emptyHint);
        center.add(scroll, "list");
        center.add(empty, "empty");
        card.add(center, BorderLayout.CENTER);
        table.putClientProperty("center", center);
        return card;
    }

    // ------------------------------------------------------------------ behaviour

    private void hover(int row, int column, OnlinePlayer p) {
        if (row != hoverRow || column != hoverColumn) {
            hoverRow = row;
            hoverColumn = column;
            table.setCursor(java.awt.Cursor.getPredefinedCursor(column == ACTION && p != null
                    ? java.awt.Cursor.HAND_CURSOR : java.awt.Cursor.DEFAULT_CURSOR));
            table.repaint();
        }
        String why = p == null ? null : p.friend() ? whyNoInvite(p) : "Kết bạn với " + p.name();
        if (p != null && why == null) {
            why = "Mời " + p.name() + " chơi";
        }
        table.setToolTipText(why);
    }

    /**
     * Client-side check before INVITE (the server checks again): the player must be a friend (NOT_FRIEND), IDLE
     * (BUSY), and I must have no invitation of mine waiting (INVITE_PENDING) and not be searching.
     * @return why "Mời" cannot be used now, or null if it can
     */
    private String whyNoInvite(OnlinePlayer p) {
        if (!p.friend()) {
            return "Kết bạn với " + p.name() + " trước để mời chơi.";
        }
        if (searching != null) {
            return "Bạn đang tìm trận. Hủy tìm trận trước khi mời.";
        }
        if (creating) {
            return "Đang tạo phòng…";
        }
        if (pendingInviteTo != null) {
            return "Bạn đang chờ " + nameOf(pendingInviteTo) + " trả lời. Hủy lời mời đó trước.";
        }
        if (p.status() != PlayerStatus.IDLE) {
            return p.name() + " " + Texts.status(p.status()).toLowerCase() + ".";
        }
        return null;
    }

    /** The row's button: "Kết bạn" for a stranger, "Mời" for a friend; a button that cannot be used says why. */
    private void rowAction(OnlinePlayer p) {
        if (!p.friend()) {
            if (searching == null && !app.friendPending(p.id())) {
                app.addFriend(p.id());
            }
            return;
        }
        String why = whyNoInvite(p);
        if (why != null) {
            info(why, true);
        } else if (waitingRoom == null) {
            if (Dialogs.confirm(this, "Mời " + p.name() + "?", "Phòng bạn bè · Không tính Elo",
                    "Tạo phòng và mời", "Hủy", false) && isFriend(p.id()) && whyNoInvite(p) == null) {
                createRoom(p.id());
            }
        } else {
            app.invite(p.id());
        }
    }

    private OnlinePlayer selected() {
        int row = table.getSelectedRow();
        return row < 0 ? null : players.rows.get(table.convertRowIndexToModel(row));
    }

    /** B1: replaces the whole list, keeping the selected player selected. */
    void setPlayers(List<OnlinePlayer> list) {
        OnlinePlayer before = selected();
        players.rows = new ArrayList<>(list);
        players.fireTableDataChanged();
        if (before != null) {
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).id().equals(before.id())) {
                    table.setRowSelectionInterval(i, i);
                }
            }
        }
        onlineTitle.setText("Đang online   " + list.size());
        JPanel center = (JPanel) table.getClientProperty("center");
        ((CardLayout) center.getLayout()).show(center, list.isEmpty() ? "empty" : "list");
        updateButtons();
    }

    /** Whether the last ONLINE_LIST marks this player as my friend (friend = Y). */
    boolean isFriend(String id) {
        return players.rows.stream().anyMatch(p -> p.id().equals(id) && p.friend());
    }

    /** Name of an online player, for messages such as INVITED. */
    String nameOf(String id) {
        return players.rows.stream().filter(p -> p.id().equals(id)).map(OnlinePlayer::name).findFirst().orElse(id);
    }

    void searchStarted(MatchMode mode) {
        searching = mode;
        cancel.setText("Hủy tìm");
        startWaiting("Đang tìm đối thủ", mode == MatchMode.RANKED ? "Đấu xếp hạng" : "Đấu nhanh");
    }

    void searchEnded(String text) {
        searching = null;
        stopWaiting();
        if (text != null) {
            info(text, false);
        }
    }

    boolean isSearching() {
        return searching != null;
    }

    void inviteSent(String id) {
        pendingInviteTo = id;
        refreshRoom();
        updateButtons();
    }

    void inviteEnded(String text) {
        boolean had = pendingInviteTo != null;
        pendingInviteTo = null;
        if (had && searching == null) {
            stopWaiting();
        }
        if (text != null) {
            info(text, false);
        }
        updateButtons();
    }

    String pendingInviteTo() {
        return pendingInviteTo;
    }

    private void startWaiting(String title, String detail) {
        waitTitle.setText(title);
        waitDetail.setText(detail);
        cancel.setEnabled(true);
        waitStarted = System.currentTimeMillis();
        updateWait();
        playCards.show(playArea, WAIT_VIEW);
        spinner.start();
        waitTimer.start();
        updateButtons();
    }

    private void stopWaiting() {
        spinner.stop();
        waitTimer.stop();
        refreshRoom();
        updateButtons();
    }

    private void updateWait() {
        long seconds = (System.currentTimeMillis() - waitStarted) / 1000;
        waitTime.setText(String.format("%d:%02d", seconds / 60, seconds % 60));
    }

    void info(String text, boolean error) {
        app.toast(text, error ? Toast.Type.ERROR : Toast.Type.INFO);
    }

    void reset() {
        setWaitingRoom(null);
        searching = null;
        pendingInviteTo = null;
        stopWaiting();
        incoming.clear();
        players.rows = new ArrayList<>();
        players.fireTableDataChanged();
        onlineTitle.setText("Đang online");
        friendId.setText("");
        updateButtons();
    }

    private void updateButtons() {
        boolean free = !creating && searching == null && pendingInviteTo == null && waitingRoom == null;
        roomButton.setEnabled(!creating && searching == null && (pendingInviteTo == null || waitingRoom != null));
        roomButton.setVisible(searching == null);
        table.repaint(); // the row buttons show whether "Mời" can be used now
        addFriendById.setEnabled(searching == null);
        friendId.setEnabled(searching == null);
        random.setEnabled(free);
        ranked.setEnabled(free);
        app.updateLeaderboardButton(); // the leaderboard is only for IDLE players (B3)
    }

    // ------------------------------------------------------------------ invitations received (D1–D4)

    /** INVITED: one more row in the "Lời mời chơi" card (a second INVITED from the same player replaces the row). */
    void addIncoming(String inviterId, String inviterName) {
        incoming.add(inviterId, inviterName, false);
    }

    /** The invitation ended (INVITE_EXPIRED, or I answered it). @return true if it was shown */
    boolean removeIncoming(String inviterId) {
        return incoming.remove(inviterId);
    }

    boolean hasIncoming(String inviterId) {
        return incoming.rows.containsKey(inviterId);
    }

    /** MATCH_FOUND, FIND_MATCH_OK, logout: the server ended all invitations. */
    void clearIncoming() {
        incoming.rows.values().removeIf(invite -> !invite.friend);
        incoming.changed();
    }

    void friendRequest(String id, String name) {
        incoming.add(id, name, true);
    }

    boolean hasFriendRequest(String id) {
        return incoming.rows.containsKey("friend:" + id);
    }

    void removeFriendRequest(String id) {
        incoming.remove("friend:" + id);
    }

    void showIncoming() {
        if (incoming.rows.isEmpty()) {
            info("Chưa có lời mời.", false);
            return;
        }
        JScrollPane scroll = new JScrollPane(incoming);
        scroll.setPreferredSize(new Dimension(540, Math.min(360, Math.max(2, incoming.rows.size()) * 80 + 4)));
        inboxDialog = Dialogs.create(this, "Lời mời và kết bạn", scroll);
        inboxDialog.setVisible(true);
        inboxDialog = null;
    }

    private final class IncomingCard extends JPanel {
        private final Map<String, Invite> rows = new LinkedHashMap<>();
        private final Timer tick = new Timer(250, e -> repaint());

        private final class Invite {
            final String id;
            final String name;
            final long deadline = System.currentTimeMillis() + Protocol.INVITE_TIMEOUT_SECONDS * 1000L;

            final boolean friend;

            Invite(String id, String name, boolean friend) {
                this.friend = friend;
                this.id = id;
                this.name = name;
            }

            long secondsLeft() {
                return Math.max(0, (deadline - System.currentTimeMillis() + 999) / 1000);
            }

            float fractionLeft() {
                return Math.max(0f, (deadline - System.currentTimeMillis()) / (Protocol.INVITE_TIMEOUT_SECONDS * 1000f));
            }
        }

        IncomingCard() {
            setOpaque(false);
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setVisible(false);
        }

        void add(String id, String name, boolean friend) {
            String key = friend ? "friend:" + id : id;
            rows.put(key, new Invite(id, name, friend));
            changed();
        }

        boolean remove(String id) {
            if (rows.remove(id) == null) {
                return false;
            }
            changed();
            return true;
        }

        void clear() {
            rows.clear();
            changed();
        }

        private void answer(Invite invite, boolean accept) {
            String key = invite.friend ? "friend:" + invite.id : invite.id;
            if (rows.get(key) != invite) {
                return; // stale click after timeout, cancellation or replacement
            }
            if (invite.friend) {
                app.answerFriend(invite.id, accept);
            } else if (accept) {
                app.acceptInvite(invite.id);
            } else {
                app.declineInvite(invite.id);
                info("Đã từ chối lời mời chơi của " + invite.name + ".", false);
            }
        }

        private void changed() {
            removeAll();
            for (Invite invite : rows.values()) {
                add(row(invite));
                add(javax.swing.Box.createVerticalStrut(6));
            }
            setVisible(!rows.isEmpty());
            app.invitationsChanged(rows.size());
            if (rows.isEmpty()) {
                tick.stop();
                if (inboxDialog != null) {
                    inboxDialog.dispose();
                }
            } else {
                if (rows.values().stream().anyMatch(r -> !r.friend)) {
                    tick.start();
                } else {
                    tick.stop();
                }
                if (inboxDialog != null && inboxDialog.isShowing()) {
                    inboxDialog.getContentPane().revalidate();
                }
            }
            revalidate();
            repaint();
        }

        private JComponent row(Invite invite) {
            Card row = new Card(new BorderLayout(10, 0), Theme.SURFACE_2, 18);
            row.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 74));
            JPanel label = Widgets.clear(new GridLayout(2, 1));
            label.add(Widgets.label(invite.name, Font.BOLD, 15, Theme.TEXT));
            label.add(Widgets.label(invite.friend ? "Kết bạn" : "Mời chơi", Font.PLAIN, 13, Theme.TEXT_2));
            row.add(label, BorderLayout.CENTER);
            JLabel time = new JLabel() {
                @Override
                protected void paintComponent(Graphics g) {
                    g.setColor(Theme.GOLD);
                    g.setFont(Theme.font(Font.BOLD, 14));
                    g.drawString(invite.secondsLeft() + "s", 2, 20);
                    g.fillRect(0, 28, (int) (getWidth() * invite.fractionLeft()), 2);
                }
            };
            time.setPreferredSize(new Dimension(36, 34));
            if (!invite.friend) {
                row.add(time, BorderLayout.WEST);
            }
            JPanel actions = Widgets.clear(new FlowLayout(FlowLayout.RIGHT, 6, 0));
            FlatButton no = Widgets.button("Từ chối", Kind.SECONDARY);
            FlatButton yes = Widgets.button(invite.friend ? "Chấp nhận" : "Vào đấu", Kind.GOLD);
            no.addActionListener(e -> answer(invite, false));
            yes.addActionListener(e -> answer(invite, true));
            actions.add(no);
            actions.add(yes);
            row.add(actions, BorderLayout.EAST);
            return row;
        }
    }

    void showLeaderboard(int myRank, List<LeaderboardRow> rows, String myId) {
        JPanel list = Widgets.clear(null);
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        for (LeaderboardRow r : rows) {
            list.add(leaderRow(r, r.id().equals(myId)));
        }
        JScrollPane scroll = new JScrollPane(list);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setOpaque(false);
        scroll.setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        scroll.setPreferredSize(new Dimension(460, Math.min(500, rows.size() * 60 + 6)));

        JPanel body = Widgets.clear(new BorderLayout(0, 12));
        Card mine = new Card(new BorderLayout(), Theme.GOLD_SOFT, 14);
        mine.setBorder(BorderFactory.createEmptyBorder(10, 16, 10, 16));
        mine.add(Widgets.label("Hạng của bạn", Font.BOLD, 17, Theme.TEXT_2), BorderLayout.WEST);
        mine.add(Widgets.label("#" + myRank, Font.BOLD, 24, Theme.GOLD), BorderLayout.EAST);
        body.add(mine, BorderLayout.NORTH);
        body.add(scroll, BorderLayout.CENTER);

        FlatButton close = Widgets.button("Đóng", Kind.SECONDARY);
        javax.swing.JDialog d = Dialogs.create(this, "Xếp hạng · top " + Protocol.LEADERBOARD_SIZE, body, close);
        close.addActionListener(e -> d.dispose());
        d.setVisible(true);
    }

    private static JComponent leaderRow(LeaderboardRow r, boolean me) {
        Card row = new Card(new BorderLayout(12, 0), me ? new Color(0x33373D) : r.rank() == 1 ? Theme.GOLD_SOFT
                : Theme.SURFACE, 12);
        row.setBorder(BorderFactory.createEmptyBorder(8, 14, 8, 16));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 54));
        row.setAlignmentX(LEFT_ALIGNMENT);
        Color medal = switch (r.rank()) {
            case 1 -> Theme.MEDAL;
            case 2 -> new Color(0xC8CCD0);
            case 3 -> new Color(0xC98A52);
            default -> Theme.TEXT_3;
        };
        JLabel rank = Widgets.label(String.valueOf(r.rank()), Font.BOLD, 21, medal);
        rank.setPreferredSize(new Dimension(34, 34));
        Widgets.Avatar avatar = new Widgets.Avatar(36);
        avatar.setPlayerName(r.name());
        JPanel left = Widgets.clear(new FlowLayout(FlowLayout.LEFT, 10, 0));
        left.add(rank);
        left.add(avatar);
        left.add(Widgets.label(r.name() + (me ? " (bạn)" : ""), Font.BOLD, 18, Theme.TEXT));
        row.add(left, BorderLayout.CENTER);
        JLabel rating = Widgets.label(String.valueOf(r.rating()), Font.BOLD, 19, r.rank() == 1 ? Theme.MEDAL : Theme.TEXT);
        rating.setFont(Theme.mono(Font.BOLD, 19));
        row.add(rating, BorderLayout.EAST);
        JPanel wrap = Widgets.clear(new BorderLayout());
        wrap.setBorder(BorderFactory.createEmptyBorder(0, 0, 6, 0));
        wrap.add(row);
        wrap.setMaximumSize(new Dimension(Integer.MAX_VALUE, 60));
        wrap.setAlignmentX(LEFT_ALIGNMENT);
        return wrap;
    }

    // ------------------------------------------------------------------ table

    /** Column of the row's action button. */
    private static final int ACTION = 1;

    private static final class PlayersModel extends AbstractTableModel {
        List<OnlinePlayer> rows = new ArrayList<>();

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return 2; // player (avatar with the status ring, name, rating), action button
        }

        @Override
        public Object getValueAt(int row, int column) {
            return rows.get(row);
        }
    }

    /** Draws one cell: avatar + name + id (+ friend badge), rating, or the status pill. */
    private final class PlayerRenderer extends JComponent implements TableCellRenderer {
        private OnlinePlayer player;
        private int column;
        private int row;
        private boolean selectedRow;

        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean isSelected, boolean hasFocus,
                                                       int row, int col) {
            this.player = (OnlinePlayer) value;
            this.column = col;
            this.row = row;
            this.selectedRow = isSelected || row == hoverRow;
            return this;
        }

        /** The row's icon button: green swords (invite a friend), grey person+ (add as a friend); dim = not now. */
        private void paintAction(Graphics2D g2, int w, int h) {
            boolean friend = player.friend();
            boolean sent = !friend && app.friendPending(player.id());
            boolean usable = friend ? whyNoInvite(player) == null : searching == null && !sent;
            boolean hot = usable && row == hoverRow && hoverColumn == ACTION;
            int bw = friend ? 64 : 38;
            int x = w - bw - 6;
            int y = (h - 34) / 2;
            g2.setColor(hot ? Theme.SURFACE_HOVER : Theme.SURFACE_2);
            g2.fillRoundRect(x, y, bw, 34, 16, 16);
            Color ink = usable ? Theme.TEXT : Theme.TEXT_3;
            if (friend) {
                g2.setColor(ink);
                g2.setFont(Theme.font(Font.BOLD, 14));
                g2.drawString("Mời", x + 18, y + 22);
            } else {
                Icons.paint(g2, sent ? Icons.Glyph.CHECK : Icons.Glyph.USER_PLUS, x + 9, y + 7, 20, ink);
            }
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = Widgets.smooth(g);
            int w = getWidth();
            int h = getHeight();
            g2.setColor(selectedRow ? Theme.ROW_ALT : Theme.SURFACE);
            g2.fillRect(0, 0, w, h);
            if (column == 0) {
                int s = 44;
                int ax = 6;
                int ay = (h - s) / 2;
                g2.setColor(Theme.SURFACE_2);
                g2.fillOval(ax, ay, s, s);
                g2.setColor(Theme.avatarColour(player.name()));
                g2.fillOval(ax + 4, ay + 4, s - 8, s - 8);
                g2.setColor(Color.WHITE);
                g2.setFont(Theme.font(Font.BOLD, 19));
                FontMetrics fm = g2.getFontMetrics();
                String letter = player.name().substring(0, 1).toUpperCase();
                g2.drawString(letter, ax + (s - fm.stringWidth(letter)) / 2, ay + (s - fm.getHeight()) / 2 + fm.getAscent());
                g2.setColor(player.status() == PlayerStatus.IDLE ? Theme.LIME : Theme.ORANGE);
                g2.fillOval(ax + s - 13, ay + s - 13, 10, 10);
                g2.setFont(Theme.font(Font.BOLD, 16));
                fm = g2.getFontMetrics();
                int x = ax + s + 14;
                g2.setColor(Theme.TEXT);
                String name = player.name();
                while (name.length() > 1 && fm.stringWidth(name) > w - x - 26) {
                    name = name.substring(0, name.length() - 1);
                }
                if (!name.equals(player.name())) {
                    name += "…";
                }
                g2.drawString(name, x, h / 2 - 3);
                if (player.friend()) {
                    Icons.paint(g2, Icons.Glyph.HEART, x + fm.stringWidth(name) + 5, h / 2 - 19, 17, Theme.GOLD);
                }
                g2.setFont(Theme.font(Font.BOLD, 16));
                g2.setColor(Theme.TEXT_3);
                String state = player.status() == PlayerStatus.IDLE ? "" : "  ·  " + Texts.status(player.status());
                g2.setFont(Theme.font(Font.PLAIN, 14));
                g2.drawString(player.rating() + state, x, h / 2 + 17);
            } else {
                paintAction(g2, w, h);
            }
            g2.dispose();
        }
    }
}
