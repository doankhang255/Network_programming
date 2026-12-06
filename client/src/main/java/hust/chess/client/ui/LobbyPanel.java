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
    private final JLabel onlineTitle = Widgets.label("Người chơi online", Font.BOLD, 17, Theme.TEXT);
    private final JLabel emptyHint = Widgets.label("Chưa có ai khác online. Mở thêm một client để chơi thử.",
            Font.PLAIN, 14, Theme.TEXT_3);
    private final IncomingCard incoming = new IncomingCard();
    private final JTextField friendId = Widgets.textField("Id, ví dụ K7X2", 8);
    private final FlatButton addFriendById = Widgets.button("Thêm", Kind.SECONDARY);
    private final FlatButton random = Widgets.bigButton("Ván ngẫu nhiên", Kind.PRIMARY);
    private final FlatButton ranked = Widgets.bigButton("Ván xếp hạng", Kind.SECONDARY);
    private final FlatButton cancel = Widgets.button("Hủy", Kind.SECONDARY);
    private final CardLayout playCards = new CardLayout();
    private final JPanel playArea = Widgets.clear(playCards);
    private final Widgets.Spinner spinner = new Widgets.Spinner(56);
    private final JLabel waitTitle = Widgets.label(" ", Font.BOLD, 17, Theme.TEXT);
    private final JLabel waitDetail = Widgets.label(" ", Font.PLAIN, 14, Theme.TEXT_2);
    private final JLabel waitTime = Widgets.label("0:00", Font.BOLD, 30, Theme.TEXT);
    private final Timer waitTimer;

    private MatchMode searching;
    private long waitStarted;
    private String pendingInviteTo;
    /** Row and column under the mouse, for the hover look of the action button. */
    private int hoverRow = -1;
    private int hoverColumn = -1;

    LobbyPanel(ChessClientApp app) {
        super(new BorderLayout(18, 0));
        this.app = app;
        setBackground(Theme.BACKGROUND);
        setBorder(BorderFactory.createEmptyBorder(20, 22, 22, 22));

        add(leftColumn(), BorderLayout.WEST);
        JPanel right = Widgets.clear(new BorderLayout(0, 16)); // invitations above the player list, full width
        right.add(incoming, BorderLayout.NORTH);
        right.add(playersCard(), BorderLayout.CENTER);
        add(right, BorderLayout.CENTER);

        addFriendById.addActionListener(e -> addById());
        friendId.addActionListener(e -> addById());
        random.addActionListener(e -> app.findMatch(MatchMode.RANDOM));
        ranked.addActionListener(e -> app.findMatch(MatchMode.RANKED));
        cancel.addActionListener(e -> { // C3 while searching, D5 while my invitation is waiting
            cancel.setEnabled(false);
            if (searching != null) {
                app.cancelMatch();
            } else if (pendingInviteTo != null) {
                app.cancelInvite(pendingInviteTo);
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
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(0, 0, 16, 0);
        column.add(playCard(), c);
        column.add(friendCard(), c);
        c.weighty = 1;
        column.add(Widgets.clear(new BorderLayout()), c);
        column.setPreferredSize(new Dimension(340, 10));
        return column;
    }

    private JComponent playCard() {
        Card card = new Card(new BorderLayout(0, 14));
        card.setBorder(BorderFactory.createEmptyBorder(20, 20, 20, 20));
        card.add(Widgets.label("Chơi ngay", Font.BOLD, 20, Theme.TEXT), BorderLayout.NORTH);

        JPanel idle = Widgets.clear(new GridBagLayout());
        GridBagConstraints g = new GridBagConstraints();
        g.gridx = 0;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.weightx = 1;
        g.insets = new Insets(0, 0, 6, 0);
        idle.add(random, g);
        g.insets = new Insets(0, 0, 18, 0);
        idle.add(hint("Ghép với bất kỳ ai đang tìm ván · không tính Elo"), g);
        g.insets = new Insets(0, 0, 6, 0);
        idle.add(ranked, g);
        g.insets = new Insets(0, 0, 0, 0);
        idle.add(hint("Đối thủ gần trình độ của bạn · tính Elo"), g);

        JPanel wait = Widgets.clear(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.insets = new Insets(4, 0, 4, 0);
        wait.add(spinner, c);
        wait.add(waitTitle, c);
        wait.add(waitTime, c);
        wait.add(waitDetail, c);
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(12, 0, 0, 0);
        wait.add(cancel, c);

        playArea.add(idle, IDLE_VIEW);
        playArea.add(wait, WAIT_VIEW);
        card.add(playArea, BorderLayout.CENTER);
        return card;
    }

    private static JLabel hint(String text) {
        JLabel l = Widgets.label(text, Font.PLAIN, 13, Theme.TEXT_3);
        l.setHorizontalAlignment(SwingConstants.CENTER);
        return l;
    }

    private JComponent friendCard() {
        Card card = new Card(new BorderLayout(0, 10));
        card.setBorder(BorderFactory.createEmptyBorder(16, 20, 18, 20));
        card.add(Widgets.label("Thêm bạn bằng id", Font.BOLD, 16, Theme.TEXT), BorderLayout.NORTH);
        JPanel row = Widgets.clear(new BorderLayout(8, 0));
        row.add(friendId, BorderLayout.CENTER);
        row.add(addFriendById, BorderLayout.EAST);
        card.add(row, BorderLayout.CENTER);
        card.add(Widgets.label("<html>Dùng khi bạn ấy đang offline. Người đang online: chọn trong danh sách.</html>",
                Font.PLAIN, 12, Theme.TEXT_3), BorderLayout.SOUTH);
        return card;
    }

    private JComponent playersCard() {
        Card card = new Card(new BorderLayout(0, 12));
        card.setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));

        JPanel header = Widgets.clear(new BorderLayout());
        header.add(onlineTitle, BorderLayout.WEST);
        header.add(Widgets.label("Bạn bè: bấm Mời  ·  Người khác: Kết bạn trước rồi mới mời được", Font.PLAIN, 13,
                Theme.TEXT_3), BorderLayout.EAST);
        card.add(header, BorderLayout.NORTH);

        table.setRowHeight(54);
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
        table.getColumnModel().getColumn(1).setMaxWidth(90);
        table.getColumnModel().getColumn(1).setMinWidth(90);
        table.getColumnModel().getColumn(2).setMaxWidth(150);
        table.getColumnModel().getColumn(2).setMinWidth(150);
        table.getColumnModel().getColumn(3).setMaxWidth(120);
        table.getColumnModel().getColumn(3).setMinWidth(120);
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                int row = table.rowAtPoint(e.getPoint());
                int column = table.columnAtPoint(e.getPoint());
                if (row < 0) {
                    return;
                }
                OnlinePlayer p = players.rows.get(table.convertRowIndexToModel(row));
                if (column == 3 || e.getClickCount() == 2) { // the row's button, or a double click on the row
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

    private void addById() {
        String id = friendId.getText().trim();
        if (!Protocol.isValidId(id)) {
            info("Id gồm đúng 4 chữ cái hoặc chữ số, ví dụ K7X2.", true);
            return;
        }
        app.addFriend(id);
        friendId.setText("");
    }

    private void hover(int row, int column, OnlinePlayer p) {
        if (row != hoverRow || column != hoverColumn) {
            hoverRow = row;
            hoverColumn = column;
            table.setCursor(java.awt.Cursor.getPredefinedCursor(column == 3 && p != null
                    ? java.awt.Cursor.HAND_CURSOR : java.awt.Cursor.DEFAULT_CURSOR));
            table.repaint();
        }
        String why = p == null ? null : p.friend() ? whyNoInvite(p) : "Chỉ mời được người đã kết bạn";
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
        if (pendingInviteTo != null) {
            return "Bạn đang chờ " + nameOf(pendingInviteTo) + " trả lời. Hủy lời mời đó trước.";
        }
        if (p.status() != PlayerStatus.IDLE) {
            return p.name() + " đang " + Texts.status(p.status()).toLowerCase() + ".";
        }
        return null;
    }

    /** The row's button: "Kết bạn" for a stranger, "Mời" for a friend; a button that cannot be used says why. */
    private void rowAction(OnlinePlayer p) {
        if (!p.friend()) {
            if (searching == null) {
                app.addFriend(p.id());
            }
            return;
        }
        String why = whyNoInvite(p);
        if (why != null) {
            info(why, true);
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
        onlineTitle.setText("Người chơi online (" + list.size() + ")");
        JPanel center = (JPanel) table.getClientProperty("center");
        ((CardLayout) center.getLayout()).show(center, list.isEmpty() ? "empty" : "list");
        updateButtons();
    }

    /** Name of an online player, for messages such as INVITED. */
    String nameOf(String id) {
        return players.rows.stream().filter(p -> p.id().equals(id)).map(OnlinePlayer::name).findFirst().orElse(id);
    }

    void searchStarted(MatchMode mode) {
        searching = mode;
        startWaiting(mode == MatchMode.RANKED ? "Đang tìm ván xếp hạng" : "Đang tìm ván ngẫu nhiên",
                mode == MatchMode.RANKED ? "Khoảng chênh rating nới dần theo thời gian chờ" : "Chờ người chơi khác",
                true);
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
        startWaiting("Đã mời " + nameOf(id), "Đang chờ trả lời (tối đa " + Protocol.INVITE_TIMEOUT_SECONDS + " giây)",
                true);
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

    private void startWaiting(String title, String detail, boolean canCancel) {
        waitTitle.setText(title);
        waitDetail.setText(detail);
        cancel.setVisible(canCancel);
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
        playCards.show(playArea, IDLE_VIEW);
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
        searching = null;
        pendingInviteTo = null;
        stopWaiting();
        clearIncoming();
        players.rows = new ArrayList<>();
        players.fireTableDataChanged();
        onlineTitle.setText("Người chơi online");
        friendId.setText("");
        updateButtons();
    }

    private void updateButtons() {
        boolean free = searching == null && pendingInviteTo == null;
        table.repaint(); // the row buttons show whether "Mời" can be used now
        addFriendById.setEnabled(searching == null);
        friendId.setEnabled(searching == null);
        random.setEnabled(free);
        ranked.setEnabled(free);
    }

    // ------------------------------------------------------------------ invitations received (D1–D4)

    /** INVITED: one more row in the "Lời mời chơi" card (a second INVITED from the same player replaces the row). */
    void addIncoming(String inviterId, String inviterName) {
        incoming.add(inviterId, inviterName);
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
        incoming.clear();
    }

    /**
     * The invitations received, inside the lobby (not floating windows over the player list): one row each with the
     * inviter, the seconds left of the server's 30 s, and Chơi / Từ chối. Hidden when there is none.
     */
    private final class IncomingCard extends Card {
        private final Map<String, Row> rows = new LinkedHashMap<>();
        private final JLabel title = Widgets.label(" ", Font.BOLD, 17, Theme.GOLD);
        private final JPanel list = new RowsPanel();
        private final Timer tick = new Timer(1000, e -> refresh());

        private final class Row {
            final long deadline = System.currentTimeMillis() + Protocol.INVITE_TIMEOUT_SECONDS * 1000L;
            final JLabel left = Widgets.label(" ", Font.PLAIN, 12, Theme.TEXT_3);
            final JPanel panel;

            Row(String id, String name) {
                panel = Widgets.clear(new BorderLayout(10, 0));
                panel.setBorder(BorderFactory.createEmptyBorder(6, 0, 6, 0));
                panel.setAlignmentX(LEFT_ALIGNMENT);
                Widgets.Avatar avatar = new Widgets.Avatar(32);
                avatar.setPlayerName(name);
                JPanel text = Widgets.clear(new GridLayout(2, 1, 0, 0));
                text.add(Widgets.label(name, Font.BOLD, 14, Theme.TEXT));
                text.add(left);
                panel.add(avatar, BorderLayout.WEST);
                panel.add(text, BorderLayout.CENTER);
                FlatButton accept = small("Chơi", Kind.PRIMARY);
                FlatButton decline = small("Từ chối", Kind.SECONDARY);
                JPanel buttons = Widgets.clear(new GridLayout(1, 2, 6, 0));
                buttons.add(decline);
                buttons.add(accept);
                JPanel east = Widgets.clear(new GridBagLayout()); // buttons centred on the row's height
                east.add(buttons);
                panel.add(east, BorderLayout.EAST);
                accept.addActionListener(e -> {
                    remove(id);
                    app.acceptInvite(id);
                });
                decline.addActionListener(e -> {
                    remove(id);
                    app.declineInvite(id);
                    info("Đã từ chối lời mời của " + name + ".", false);
                });
                panel.setToolTipText("id " + id + " · ván riêng, không tính Elo");
                update(id);
            }

            private FlatButton small(String label, Kind kind) {
                FlatButton b = Widgets.button(label, kind);
                b.setFont(Theme.font(Font.BOLD, 12));
                b.setBorder(BorderFactory.createEmptyBorder(6, 10, 8, 10));
                return b;
            }

            void update(String id) {
                long seconds = Math.max(0, (deadline - System.currentTimeMillis() + 999) / 1000);
                left.setText("id " + id + "  ·  ván riêng, không tính Elo  ·  còn " + seconds + " giây");
                left.setForeground(seconds <= 10 ? Theme.ORANGE : Theme.TEXT_3);
            }
        }

        /** The rows, always as wide as the card (no sideways scrolling). */
        private final class RowsPanel extends JPanel implements javax.swing.Scrollable {
            RowsPanel() {
                setOpaque(false);
            }

            @Override
            public Dimension getPreferredScrollableViewportSize() {
                return getPreferredSize();
            }

            @Override
            public int getScrollableUnitIncrement(java.awt.Rectangle r, int orientation, int direction) {
                return 16;
            }

            @Override
            public int getScrollableBlockIncrement(java.awt.Rectangle r, int orientation, int direction) {
                return 46;
            }

            @Override
            public boolean getScrollableTracksViewportWidth() {
                return true;
            }

            @Override
            public boolean getScrollableTracksViewportHeight() {
                return false;
            }
        }

        IncomingCard() {
            super(new BorderLayout(0, 6), new Color(0x3A3524), Theme.RADIUS + 4);
            setBorder(BorderFactory.createCompoundBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0),
                    BorderFactory.createEmptyBorder(14, 18, 10, 18)));
            list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
            add(title, BorderLayout.NORTH);
            JScrollPane scroll = new JScrollPane(list) { // at most 3 rows high; more invitations scroll
                @Override
                public Dimension getPreferredSize() {
                    Dimension d = super.getPreferredSize();
                    return new Dimension(d.width, Math.min(d.height, 3 * 50));
                }

                @Override
                public Dimension getMinimumSize() {
                    return getPreferredSize();
                }
            };
            scroll.setBorder(BorderFactory.createEmptyBorder());
            scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
            scroll.setOpaque(false);
            scroll.getViewport().setOpaque(false);
            scroll.getVerticalScrollBar().setUnitIncrement(16);
            add(scroll, BorderLayout.CENTER);
            setVisible(false);
        }

        void add(String id, String name) {
            remove(id);
            Row row = new Row(id, name);
            rows.put(id, row);
            list.add(row.panel);
            changed();
            list.revalidate();
        }

        boolean remove(String id) {
            Row row = rows.remove(id);
            if (row == null) {
                return false;
            }
            list.remove(row.panel);
            changed();
            return true;
        }

        void clear() {
            rows.clear();
            list.removeAll();
            changed();
        }

        private void refresh() {
            rows.forEach((id, row) -> row.update(id));
        }

        private void changed() {
            title.setText("Lời mời chơi (" + rows.size() + ")");
            setVisible(!rows.isEmpty());
            if (rows.isEmpty()) {
                tick.stop();
            } else if (!tick.isRunning()) {
                tick.start();
            }
            LobbyPanel.this.revalidate();
            LobbyPanel.this.repaint();
        }
    }

    // ------------------------------------------------------------------ leaderboard (B3)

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
        scroll.setPreferredSize(new Dimension(440, Math.min(470, rows.size() * 50 + 6)));

        JPanel body = Widgets.clear(new BorderLayout(0, 12));
        Card mine = new Card(new BorderLayout(), Theme.SURFACE_2, Theme.RADIUS);
        mine.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
        mine.add(Widgets.label("Hạng của bạn", Font.PLAIN, 14, Theme.TEXT_2), BorderLayout.WEST);
        mine.add(Widgets.label("#" + myRank, Font.BOLD, 18, Theme.GREEN), BorderLayout.EAST);
        body.add(mine, BorderLayout.NORTH);
        body.add(scroll, BorderLayout.CENTER);

        FlatButton close = Widgets.button("Đóng", Kind.SECONDARY);
        javax.swing.JDialog d = Dialogs.create(this, "Bảng xếp hạng · top " + Protocol.LEADERBOARD_SIZE, body, close);
        close.addActionListener(e -> d.dispose());
        d.setVisible(true);
    }

    private static JComponent leaderRow(LeaderboardRow r, boolean me) {
        Card row = new Card(new BorderLayout(12, 0), me ? new Color(0x3A4A2E) : Theme.SURFACE_2, 8);
        row.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 14));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        row.setAlignmentX(LEFT_ALIGNMENT);
        Color medal = switch (r.rank()) {
            case 1 -> Theme.GOLD;
            case 2 -> new Color(0xC0C0C0);
            case 3 -> new Color(0xCD7F32);
            default -> Theme.TEXT_3;
        };
        JLabel rank = Widgets.label(String.valueOf(r.rank()), Font.BOLD, 16, medal);
        rank.setPreferredSize(new Dimension(30, 30));
        Widgets.Avatar avatar = new Widgets.Avatar(30);
        avatar.setPlayerName(r.name());
        JPanel left = Widgets.clear(new FlowLayout(FlowLayout.LEFT, 10, 0));
        left.add(rank);
        left.add(avatar);
        left.add(Widgets.label(r.name() + (me ? " (bạn)" : ""), Font.BOLD, 15, Theme.TEXT));
        left.add(Widgets.label(r.id(), Font.PLAIN, 12, Theme.TEXT_3));
        row.add(left, BorderLayout.CENTER);
        row.add(Widgets.label(String.valueOf(r.rating()), Font.BOLD, 16, Theme.TEXT), BorderLayout.EAST);
        JPanel wrap = Widgets.clear(new BorderLayout());
        wrap.setBorder(BorderFactory.createEmptyBorder(0, 0, 6, 0));
        wrap.add(row);
        wrap.setMaximumSize(new Dimension(Integer.MAX_VALUE, 52));
        wrap.setAlignmentX(LEFT_ALIGNMENT);
        return wrap;
    }

    // ------------------------------------------------------------------ table

    private static final class PlayersModel extends AbstractTableModel {
        List<OnlinePlayer> rows = new ArrayList<>();

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return 4; // player, rating, status, action button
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

        /** The row's button: green "Mời" (usable), grey "Mời" (not now; the tooltip says why), or "Kết bạn". */
        private void paintAction(Graphics2D g2, int w, int h) {
            boolean friend = player.friend();
            boolean usable = friend ? whyNoInvite(player) == null : searching == null;
            boolean hot = usable && row == hoverRow && hoverColumn == 3;
            String text = friend ? "Mời chơi" : "+ Kết bạn";
            g2.setFont(Theme.font(Font.BOLD, 13));
            FontMetrics fm = g2.getFontMetrics();
            int bw = Math.max(88, fm.stringWidth(text) + 26);
            int bh = 32;
            int bx = w - bw - 12;
            int by = (h - bh) / 2;
            Color fill = friend && usable ? (hot ? Theme.GREEN_HOVER : Theme.GREEN)
                    : usable ? (hot ? Theme.SURFACE_HOVER.brighter() : Theme.SURFACE_2) : Theme.SURFACE_2;
            if (friend && usable) {
                g2.setColor(Theme.GREEN_DARK);
                g2.fillRoundRect(bx, by + 2, bw, bh, 8, 8);
            }
            g2.setColor(fill);
            g2.fillRoundRect(bx, by, bw, bh, 8, 8);
            g2.setColor(usable ? Theme.TEXT : Theme.TEXT_3);
            g2.drawString(text, bx + (bw - fm.stringWidth(text)) / 2, by + (bh - fm.getHeight()) / 2 + fm.getAscent());
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = Widgets.smooth(g);
            int w = getWidth();
            int h = getHeight();
            g2.setColor(selectedRow ? Theme.SURFACE_HOVER : Theme.SURFACE);
            g2.fillRect(0, 0, w, h);
            g2.setColor(new Color(0x2F2C29));
            g2.fillRect(0, h - 1, w, 1);
            if (column == 0) {
                int s = 36;
                g2.setColor(Theme.avatarColour(player.name()));
                g2.fillRoundRect(8, (h - s) / 2, s, s, 12, 12);
                g2.setColor(Color.WHITE);
                g2.setFont(Theme.font(Font.BOLD, 17));
                FontMetrics fm = g2.getFontMetrics();
                String letter = player.name().substring(0, 1).toUpperCase();
                g2.drawString(letter, 8 + (s - fm.stringWidth(letter)) / 2, (h - fm.getHeight()) / 2 + fm.getAscent());
                g2.setFont(Theme.font(Font.BOLD, 15));
                fm = g2.getFontMetrics();
                int x = 8 + s + 12;
                g2.setColor(Theme.TEXT);
                g2.drawString(player.name(), x, h / 2 - 2);
                int nameWidth = fm.stringWidth(player.name());
                if (player.friend()) {
                    g2.setFont(Theme.font(Font.BOLD, 11));
                    FontMetrics bm = g2.getFontMetrics();
                    String badge = "BẠN BÈ";
                    int bw = bm.stringWidth(badge) + 12;
                    g2.setColor(new Color(0x3A4A2E));
                    g2.fillRoundRect(x + nameWidth + 8, h / 2 - 16, bw, 18, 9, 9);
                    g2.setColor(Theme.GREEN_HOVER);
                    g2.drawString(badge, x + nameWidth + 14, h / 2 - 3);
                }
                g2.setFont(Theme.font(Font.PLAIN, 12));
                g2.setColor(Theme.TEXT_3);
                g2.drawString("id " + player.id(), x, h / 2 + 15);
            } else if (column == 1) {
                g2.setFont(Theme.font(Font.BOLD, 15));
                FontMetrics fm = g2.getFontMetrics();
                String rating = String.valueOf(player.rating());
                g2.setColor(Theme.TEXT_2);
                g2.drawString(rating, w - fm.stringWidth(rating) - 18, (h - fm.getHeight()) / 2 + fm.getAscent());
            } else if (column == 3) {
                paintAction(g2, w, h);
            } else {
                String text = Texts.status(player.status());
                Color dot = switch (player.status()) {
                    case IDLE -> Theme.GREEN;
                    case SEARCHING -> Theme.ORANGE;
                    case PLAYING -> Theme.BLUE;
                };
                g2.setFont(Theme.font(Font.BOLD, 12));
                FontMetrics fm = g2.getFontMetrics();
                int pw = fm.stringWidth(text) + 30;
                int px = w - pw - 12;
                int py = (h - 24) / 2;
                g2.setColor(Theme.SURFACE_2);
                g2.fillRoundRect(px, py, pw, 24, 24, 24);
                g2.setColor(dot);
                g2.fillOval(px + 10, py + 8, 8, 8);
                g2.setColor(Theme.TEXT_2);
                g2.drawString(text, px + 23, py + (24 - fm.getHeight()) / 2 + fm.getAscent());
            }
            g2.dispose();
        }
    }
}
