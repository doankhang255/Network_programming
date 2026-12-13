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
    private final IncomingCard incoming = new IncomingCard();
    private final JTextField friendId = Widgets.textField("Id bạn bè", 8);
    private final FlatButton addFriendById = Widgets.iconButton(Icons.Glyph.USER_PLUS, Kind.SECONDARY,
            "Kết bạn bằng id (khi bạn ấy offline)", 24);
    private final ModeTile random = new ModeTile("Đấu nhanh", "Không tính Elo", Icons.Glyph.BOLT, Theme.GREEN,
            Theme.GREEN_DARK, Theme.INK, new Color(0x3A3F46));
    private final ModeTile ranked = new ModeTile("Đấu xếp hạng", "Tính Elo", Icons.Glyph.TROPHY,
            new Color(0x2A2E34), new Color(0x5E646C), Theme.TEXT, Theme.TEXT_3);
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
        super(new BorderLayout(18, 0));
        this.app = app;
        setBackground(Theme.BACKGROUND);
        setBorder(BorderFactory.createEmptyBorder(14, 22, 18, 22));

        add(leftColumn(), BorderLayout.WEST);
        JPanel right = Widgets.clear(new BorderLayout(0, 16)); // invitations above the player list, full width
        right.add(incoming, BorderLayout.NORTH);
        right.add(playersCard(), BorderLayout.CENTER);
        add(right, BorderLayout.CENTER);

        addFriendById.addActionListener(e -> addById());
        friendId.addActionListener(e -> addById());
        random.addActionListener(e -> app.findMatch(MatchMode.RANDOM));
        ranked.addActionListener(e -> app.findMatch(MatchMode.RANKED));
        cancel.setGlyph(Icons.Glyph.CLOSE, 20);
        waitTime.setFont(Theme.mono(Font.BOLD, 34));
        waitTime.setForeground(Theme.GOLD);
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
        c.fill = GridBagConstraints.BOTH;
        c.weightx = 1;
        c.weighty = 1;                       // the two tiles share the height: the column ends with the list
        c.insets = new Insets(0, 0, 16, 0);
        column.add(playCard(), c);
        c.weighty = 0;
        c.insets = new Insets(0, 0, 0, 0);
        column.add(friendCard(), c);
        column.setPreferredSize(new Dimension(360, 10));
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

        playArea.add(idle, IDLE_VIEW);
        playArea.add(wait, WAIT_VIEW);
        playArea.setPreferredSize(new Dimension(360, 400));
        return playArea;
    }

    /** Adding a friend by id (B2), for a friend who is offline: an input and one icon button. */
    private JComponent friendCard() {
        Card card = new Card(new BorderLayout(10, 0), Theme.SURFACE, 18);
        card.setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 14));
        card.add(friendId, BorderLayout.CENTER);
        card.add(addFriendById, BorderLayout.EAST);
        return card;
    }

    /** A big coloured tile with an icon, a title in upper case and one short line: one way to play (C1). */
    private static final class ModeTile extends javax.swing.JButton {
        private final String subtitle;
        private final Icons.Glyph glyph;
        private final Color face;
        private final Color edge;
        private final Color subColour;
        private final Color ink;
        private boolean hover;

        ModeTile(String title, String subtitle, Icons.Glyph glyph, Color face, Color edge, Color ink, Color subColour) {
            super(title);
            this.subtitle = subtitle;
            this.glyph = glyph;
            this.face = face;
            this.edge = edge;
            this.subColour = subColour;
            this.ink = ink;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            setPreferredSize(new Dimension(360, 128));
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
            g2.fillRoundRect(0, shift, w, h - 7 - shift + (shift > 0 ? 7 : 0), 22, 22);
            int iconSize = 58; // icon, title and one line, centred in the tile
            g2.setFont(Widgets.tracked(Theme.font(Font.BOLD, 28)));
            FontMetrics fm = g2.getFontMetrics();
            String title = Theme.caps(getText());
            java.awt.Font subFont = Theme.font(Font.BOLD, 17);
            FontMetrics sm = g2.getFontMetrics(subFont);
            int block = iconSize + 16 + fm.getHeight() + 2 + sm.getHeight();
            int top = shift + (h - 7 - block) / 2;
            Icons.paint(g2, glyph, (w - iconSize) / 2f, top, iconSize, ink);
            int y = top + iconSize + 16 + fm.getAscent();
            g2.setColor(ink);
            g2.drawString(title, (w - fm.stringWidth(title)) / 2, y);
            g2.setFont(subFont);
            g2.setColor(subColour);
            g2.drawString(subtitle, (w - sm.stringWidth(subtitle)) / 2, y + fm.getDescent() + 2 + sm.getAscent());
            g2.dispose();
        }
    }

    private JComponent playersCard() {
        Card card = new Card(new BorderLayout(0, 10), Theme.SURFACE, 18);
        card.setBorder(BorderFactory.createEmptyBorder(16, 18, 14, 18));

        JPanel header = Widgets.clear(new BorderLayout());
        header.add(onlineTitle, BorderLayout.WEST);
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
            table.setCursor(java.awt.Cursor.getPredefinedCursor(column == ACTION && p != null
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
            return p.name() + " " + Texts.status(p.status()).toLowerCase() + ".";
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
        onlineTitle.setText(Theme.caps("Đang online  " + list.size()));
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
        startWaiting("Đang tìm đối thủ", mode == MatchMode.RANKED ? "Đấu xếp hạng" : "Đấu nhanh", true);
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
        startWaiting("Đã mời " + nameOf(id), "Chờ trả lời",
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
        onlineTitle.setText(Theme.caps("Đang online"));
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
        app.updateLeaderboardButton(); // the leaderboard is only for IDLE players (B3)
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
     * The invitations received, at the top of the lobby (not floating windows over the player list): the newest one
     * is a big gold banner "X thách đấu bạn!" with the seconds left of the server's 30 s, "Vào đấu" and ✕; the
     * others are one line "+2 lời mời khác" that opens into smaller rows. Hidden when there is none.
     */
    private final class IncomingCard extends JPanel {
        private final Map<String, Invite> rows = new LinkedHashMap<>();
        private final Timer tick = new Timer(250, e -> repaint());
        private boolean expanded;

        private final class Invite {
            final String id;
            final String name;
            final long deadline = System.currentTimeMillis() + Protocol.INVITE_TIMEOUT_SECONDS * 1000L;

            Invite(String id, String name) {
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

        void add(String id, String name) {
            rows.remove(id);
            rows.put(id, new Invite(id, name));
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
            expanded = false;
            changed();
        }

        private void accept(Invite invite) {
            remove(invite.id);
            app.acceptInvite(invite.id);
        }

        private void decline(Invite invite) {
            remove(invite.id);
            app.declineInvite(invite.id);
            info("Đã từ chối " + invite.name + ".", false);
        }

        /** Rebuilds the banner and the other rows. */
        private void changed() {
            removeAll();
            List<Invite> all = new ArrayList<>(rows.values());
            if (!all.isEmpty()) {
                Invite newest = all.get(all.size() - 1);
                add(row(newest, true));
                List<Invite> others = all.subList(0, all.size() - 1);
                if (!others.isEmpty()) {
                    add(javax.swing.Box.createVerticalStrut(8));
                    add(moreBar(others));
                    if (expanded) {
                        for (int i = others.size() - 1; i >= 0; i--) {
                            add(javax.swing.Box.createVerticalStrut(6));
                            add(row(others.get(i), false));
                        }
                    }
                }
            }
            setVisible(!all.isEmpty());
            if (all.isEmpty()) {
                tick.stop();
            } else if (!tick.isRunning()) {
                tick.start();
            }
            LobbyPanel.this.revalidate();
            LobbyPanel.this.repaint();
        }

        private JComponent moreBar(List<Invite> others) {
            StringBuilder names = new StringBuilder();
            for (Invite i : others) {
                names.append(names.length() == 0 ? "" : ", ").append(i.name);
            }
            Card bar = new Card(new BorderLayout(10, 0), Theme.GOLD_SOFT, 14);
            bar.setBorder(BorderFactory.createEmptyBorder(8, 16, 8, 10));
            bar.setAlignmentX(LEFT_ALIGNMENT);
            bar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 48));
            bar.add(Widgets.label("+" + others.size() + " lời mời khác: " + names, Font.BOLD, 16, Theme.TEXT_2),
                    BorderLayout.CENTER);
            FlatButton toggle = Widgets.button(expanded ? "Ẩn" : "Xem", Kind.GHOST);
            toggle.setForeground(Theme.GOLD);
            toggle.addActionListener(e -> {
                expanded = !expanded;
                changed();
            });
            bar.add(toggle, BorderLayout.EAST);
            return bar;
        }

        /** One invitation: big gold banner (the newest) or a smaller row on dark gold. */
        private JComponent row(Invite invite, boolean big) {
            Card card = new Card(new BorderLayout(14, 0), big ? Theme.GOLD : Theme.GOLD_SOFT, 18);
            card.setBorder(BorderFactory.createEmptyBorder(big ? 12 : 8, 14, big ? 12 : 8, 14));
            card.setAlignmentX(LEFT_ALIGNMENT);
            card.setMaximumSize(new Dimension(Integer.MAX_VALUE, big ? 78 : 60));
            Color ink = big ? Theme.GOLD_INK : Theme.TEXT_2;
            int ringSize = big ? 50 : 40;
            JComponent ring = new JComponent() { // seconds left, inside a ring that empties
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = Widgets.smooth(g);
                    int sz = ringSize - 6;
                    g2.setStroke(new java.awt.BasicStroke(big ? 5f : 4f));
                    g2.setColor(big ? new Color(0x8C929A) : Theme.SURFACE_2);
                    g2.drawOval(3, 3, sz, sz);
                    g2.setColor(ink);
                    g2.drawArc(3, 3, sz, sz, 90, Math.round(360 * invite.fractionLeft()));
                    g2.setFont(Theme.font(Font.BOLD, big ? 17 : 14));
                    FontMetrics fm = g2.getFontMetrics();
                    String t = String.valueOf(invite.secondsLeft());
                    g2.drawString(t, (ringSize - fm.stringWidth(t)) / 2, (ringSize - fm.getHeight()) / 2 + fm.getAscent());
                    g2.dispose();
                }
            };
            ring.setPreferredSize(new Dimension(ringSize, ringSize));
            card.add(ring, BorderLayout.WEST);
            JLabel text = Widgets.label(invite.name + " thách đấu bạn!", Font.BOLD, big ? 21 : 17, ink);
            text.setToolTipText("#" + invite.id + " · ván riêng, không tính Elo");
            card.add(text, BorderLayout.CENTER);
            FlatButton no = Widgets.iconButton(Icons.Glyph.CLOSE, Kind.SECONDARY, "Từ chối", big ? 22 : 18);
            if (big) {
                no.setForeground(Theme.TEXT);
            }
            FlatButton yes = Widgets.button("Vào đấu", big ? Kind.BLACK : Kind.PRIMARY); // contrast with the banner
            yes.setGlyph(Icons.Glyph.SWORDS, big ? 22 : 18);
            if (big) {
                yes.setFont(Widgets.tracked(Theme.font(Font.BOLD, 17)));
            }
            no.addActionListener(e -> decline(invite));
            yes.addActionListener(e -> accept(invite));
            JPanel buttons = Widgets.clear(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            buttons.add(no);
            buttons.add(yes);
            JPanel east = Widgets.clear(new GridBagLayout());
            east.add(buttons);
            card.add(east, BorderLayout.EAST);
            return card;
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
            boolean usable = friend ? whyNoInvite(player) == null : searching == null;
            boolean hot = usable && row == hoverRow && hoverColumn == ACTION;
            int bw = 54;
            int bh = 44;
            int bx = w - bw - 8;
            int by = (h - bh) / 2 - 2;
            Color face = friend ? (hot ? Theme.GREEN_HOVER : Theme.GREEN) : (hot ? Theme.SURFACE_HOVER : Theme.SURFACE_2);
            Color edge = friend ? Theme.GREEN_DARK : Theme.EDGE;
            if (!usable) {
                g2.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, 0.35f));
            }
            g2.setColor(edge);
            g2.fillRoundRect(bx, by, bw, bh + 4, 12, 12);
            g2.setColor(face);
            g2.fillRoundRect(bx, by, bw, bh, 12, 12);
            Icons.paint(g2, friend ? Icons.Glyph.SWORDS : Icons.Glyph.USER_PLUS, bx + (bw - 26) / 2f, by + (bh - 26) / 2f,
                    26, friend ? Theme.INK : Theme.TEXT);
            g2.setComposite(java.awt.AlphaComposite.SrcOver);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = Widgets.smooth(g);
            int w = getWidth();
            int h = getHeight();
            g2.setColor(selectedRow ? Theme.ROW_ALT : Theme.SURFACE);
            g2.fillRect(0, 0, w, h);
            if (column == 0) {
                int s = 48;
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
                g2.setFont(Theme.font(Font.BOLD, 18));
                fm = g2.getFontMetrics();
                int x = ax + s + 14;
                g2.setColor(Theme.TEXT);
                g2.drawString(player.name(), x, h / 2 - 3);
                if (player.friend()) {
                    Icons.paint(g2, Icons.Glyph.HEART, x + fm.stringWidth(player.name()) + 8, h / 2 - 19, 17, Theme.GOLD);
                }
                g2.setFont(Theme.font(Font.BOLD, 16));
                g2.setColor(Theme.TEXT_3);
                g2.drawString(String.valueOf(player.rating()), x, h / 2 + 19);
            } else {
                paintAction(g2, w, h);
            }
            if (column == 0 && player.status() != PlayerStatus.IDLE) { // busy: one clear word, not a colour code
                String word = Theme.caps(player.status() == PlayerStatus.PLAYING ? "Đang đấu" : "Đang tìm trận");
                g2.setFont(Widgets.tracked(Theme.font(Font.BOLD, 14)));
                FontMetrics pm = g2.getFontMetrics();
                int pw = pm.stringWidth(word) + 24;
                int ph = 30;
                int px = w - pw - 10;
                int py = (h - ph) / 2;
                g2.setColor(Theme.SURFACE_2);
                g2.fillRoundRect(px, py, pw, ph, ph, ph);
                g2.setColor(Theme.TEXT_2);
                g2.drawString(word, px + 12, py + (ph - pm.getHeight()) / 2 + pm.getAscent());
            }
            g2.dispose();
        }
    }
}
