package hust.chess.client.ui;

import hust.chess.client.game.LocalBoard;
import hust.chess.client.ui.Widgets.Card;
import hust.chess.client.ui.Widgets.FlatButton;
import hust.chess.client.ui.Widgets.Kind;
import hust.chess.common.protocol.Protocol;
import hust.chess.common.protocol.Values.Colour;
import hust.chess.common.protocol.Values.EndReason;
import hust.chess.common.protocol.Values.GameMode;
import hust.chess.common.protocol.Values.GameResult;
import hust.chess.common.protocol.Values.MatchMode;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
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
import java.awt.LayoutManager;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ListCellRenderer;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/**
 * One game (group F), laid out like chess.com: the opponent's bar above the board, yours below, each with its clock;
 * on the right the moves, draw offers and the result. The clocks count down locally from the
 * {@code whiteMs}/{@code blackMs} of the last MOVED; the server's clock decides (GAME_OVER TIMEOUT).
 */
final class GamePanel extends JPanel {

    private static final String ACTIONS = "actions";
    private static final String RESULT = "result";

    private final ChessClientApp app;
    private final LocalBoard board = new LocalBoard();
    private final BoardView view;
    private record Position(String fen, String uci) {}
    private final java.util.List<Position> history = new java.util.ArrayList<>();
    private final LocalBoard replay = new LocalBoard();
    private int shownPly;
    private final FlatButton first = Widgets.iconButton(Icons.Glyph.FIRST, Kind.GHOST, "Vị trí đầu", 19);
    private final FlatButton previous = Widgets.iconButton(Icons.Glyph.PREV, Kind.GHOST, "Nước trước", 19);
    private final FlatButton next = Widgets.iconButton(Icons.Glyph.NEXT, Kind.GHOST, "Nước sau", 19);
    private final FlatButton last = Widgets.iconButton(Icons.Glyph.LAST, Kind.GHOST, "Mới nhất", 19);
    private final PlayerBar opponentBar = new PlayerBar();
    private final PlayerBar myBar = new PlayerBar();
    private final JLabel modeLabel = Widgets.title(" ", 18);
    private final JLabel roomLabel = Widgets.label(" ", Font.PLAIN, 14, Theme.TEXT_3);
    private final JLabel status = Widgets.label(" ", Font.BOLD, 16, Theme.TEXT);
    private String statusText = " ";
    private final DefaultListModel<String[]> moves = new DefaultListModel<>();
    private final JList<String[]> moveList = new JList<>(moves);
    private final FlatButton offerDraw = Widgets.button("½   Hòa", Kind.SECONDARY);
    private final FlatButton addFriend = Widgets.iconButton(Icons.Glyph.USER_PLUS, Kind.SECONDARY, "Kết bạn", 26);
    private final FlatButton resign = Widgets.button("Xin thua", Kind.DANGER).setGlyph(Icons.Glyph.FLAG, 17);
    private final Card drawBox = new Card(new BorderLayout(0, 10), Theme.GOLD_SOFT, 16);
    private final JLabel drawTitle = Widgets.label(" ", Font.BOLD, 19, Theme.TEXT_2);
    private String opponentName = "";
    private final JPanel bottom = Widgets.clear(new BorderLayout());
    private JComponent actionsPanel;
    private JComponent resultPanel;
    private final JLabel resultTitle = Widgets.title(" ", 26);
    private final JLabel resultReason = Widgets.label(" ", Font.BOLD, 17, Theme.TEXT_2);
    private final JLabel resultRating = Widgets.label(" ", Font.BOLD, 19, Theme.LIME);
    private final Timer ticker;

