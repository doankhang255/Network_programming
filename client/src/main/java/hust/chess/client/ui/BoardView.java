package hust.chess.client.ui;

import hust.chess.client.game.LocalBoard;
import hust.chess.client.game.LocalBoard.PieceOnSquare;
import hust.chess.common.protocol.Values.Colour;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.font.GlyphVector;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;

/**
 * Draws the board from a {@link LocalBoard} and lets the player click a move: click one of your pieces
 * (its legal squares are marked), then click where it goes. A pawn reaching the last rank asks for the
 * piece. The move is only sent ({@code onMove}); the board changes when the server answers MOVED.
 */
final class BoardView extends JComponent {

    private LocalBoard board;
    private final Consumer<String> onMove;

    private Colour bottom = Colour.WHITE;
    private Colour myColour;
    private boolean interactive;
    /** A move was sent and the server has not answered yet (MOVED / MOVE_REJECTED): no second move. */
    private boolean waiting;
    /** The move sent and waiting for the server: drawn faintly (from / to and a see-through piece). */
    private int[] pendingFrom;
    private int[] pendingTo;
    /** The move the server just refused (MOVE_REJECTED): red for a moment. */
    private int[] rejectedFrom;
    private int[] rejectedTo;
    private final javax.swing.Timer rejectedTimer = new javax.swing.Timer(900, e -> {
        rejectedFrom = null;
        rejectedTo = null;
        repaint();
    });
    /** It is the player's turn: a green frame around the board. */
    private boolean myTurn;
    private int[] selected;
    private List<int[]> targets = new ArrayList<>();
    private int[] lastFrom;
    private int[] lastTo;
    private Font pieceFont;

