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
import java.util.List;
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
 * The lobby. Left: "Chơi" (find a RANDOM / RANKED match, C1/C3; the pending invitation, D1) and adding a friend by id
 * (B2). Right: everybody online (B1), friends first; pick a player to invite (D1) or add as a friend (B2).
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
    private final FlatButton invite = Widgets.button("Mời chơi", Kind.PRIMARY);
    private final FlatButton addFriend = Widgets.button("Kết bạn", Kind.SECONDARY);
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

    LobbyPanel(ChessClientApp app) {
        super(new BorderLayout(18, 0));
        this.app = app;
        setBackground(Theme.BACKGROUND);
        setBorder(BorderFactory.createEmptyBorder(20, 22, 22, 22));

        add(leftColumn(), BorderLayout.WEST);
        add(playersCard(), BorderLayout.CENTER);

        invite.addActionListener(e -> {
            if (selected() != null) {
                app.invite(selected().id());
            }
        });
        addFriend.addActionListener(e -> {
            if (selected() != null) {
                app.addFriend(selected().id());
            }
        });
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
        header.add(Widgets.label("Nhấp đúp vào tên để mời chơi", Font.PLAIN, 13, Theme.TEXT_3), BorderLayout.EAST);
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
        table.getSelectionModel().addListSelectionListener(e -> updateButtons());
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && selected() != null && invite.isEnabled()) {
                    app.invite(selected().id());
                }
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

        JPanel footer = Widgets.clear(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        footer.add(addFriend);
        footer.add(invite);
        card.add(footer, BorderLayout.SOUTH);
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
        players.rows = new ArrayList<>();
        players.fireTableDataChanged();
        onlineTitle.setText("Người chơi online");
        friendId.setText("");
        updateButtons();
    }

    private void updateButtons() {
        boolean free = searching == null && pendingInviteTo == null;
        OnlinePlayer p = selected();
        // client-side checks before INVITE (the server checks them again): a friend (NOT_FRIEND), IDLE (BUSY),
        // and no invitation of mine already waiting (INVITE_PENDING)
        invite.setEnabled(free && p != null && p.status() == PlayerStatus.IDLE && p.friend());
        invite.setToolTipText(p != null && !p.friend() ? "Chỉ mời được người bạn đã thêm làm bạn" : null);
        addFriend.setEnabled(p != null && !p.friend());
        addFriendById.setEnabled(searching == null);
        friendId.setEnabled(searching == null);
        random.setEnabled(free);
        ranked.setEnabled(free);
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
            return 3; // player, rating, status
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
        private boolean selectedRow;

        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean isSelected, boolean hasFocus,
                                                       int row, int col) {
            this.player = (OnlinePlayer) value;
            this.column = col;
            this.selectedRow = isSelected;
            return this;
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