    private String room;
    private Colour myColour;
    private GameMode mode;
    private boolean finished;
    /** MOVE sent, no MOVED / MOVE_REJECTED yet: the board stays locked (the board itself only changes on MOVED). */
    private boolean waitingServer;
    private boolean endingPending;
    private int myOffers;
    private boolean myOfferPending;
    private boolean opponentOffering;
    private final FlatButton accept = Widgets.button("Đồng ý", Kind.PRIMARY);
    private final FlatButton decline = Widgets.button("Không", Kind.SECONDARY);
    private long whiteMs;
    private long blackMs;
    private boolean clockRunning;
    private long turnStartedNanos;
    private long matchFoundNanos;
    private int moveCount;

    GamePanel(ChessClientApp app) {
        super(new BorderLayout(18, 0));
        this.app = app;
        setBackground(Theme.BACKGROUND);
        setBorder(BorderFactory.createEmptyBorder(8, 12, 6, 12));
        view = new BoardView(board, this::sendMove);

        // the board takes the whole height (about 2/3 of the width); names and clocks sit in the side column,
        // the opponent above the moves and me below them, in the same order as on the board
        JPanel column = Widgets.clear(new BoardColumnLayout());
        column.add(opponentBar);
        column.add(view);
        column.add(myBar);
        add(column, BorderLayout.CENTER);
        add(sidebar(), BorderLayout.EAST);

        ticker = new Timer(100, e -> updateClocks());
    }