    /** @param onMove called with the UCI text of the move the player made, e.g. {@code e2e4} */
    BoardView(LocalBoard board, Consumer<String> onMove) {
        this.board = board;
        this.onMove = onMove;
        setPreferredSize(new Dimension(560, 560));
        setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        setMinimumSize(new Dimension(320, 320));
        addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) {
                    clicked(e.getX(), e.getY());
                }
            }
        });
    }

    /** The player's colour is drawn at the bottom. */
    void showBoard(LocalBoard position, String uci, boolean interactive) {
        board = position;
        setLastMove(uci);
        setInteractive(interactive);
    }

    void setPlayer(Colour colour) {
        this.myColour = colour;
        this.bottom = colour;
        clearSelection();
    }

    /** Whether the player may click a move now. */
    void setInteractive(boolean interactive) {
        this.interactive = interactive;
        if (!interactive) {
            clearSelection();
        }
        repaint();
    }

    /** Locks the board between sending MOVE and the server's answer (client-side check: one move at a time). */
    void setWaiting(boolean waiting) {
        this.waiting = waiting;
        if (waiting) {
            clearSelection();
        } else {
            pendingFrom = null;
            pendingTo = null;
        }
        repaint();
    }

    /** MOVE_REJECTED: the faint move turns red for a moment, then disappears (the board did not change). */
    void flashRejected() {
        if (pendingFrom != null) {
            rejectedFrom = pendingFrom;
            rejectedTo = pendingTo;
            rejectedTimer.setRepeats(false);
            rejectedTimer.restart();
        }
        setWaiting(false);
    }

    void setMyTurn(boolean mine) {
        if (mine != myTurn) {
            myTurn = mine;
            repaint();
        }
    }

    void setLastMove(String uci) {
        if (uci == null) {
            lastFrom = null;
            lastTo = null;
        } else {
            lastFrom = LocalBoard.parse(uci.substring(0, 2));
            lastTo = LocalBoard.parse(uci.substring(2, 4));
        }
        clearSelection();
    }

    void clearSelection() {
        selected = null;
        targets = new ArrayList<>();
        repaint();
    }

    /** Width of the wooden frame around the squares. */
    private int frame() {
        return Math.max(4, Math.min(getWidth(), getHeight()) / 90);
    }

    private int cell() {
        return Math.max(1, (Math.min(getWidth(), getHeight()) - 2 * frame()) / 8);
    }

    private int originX() {
        return (getWidth() - cell() * 8) / 2;
    }

    private int originY() {
        return (getHeight() - cell() * 8) / 2;
    }

    /** Screen column/row (0 = left/top) → board file/rank. */
    private int[] toSquare(int col, int row) {
        return bottom == Colour.WHITE ? new int[] {col, 7 - row} : new int[] {7 - col, row};
    }

    private int[] toScreen(int file, int rank) {
        return bottom == Colour.WHITE ? new int[] {file, 7 - rank} : new int[] {7 - file, rank};
    }

    private void clicked(int x, int y) {
        if (!interactive || waiting || myColour == null || board.sideToMove() != myColour) {
            return;
        }
        int c = cell();
        int col = (x - originX()) / c;
        int row = (y - originY()) / c;
        if (x < originX() || y < originY() || col > 7 || row > 7) {
            return;
        }
        int[] square = toSquare(col, row);
        PieceOnSquare piece = board.pieceAt(square[0], square[1]);
        if (selected != null && isTarget(square)) {
            Character promotion = null;
            if (board.isPromotion(selected[0], selected[1], square[0], square[1])) {
                promotion = askPromotion();
                if (promotion == null) {
                    return;
                }
            }
            String uci = LocalBoard.uci(selected[0], selected[1], square[0], square[1], promotion);
            pendingFrom = selected;
            pendingTo = square;
            clearSelection();
            onMove.accept(uci); // the panel locks the board (setWaiting) while the server decides
            if (!waiting) {
                pendingFrom = null;
                pendingTo = null;
            }
            return;
        }
        if (piece != null && piece.colour() == myColour) {
            selected = square;
            targets = board.targetsFrom(square[0], square[1]);
        } else {
            selected = null;
            targets = new ArrayList<>();
        }
        repaint();
    }

    private boolean isTarget(int[] square) {
        return targets.stream().anyMatch(t -> t[0] == square[0] && t[1] == square[1]);
    }

    private Character askPromotion() {
        return Dialogs.choosePromotion(this, myColour);
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = Widgets.smooth(g0);
        int c = cell();
        int ox = originX();
        int oy = originY();
        int f = frame();
        g.setColor(Theme.BOARD_FRAME); // wooden frame
        g.fillRoundRect(ox - f, oy - f, c * 8 + 2 * f, c * 8 + 2 * f, 14, 14);
        g.setColor(new Color(0x111214));
        g.setStroke(new BasicStroke(2f));
        g.drawRect(ox - 1, oy - 1, c * 8 + 1, c * 8 + 1);
        g.clip(new java.awt.geom.RoundRectangle2D.Float(ox, oy, c * 8, c * 8, 14, 14));
        int[] check = board.checkedKing();
        Font coordFont = Theme.font(Font.BOLD, Math.max(10f, c * 0.17f));
        for (int row = 0; row < 8; row++) {
            for (int col = 0; col < 8; col++) {
                int[] sq = toSquare(col, row);
                int x = ox + col * c;
                int y = oy + row * c;
                boolean light = (sq[0] + sq[1]) % 2 == 1;
                g.setColor(light ? Theme.LIGHT_SQUARE : Theme.DARK_SQUARE);
                g.fillRect(x, y, c, c);
                if (same(sq, lastFrom) || same(sq, lastTo) || same(sq, selected)) {
                    g.setColor(Theme.HIGHLIGHT);
                    g.fillRect(x, y, c, c);
                }
                if (waiting && (same(sq, pendingFrom) || same(sq, pendingTo))) {
                    g.setColor(new Color(76, 142, 217, 120));
                    g.fillRect(x, y, c, c);
                }
                if (same(sq, rejectedFrom) || same(sq, rejectedTo)) {
                    g.setColor(new Color(224, 40, 40, 140));
                    g.fillRect(x, y, c, c);
                }
                if (same(sq, check)) {
                    java.awt.RadialGradientPaint glow = new java.awt.RadialGradientPaint(
                            x + c / 2f, y + c / 2f, c * 0.62f, new float[] {0f, 0.55f, 1f},
                            new Color[] {Theme.CHECK, new Color(255, 59, 48, 150), new Color(255, 59, 48, 0)});
                    g.setPaint(glow);
                    g.fillRect(x, y, c, c);
                }
                g.setFont(coordFont);
                g.setColor(light ? Theme.DARK_SQUARE : Theme.LIGHT_SQUARE);
                if (col == 0) {
                    g.drawString(String.valueOf((char) ('1' + sq[1])), x + 4, y + coordFont.getSize() + 2);
                }
                if (row == 7) {
                    String file = String.valueOf((char) ('a' + sq[0]));
                    g.drawString(file, x + c - g.getFontMetrics().stringWidth(file) - 4, y + c - 4);
                }
                PieceOnSquare piece = board.pieceAt(sq[0], sq[1]);
                if (piece != null) {
                    java.awt.Composite normal = g.getComposite();
                    if (waiting && same(sq, pendingFrom)) { // the piece is on its way: half visible at both ends
                        g.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, 0.45f));
                    }
                    drawPiece(g, piece, x, y, c);
                    g.setComposite(normal);
                }
                if (waiting && same(sq, pendingTo) && pendingFrom != null) {
                    PieceOnSquare moving = board.pieceAt(pendingFrom[0], pendingFrom[1]);
                    if (moving != null) {
                        java.awt.Composite normal = g.getComposite();
                        g.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, 0.55f));
                        drawPiece(g, moving, x, y, c);
                        g.setComposite(normal);
                    }
                }
                if (isTarget(sq)) {
                    g.setColor(Theme.MOVE_DOT);
                    if (piece == null) {
                        int d = Math.round(c * 0.32f);
                        g.fillOval(x + (c - d) / 2, y + (c - d) / 2, d, d);
                    } else {
                        float t = c * 0.09f;
                        g.setStroke(new BasicStroke(t));
                        g.drawOval(Math.round(x + t / 2), Math.round(y + t / 2), Math.round(c - t), Math.round(c - t));
                    }
                }
            }
        }
        if (myTurn && interactive) { // my turn: the frame lights up
            g.setClip(null);
            g.setColor(Theme.LIME);
            g.setStroke(new BasicStroke(Math.max(2f, f * 0.4f)));
            g.drawRoundRect(ox - f / 2, oy - f / 2, c * 8 + f, c * 8 + f, 10, 10);
        }
        g.dispose();
    }

    /** Solid chess symbols with a soft shadow, filled white or near-black with an outline. */
    private void drawPiece(Graphics2D g, PieceOnSquare piece, int x, int y, int c) {
        int inset = Math.round(c * 0.02f); // the pictures fill almost the whole square
        if (Icons.drawPiece(g, piece.colour() == Colour.WHITE, piece.letter(), x + inset, y + inset, c - 2 * inset)) {
            return;
        }
        String glyph = switch (piece.letter()) {
            case 'K' -> "\u265A";
            case 'Q' -> "\u265B";
            case 'R' -> "\u265C";
            case 'B' -> "\u265D";
            case 'N' -> "\u265E";
            default -> "\u265F";
        };
        Font font = pieceFont(c);
        GlyphVector vector = font.createGlyphVector(g.getFontRenderContext(), glyph);
        java.awt.geom.Rectangle2D bounds = vector.getVisualBounds();
        double gx = x + (c - bounds.getWidth()) / 2 - bounds.getX();
        double gy = y + (c - bounds.getHeight()) / 2 - bounds.getY() + c * 0.01;
        Shape shadow = vector.getOutline((float) gx + c * 0.025f, (float) gy + c * 0.04f);
        g.setColor(new Color(0, 0, 0, 55));
        g.fill(shadow);
        Shape shape = vector.getOutline((float) gx, (float) gy);
        boolean white = piece.colour() == Colour.WHITE;
        g.setColor(white ? new Color(0xF9F9F9) : new Color(0x3A3734));
        g.fill(shape);
        g.setStroke(new BasicStroke(Math.max(1.2f, c / 34f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(white ? new Color(0x3A3734) : new Color(0x111111));
        g.draw(shape);
    }

    private Font pieceFont(int c) {
        for (String name : new String[] {"Segoe UI Symbol", "DejaVu Sans", "Arial Unicode MS", Font.DIALOG}) {
            Font font = new Font(name, Font.PLAIN, (int) (c * 0.78));
            if (font.canDisplay('♚')) {
                return font;
            }
        }
        return new Font(Font.DIALOG, Font.PLAIN, (int) (c * 0.78));
    }

    private static boolean same(int[] a, int[] b) {
        return a != null && b != null && a[0] == b[0] && a[1] == b[1];
    }
}