    private JComponent sidebar() {
        Card side = new Card(new BorderLayout(0, 12), Theme.SURFACE, 18);
        side.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
        side.setPreferredSize(new Dimension(304, 10));
        offerDraw.setToolTipText("Đề nghị hòa");
        JPanel top = Widgets.clear(new GridLayout(2, 1, 0, 5));
        top.add(modeLabel);
        top.add(roomLabel);
        side.add(top, BorderLayout.NORTH);

        moveList.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mousePressed(java.awt.event.MouseEvent e) {
                int row = moveList.locationToIndex(e.getPoint());
                if (row >= 0 && moveList.getCellBounds(row, row).contains(e.getPoint())) {
                    int column = e.getX() < moveList.getWidth() / 2 + 26 ? 1 : 2;
                    showPly(row * 2 + column);
                }
            }
        });
        moveList.setCellRenderer(new MoveRenderer());
        moveList.setBackground(Theme.SURFACE);
        moveList.setFocusable(false);
        moveList.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        JScrollPane scroll = new JScrollPane(moveList);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(Theme.SURFACE);
        JPanel movesBox = Widgets.clear(new BorderLayout(0, 6));
        movesBox.add(Widgets.title("Nước đi", 16), BorderLayout.NORTH);
        movesBox.add(scroll, BorderLayout.CENTER);
        JPanel nav = Widgets.clear(new GridLayout(1, 4, 4, 0));
        nav.add(first);
        nav.add(previous);
        nav.add(next);
        nav.add(last);
        first.addActionListener(e -> showPly(0));
        previous.addActionListener(e -> showPly(shownPly - 1));
        next.addActionListener(e -> showPly(shownPly + 1));
        last.addActionListener(e -> showPly(moveCount));
        movesBox.add(nav, BorderLayout.SOUTH);
        side.add(movesBox, BorderLayout.CENTER);

        JPanel south = Widgets.clear(new BorderLayout(0, 10));
        status.setHorizontalAlignment(JLabel.CENTER);
        south.add(status, BorderLayout.NORTH);
        south.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent e) {
                renderStatus();
            }
        });

        drawBox.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
        drawBox.add(drawTitle, BorderLayout.NORTH);
        JPanel offerButtons = Widgets.clear(new GridLayout(1, 2, 8, 0));
        offerButtons.add(decline);
        offerButtons.add(accept);
        drawBox.add(offerButtons, BorderLayout.CENTER);
        drawBox.setVisible(false);
        south.add(drawBox, BorderLayout.CENTER);

        JPanel actions = Widgets.clear(new GridLayout(1, 2, 10, 0));
        actions.add(offerDraw);
        opponentBar.tools.add(addFriend, BorderLayout.WEST);
        addFriend.addActionListener(e -> {
            String id = app.playerId(opponentName);
            if (id != null && !app.isFriend(id)) {
                addFriend.setEnabled(false);
                app.addFriend(id);
            }
        });
        actions.add(resign);

        Card result = new Card(new GridBagLayout(), Theme.SURFACE_2, 16);
        result.setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 14));
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.insets = new Insets(2, 0, 2, 0);
        result.add(resultTitle, c);
        result.add(resultReason, c);
        result.add(resultRating, c);
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        c.insets = new Insets(12, 0, 0, 0);
        JPanel resultButtons = Widgets.clear(new GridLayout(1, 2, 8, 0));
        FlatButton back = Widgets.button("Về sảnh", Kind.SECONDARY);
        back.setGlyph(Icons.Glyph.HOME, 18);
        FlatButton again = Widgets.button("Ván mới", Kind.PRIMARY);
        again.setGlyph(Icons.Glyph.BOLT, 18);
        resultButtons.add(back);
        resultButtons.add(again);
        result.add(resultButtons, c);

        actionsPanel = actions;
        resultPanel = result;
        showBottom(ACTIONS);
        south.add(bottom, BorderLayout.SOUTH);
        side.add(south, BorderLayout.SOUTH);

        offerDraw.addActionListener(e -> {
            String originalRoom = room;
            if (!Dialogs.confirm(this, "Đề nghị hòa?", "Gửi đề nghị cho " + opponentName + "?",
                    "Gửi đề nghị", "Hủy", false) || !isPlaying()
                    || !originalRoom.equals(room) || waitingServer || myOfferPending) {
                return;
            }
            // A draw offer can arrive inside the confirmation dialog's event loop.
            if (opponentOffering) {
                answerDraw(true);
                return;
            }
            myOffers++;
            myOfferPending = true;
            info("Đã đề nghị hòa, chờ đối thủ trả lời.", false);
            updateButtons();
            app.offerDraw(room);
        });
        accept.addActionListener(e -> answerDraw(true));
        decline.addActionListener(e -> answerDraw(false));
        resign.addActionListener(e -> {
            if (Dialogs.confirm(this, "Xin thua?", "Ván sẽ kết thúc và đối thủ thắng.", "Xin thua", "Chơi tiếp", true)
                    && isPlaying() && resign.isEnabled()) {
                lockUntilResult(true);
                app.resign(room);
            }
        });
        back.addActionListener(e -> app.backToLobby());
        again.addActionListener(e -> newGame());
        return side;
    }

    private void lockUntilResult(boolean ending) {
        endingPending = ending;
        waitingServer = true;
        view.setWaiting(true);
        updateButtons();
    }

    private void answerDraw(boolean agreed) {
        if (!isPlaying() || waitingServer || !opponentOffering) {
            return;
        }
        clearDrawOffer();
        if (agreed) {
            lockUntilResult(true);
            app.acceptDraw(room);
        } else {
            updateButtons();
            app.declineDraw(room);
        }
    }

    private void clearDrawOffer() {
        opponentOffering = false;
        drawBox.setVisible(false);
        revalidate();
        repaint();
    }

    private void newGame() {
        app.backToLobby();
        app.findMatch(mode == GameMode.RANKED ? MatchMode.RANKED : MatchMode.RANDOM);
    }

    private void showPly(int ply) {
        if (waitingServer || history.isEmpty()) {
            return;
        }
        shownPly = Math.max(0, Math.min(ply, moveCount));
        Position position = history.get(shownPly);
        boolean live = shownPly == moveCount;
        if (!live) {
            replay.load(position.fen());
        }
        view.showBoard(live ? board : replay, position.uci(), live && isPlaying());
        info(live ? " " : "Xem lại · " + shownPly + "/" + moveCount, false);
        moveList.ensureIndexIsVisible(Math.max(0, (shownPly - 1) / 2));
        moveList.repaint();
        updateButtons();
        updateTurn();
    }

    /** The action buttons during the game, the result card after it (only one is in the layout, at its own height). */
    private void showBottom(String which) {
        bottom.removeAll();
        bottom.add(which.equals(RESULT) ? resultPanel : actionsPanel, BorderLayout.CENTER);
        bottom.revalidate();
        bottom.repaint();
    }

    String room() {
        return room;
    }

    boolean isPlaying() {
        return room != null && !finished;
    }

    /** C2 MATCH_FOUND: a new game from the starting position. */
    void start(String newRoom, Colour colour, String opponentName, int opponentRating, GameMode newMode,
               int clockSeconds, String myName, int myRating) {
        room = newRoom;
        myColour = colour;
        mode = newMode;
        finished = false;
        endingPending = false;
        waitingServer = false;
        view.setWaiting(false);
        myOffers = 0;
        myOfferPending = false;
        opponentOffering = false;
        moveCount = 0;
        whiteMs = clockSeconds * 1000L;
        blackMs = clockSeconds * 1000L;
        clockRunning = false;
        matchFoundNanos = System.nanoTime();
        board.load(LocalBoard.START_FEN);
        history.clear();
        history.add(new Position(LocalBoard.START_FEN, null));
        shownPly = 0;
        moves.clear();
        view.setPlayer(colour);
        view.showBoard(board, null, true);
        info(" ", false);
        drawBox.setVisible(false);
        showBottom(ACTIONS);
        this.opponentName = opponentName;
        friendsChanged();
        drawTitle.setText("½  " + opponentName + " muốn hòa");
        opponentBar.setPlayer(opponentName, opponentRating, colour.opposite());
        myBar.setPlayer(myName, myRating, colour);
        String clock = clockSeconds % 60 == 0 ? clockSeconds / 60 + " phút" : clockSeconds + " giây";
        modeLabel.setText(switch (newMode) {
            case RANKED -> "Đấu xếp hạng";
            case RANDOM -> "Đấu nhanh";
            case INVITE -> "Phòng bạn bè";
        });
        modeLabel.setIcon(Icons.of(newMode == GameMode.RANKED ? Icons.Glyph.TROPHY : Icons.Glyph.SWORDS,
                20, Theme.GOLD));
        modeLabel.setIconTextGap(9);
        roomLabel.setText(newRoom + "    ·    " + clock);
        ticker.start();
        updateClocks();
        updateButtons();
    }

    /**
     * F1: the player made a move on the board. Only sent; the board does not change until the server answers
     * MOVED (the server is the referee: turn, legality, clock). Locked until then, so no second move is sent.
     */
    private void sendMove(String uci) {
        if (!isPlaying() || waitingServer || shownPly != moveCount) {
            return;
        }
        lockUntilResult(false);
        info("Chờ xác nhận…", false);
        updateTurn();
        app.move(room, uci);
    }

    /** MOVE_REJECTED or an ERROR for MOVE: the board is unlocked again. */
    void moveAnswered() {
        if (endingPending) {
            return;
        }
        waitingServer = false;
        view.setWaiting(false);
        updateButtons();
    }

    /** F1 MOVED: the board (FEN) the server accepted, times; the side to move is read from the FEN. */
    void moved(String uci, String fen, long newWhiteMs, long newBlackMs) {
        if (opponentOffering && board.sideToMove() == myColour) {
            clearDrawOffer();
        }
        moveAnswered();
        String san = board.san(uci); // on the position before the move: e4, Nf3, O-O… for the move list
        board.load(fen);
        Colour turn = board.sideToMove();
        whiteMs = newWhiteMs;
        blackMs = newBlackMs;
        clockRunning = true;
        turnStartedNanos = System.nanoTime();
        moveCount++;
        history.add(new Position(fen, uci));
        shownPly = moveCount;
        if (moveCount % 2 == 1) {
            moves.addElement(new String[] {String.valueOf((moveCount + 1) / 2), san, ""});
        } else {
            String[] last = moves.get(moves.size() - 1);
            moves.set(moves.size() - 1, new String[] {last[0], last[1], san});
        }
        moveList.ensureIndexIsVisible(moves.size() - 1);
        view.showBoard(board, uci, true);
        if (board.checkedKing() != null) {
            info(turn == myColour ? "Bạn đang bị chiếu!" : "Chiếu!", turn == myColour);
        } else {
            info(" ", false); // whose turn it is shows next to the clocks
        }
        updateClocks();
        updateButtons();
    }

    void moveRejected(String reason) {
        view.flashRejected();
        moveAnswered();
        info(Texts.moveRejected(reason), true);
        view.clearSelection();
    }

    /** F3: the opponent offers a draw. */
    void drawOffered() {
        if (myOfferPending) {
            return; // crossed offers: the server will send GAME_OVER
        }
        opponentOffering = true;
        drawBox.setVisible(true);
        updateButtons();
        revalidate();
    }

    /** F5: my offer was declined (by the button, or because the opponent moved). */
    void drawDeclined() {
        myOfferPending = false;
        info("Đối thủ không đồng ý hòa.", false);
        updateButtons();
    }

    /** An ERROR answer to one of my draw messages: the offer is gone or not allowed (an ERROR is not counted). */
    void drawError(String type) {
        boolean wasMyOffer = type.equals("OFFER_DRAW");
        if (wasMyOffer && myOfferPending) {
            myOffers--;
        }
        myOfferPending = false;
        clearDrawOffer();
        if (type.equals("ACCEPT_DRAW")) {
            endRejected();
        }
        updateButtons();
        info("Đề nghị hòa không còn hiệu lực.", true);
    }

    void endRejected() {
        endingPending = false;
        moveAnswered();
        updateTurn();
    }

    /** F2 GAME_OVER: the result replaces the buttons, and a dialog tells it once. */
    void gameOver(GameResult result, EndReason reason, int ratingChange) {
        finished = true;
        endingPending = false;
        moveAnswered();
        showPly(moveCount);
        clockRunning = false;
        ticker.stop();
        if (reason == EndReason.TIMEOUT) {
            if (board.sideToMove() == Colour.WHITE) {
                whiteMs = 0;
            } else {
                blackMs = 0;
            }
        }
        updateClocks();
        view.setInteractive(false);
        drawBox.setVisible(false);
        String title = Texts.result(result, myColour);
        boolean won = title.startsWith("Bạn thắng");
        boolean lost = title.startsWith("Bạn thua");
        String big = won ? "Chiến thắng" : lost ? "Thất bại" : result == GameResult.ABORTED ? "Ván bị hủy" : "Hòa";
        Color tone = won ? Theme.GOLD : lost ? Theme.RED : Theme.TEXT;
        String why = Texts.reason(reason);
        resultTitle.setText(big);
        resultTitle.setForeground(tone);
        resultReason.setText(Texts.capitalize(why));
        String ratingText;
        Color ratingTone;
        if (mode == GameMode.RANKED && result != GameResult.ABORTED) {
            ratingText = (ratingChange > 0 ? "+" : "") + ratingChange + " Elo";
            ratingTone = ratingChange > 0 ? Theme.LIME : ratingChange < 0 ? Theme.RED : Theme.TEXT_2;
        } else {
            ratingText = "Không tính Elo";
            ratingTone = Theme.TEXT_3;
        }
        resultRating.setText(ratingText);
        resultRating.setForeground(ratingTone);
        Icons.Glyph glyph = won ? Icons.Glyph.CROWN : lost ? Icons.Glyph.FLAG : Icons.Glyph.CHECK;
        String score = won ? "1 – 0" : lost ? "0 – 1" : result == GameResult.DRAW ? "½ – ½" : "–";
        String endedRoom = room;
        SwingUtilities.invokeLater(() -> {
            if (finished && endedRoom.equals(room)) {
                Dialogs.result(this, glyph, big, tone, why, ratingText, ratingTone,
                        myBar.name.getText(), opponentName, score, app::backToLobby, this::newGame);
            }
        });
        addFriend.setVisible(false);
        showBottom(RESULT);
        info(" ", false);
        updateButtons();

    }

    void leave() {
        room = null;
        finished = true;
        updateTurn();
        ticker.stop();
        view.setInteractive(false);
    }

    private void updateButtons() {
        boolean playing = isPlaying() && !waitingServer;
        accept.setEnabled(playing && opponentOffering);
        decline.setEnabled(playing && opponentOffering);
        offerDraw.setEnabled(playing && !myOfferPending && !opponentOffering
                && myOffers < Protocol.MAX_DRAW_OFFERS_PER_GAME);
        offerDraw.setToolTipText("Mỗi ván tối đa " + Protocol.MAX_DRAW_OFFERS_PER_GAME + " lần, còn "
                + (Protocol.MAX_DRAW_OFFERS_PER_GAME - myOffers));
        resign.setEnabled(playing);
        first.setEnabled(!waitingServer && shownPly > 0);
        previous.setEnabled(first.isEnabled());
        last.setEnabled(!waitingServer && shownPly < moveCount);
        next.setEnabled(last.isEnabled());
    }

    /**
     * Whose turn it is, shown where the player looks (next to the clock of the side to move, and a green frame
     * around the board on my turn), not only as a line of text in the side column.
     */
    private void updateTurn() {
        boolean playing = myColour != null && !finished && room != null;
        boolean mine = playing && board.sideToMove() == myColour;
        myBar.setTurn(mine ? (waitingServer ? "Đã gửi…" : "Lượt bạn") : null);
        opponentBar.setTurn(playing && !mine ? "Đang nghĩ…" : null);
        view.setMyTurn(mine && !waitingServer);
    }

    private void updateClocks() {
        if (myColour == null) {
            return;
        }
        long white = whiteMs;
        long black = blackMs;
        Colour turn = board.sideToMove();
        if (clockRunning && !finished) {
            long used = (System.nanoTime() - turnStartedNanos) / 1_000_000;
            if (turn == Colour.WHITE) {
                white -= used;
            } else {
                black -= used;
            }
        }
        boolean running = clockRunning && !finished;
        myBar.setClock(myColour == Colour.WHITE ? white : black, running && turn == myColour);
        opponentBar.setClock(myColour == Colour.WHITE ? black : white, running && turn != myColour);
        updateTurn();
        if (!clockRunning && !finished && moveCount == 0 && !waitingServer) {
            long left = Protocol.FIRST_MOVE_SECONDS - (System.nanoTime() - matchFoundNanos) / 1_000_000_000L;
            if (left >= 0) {
                String countdown = (myColour == Colour.WHITE ? "Nước đầu · " : "Chờ Trắng · ") + left + " giây";
                if (!countdown.equals(statusText)) {
                    info(countdown, false);
                }
            }
        }
    }

    void friendsChanged() {
        String id = app.playerId(opponentName);
        boolean friend = id != null && app.isFriend(id);
        addFriend.setVisible(isPlaying() && !friend);
        addFriend.setEnabled(id != null && !friend && !app.friendPending(id));
        addFriend.setToolTipText(friend ? "Đã là bạn" : id != null && app.friendPending(id)
                ? "Đang chờ trả lời" : "Kết bạn");
    }

    void info(String text, boolean error) {
        status.setForeground(error ? new Color(0xFF6B6B) : Theme.TEXT_2);
        statusText = text;
        renderStatus();
    }

    /**
     * Breaks the status line into lines that fit the real width of the side column, measured with the label's
     * font (an HTML width in px does not match the screen exactly, so the last word could be cut off).
     */
    private void renderStatus() {
        int width = status.getParent() == null ? 0 : status.getParent().getWidth();
        if (width <= 0) {
            width = 270; // not laid out yet: the side column is 310 px minus its padding
        }
        width -= 4; // a little room so a line never touches the edge
        FontMetrics fm = status.getFontMetrics(status.getFont());
        StringBuilder html = new StringBuilder("<html>");
        StringBuilder line = new StringBuilder();
        for (String word : statusText.trim().split(" +")) {
            if (line.length() > 0 && fm.stringWidth(line + " " + word) > width) {
                html.append(line).append(" <br>");
                line.setLength(0);
            }
            if (line.length() > 0) {
                line.append(' ');
            }
            line.append(word);
        }
        html.append(line.length() > 0 ? line : " ").append("</html>");
        status.setText(html.toString());
    }

    // ------------------------------------------------------------------ parts

    /** Lays out [opponent bar, board, my bar] so the bars are exactly as wide as the square board. */
    private static final class BoardColumnLayout implements LayoutManager {
        private static final int BAR = 48;
        private static final int GAP = 6;

        @Override
        public void layoutContainer(Container parent) {
            Insets in = parent.getInsets();
            int w = parent.getWidth() - in.left - in.right;
            int h = parent.getHeight() - in.top - in.bottom;
            int size = Math.max(200, Math.min(w, h - 2 * (BAR + GAP)));
            size -= size % 8;
            int x = in.left + (w - size) / 2;
            int y = in.top + (h - size - 2 * (BAR + GAP)) / 2;
            int width = Math.min(w, Math.max(size, 460));
            int start = in.left + (w - width) / 2;
            parent.getComponent(0).setBounds(start, y, width, BAR);
            parent.getComponent(1).setBounds(x, y + BAR + GAP, size, size);
            parent.getComponent(2).setBounds(start, y + BAR + GAP + size + GAP, width, BAR);
        }

        @Override
        public Dimension preferredLayoutSize(Container parent) {
            return new Dimension(600, 600 + 2 * (BAR + GAP));
        }

        @Override
        public Dimension minimumLayoutSize(Container parent) {
            return new Dimension(320, 320 + 2 * (BAR + GAP));
        }

        @Override
        public void addLayoutComponent(String name, Component comp) {
        }

        @Override
        public void removeLayoutComponent(Component comp) {
        }
    }

    /** Avatar, name, rating and colour on the left; the clock on the right (white when it is running). */
    private static final class PlayerBar extends JPanel {
        private final Widgets.Avatar avatar = new Widgets.Avatar(44);
        private final JLabel name = Widgets.label(" ", Font.BOLD, 19, Theme.TEXT);
        private final JLabel detail = Widgets.label(" ", Font.BOLD, 16, Theme.TEXT_3);
        private final Clock clock = new Clock();
        private final JPanel tools = Widgets.clear(new BorderLayout(7, 0));
        private final TurnTag turn = new TurnTag();

        PlayerBar() {
            super(new BorderLayout(0, 8));
            setOpaque(false);
            JPanel who = Widgets.clear(new BorderLayout(12, 0)); // never wraps to a second line
            JPanel text = Widgets.clear(new GridLayout(2, 1, 0, 0));
            text.add(name);
            text.add(detail);
            JPanel avatarBox = Widgets.clear(new GridBagLayout());
            avatarBox.add(avatar);
            who.add(avatarBox, BorderLayout.WEST);
            who.add(text, BorderLayout.CENTER);
            add(who, BorderLayout.CENTER);
            tools.add(turn, BorderLayout.CENTER);
            tools.add(clock, BorderLayout.EAST);
            add(tools, BorderLayout.EAST);
        }

        void setTurn(String text) {
            turn.set(text);
        }

        void setPlayer(String playerName, int rating, Colour colour) {
            avatar.setPlayerName(playerName);
            name.setText(playerName);
            name.setToolTipText(playerName);
            detail.setText(rating + (colour == Colour.WHITE ? " · Trắng" : " · Đen"));
            detail.setIcon(Icons.of(Icons.Glyph.TROPHY, 16, Theme.TEXT_3));
            detail.setIconTextGap(5);
        }

        void setClock(long millis, boolean running) {
            clock.set(millis, running);
        }
    }

    /** Small pill next to a clock: whose turn it is (green for mine, grey for the opponent's). */
    private static final class TurnTag extends JComponent {
        private String text;

        TurnTag() {
            setPreferredSize(new Dimension(110, 46));
        }

        void set(String newText) {
            if (!java.util.Objects.equals(text, newText)) {
                text = newText;
                repaint();
            }
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (text == null) {
                return;
            }
            Graphics2D g2 = Widgets.smooth(g);
            g2.setFont(Widgets.tracked(Theme.font(Font.BOLD, 13)));
            FontMetrics fm = g2.getFontMetrics();
            int w = fm.stringWidth(text) + 18;
            int h = 34;
            int x = 0;
            int y = (getHeight() - h) / 2;
            boolean mine = text.startsWith("Lượt") || text.startsWith("Đã gửi");
            g2.setColor(mine ? Theme.LIME : Theme.SURFACE_2);
            g2.fillRoundRect(x, y, w, h, h, h);
            g2.setColor(mine ? Theme.INK : Theme.TEXT_2);
            g2.drawString(text, x + 9, y + (h - fm.getHeight()) / 2 + fm.getAscent());
            g2.dispose();
        }
    }

    /** Clock box: dark when waiting, white when running, red under 20 seconds. */
    private static final class Clock extends JComponent {
        private long millis;
        private boolean running;

        Clock() {
            setPreferredSize(new Dimension(119, 46));
        }

        void set(long newMillis, boolean newRunning) {
            if (newMillis != millis || newRunning != running) {
                millis = newMillis;
                running = newRunning;
                repaint();
            }
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = Widgets.smooth(g);
            boolean low = running && millis < 20_000;
            g2.setColor(low ? Theme.CLOCK_LOW_BG : running ? Theme.CLOCK_ACTIVE_BG : Theme.CLOCK_IDLE_BG);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
            String text = Texts.clock(millis);
            g2.setFont(Theme.mono(Font.BOLD, 25));
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(low ? Color.WHITE : running ? Theme.CLOCK_ACTIVE_TEXT : Theme.CLOCK_IDLE_TEXT);
            g2.drawString(text, getWidth() - fm.stringWidth(text) - 14, (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
            if (running) {
                g2.setColor(low ? Color.WHITE : Theme.INK);
                g2.fillOval(14, getHeight() / 2 - 5, 10, 10);
            }
            g2.dispose();
        }
    }

    /** One line of the move list: number, white's move, black's move; every other line slightly lighter. */
    private final class MoveRenderer extends JComponent implements ListCellRenderer<String[]> {
        private String[] row;
        private int index;

        MoveRenderer() {
            setPreferredSize(new Dimension(200, 36));
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends String[]> list, String[] value, int i,
                                                      boolean selected, boolean focus) {
            row = value;
            index = i;
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = Widgets.smooth(g);
            g2.setColor(index % 2 == 0 ? Theme.SURFACE : Theme.ROW_ALT);
            g2.fillRect(0, 0, getWidth(), getHeight());
            g2.setFont(Theme.mono(Font.PLAIN, 16));
            FontMetrics fm = g2.getFontMetrics();
            int y = (getHeight() - fm.getHeight()) / 2 + fm.getAscent();
            g2.setColor(Theme.TEXT_3);
            g2.drawString(row[0] + ".", 12, y);
            g2.setFont(Theme.mono(Font.BOLD, 18));
            int col = Math.max(100, getWidth() / 2 - 24);
            for (int side = 1; side <= 2; side++) {
                int x = 52 + (side - 1) * col;
                boolean selected = shownPly == index * 2 + side;
                if (selected) {
                    g2.setColor(new Color(0x514432));
                    g2.fillRoundRect(x - 9, 2, col - 6, getHeight() - 4, 14, 14);
                }
                g2.setColor(selected ? Theme.GOLD : Theme.TEXT_2);
                g2.drawString(row[side], x, y);
            }
            g2.dispose();
        }
    }
}
