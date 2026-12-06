package hust.chess.client.ui;

import hust.chess.client.ui.Widgets.FlatButton;
import hust.chess.client.ui.Widgets.Kind;
import hust.chess.common.protocol.Values.Colour;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Point;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

/** Dialogs in the dark theme, used instead of JOptionPane (whose look does not fit the window). */
final class Dialogs {

    private Dialogs() {
    }

    /** A frameless dialog: title, body, buttons on the right. Drag it by the title. Escape closes it. */
    static JDialog create(Component owner, String title, JComponent body, JComponent... buttons) {
        Window window = owner == null ? null : SwingUtilities.getWindowAncestor(owner);
        if (owner instanceof Window w) {
            window = w;
        }
        JDialog dialog = new JDialog(window, title, java.awt.Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setUndecorated(true);

        JPanel content = new JPanel(new BorderLayout(0, 18));
        content.setBackground(Theme.BACKGROUND);
        content.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.SURFACE_2, 2), BorderFactory.createEmptyBorder(22, 26, 20, 26)));
        JLabel heading = Widgets.title(title, 22);
        content.add(heading, BorderLayout.NORTH);
        content.add(body, BorderLayout.CENTER);
        if (buttons.length > 0) {
            JPanel row = Widgets.clear(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            for (JComponent b : buttons) {
                row.add(b);
            }
            content.add(row, BorderLayout.SOUTH);
        }
        dialog.setContentPane(content);

        Point[] start = new Point[1];
        heading.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                start[0] = e.getPoint();
            }
        });
        heading.addMouseMotionListener(new MouseAdapter() {
            @Override
            public void mouseDragged(MouseEvent e) {
                Point p = dialog.getLocation();
                dialog.setLocation(p.x + e.getX() - start[0].x, p.y + e.getY() - start[0].y);
            }
        });
        content.registerKeyboardAction(e -> dialog.dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.pack();
        dialog.setLocationRelativeTo(window);
        return dialog;
    }

    static JLabel text(String html) {
        JLabel label = Widgets.label("<html><div style='width:320px'>" + html + "</div></html>", Font.PLAIN, 17,
                Theme.TEXT_2);
        return label;
    }

    static void info(Component owner, String title, String message) {
        FlatButton ok = Widgets.button("OK", Kind.PRIMARY);
        JDialog d = create(owner, title, text(message), ok);
        ok.addActionListener(e -> d.dispose());
        d.getRootPane().setDefaultButton(ok);
        d.setVisible(true);
    }

    /** @return true if the player chose {@code yes} */
    static boolean confirm(Component owner, String title, String message, String yes, String no, boolean danger) {
        boolean[] answer = {false};
        FlatButton cancel = Widgets.button(no, Kind.SECONDARY);
        FlatButton ok = Widgets.button(yes, danger ? Kind.DANGER : Kind.PRIMARY);
        JDialog d = create(owner, title, text(message), cancel, ok);
        cancel.addActionListener(e -> d.dispose());
        ok.addActionListener(e -> {
            answer[0] = true;
            d.dispose();
        });
        d.setVisible(true);
        return answer[0];
    }

    /** Promotion: four big piece buttons. @return q, r, b, n, or null if closed */
    static Character choosePromotion(Component owner, Colour colour) {
        Character[] choice = {null};
        String[] names = {"Hậu", "Xe", "Tượng", "Mã"};
        char[] letters = {'q', 'r', 'b', 'n'};
        JPanel grid = Widgets.clear(new GridLayout(1, 4, 10, 0));
        JDialog[] holder = new JDialog[1];
        for (int i = 0; i < 4; i++) {
            int index = i;
            char letter = Character.toUpperCase(letters[i]);
            boolean white = colour == Colour.WHITE;
            JComponent b = new JComponent() { // the piece picture on a light square
                @Override
                protected void paintComponent(java.awt.Graphics g) {
                    java.awt.Graphics2D g2 = Widgets.smooth(g);
                    boolean hot = getMousePosition() != null;
                    g2.setColor(hot ? Theme.GOLD : Theme.LIGHT_SQUARE);
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
                    Icons.drawPiece(g2, white, letter, 6, 6, getWidth() - 12);
                    g2.dispose();
                }
            };
            b.setToolTipText(names[i]);
            b.setPreferredSize(new Dimension(84, 84));
            b.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            b.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    choice[0] = letters[index];
                    holder[0].dispose();
                }

                @Override
                public void mouseEntered(MouseEvent e) {
                    b.repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    b.repaint();
                }
            });
            grid.add(b);
        }
        FlatButton cancel = Widgets.button("Hủy", Kind.GHOST);
        holder[0] = create(owner, "Phong thành", grid, cancel);
        cancel.addActionListener(e -> holder[0].dispose());
        holder[0].setVisible(true);
        return choice[0];
    }

    /**
     * F2: the end of the game, big: an icon, "CHIẾN THẮNG" / "THẤT BẠI" / "HÒA" in upper case, the reason and the
     * Elo change; "Xem bàn" closes it (the board stays on the screen), "Về sảnh" goes back to the lobby.
     */
    static void result(Component owner, Icons.Glyph glyph, String title, java.awt.Color tone, String reason,
                       String rating, java.awt.Color ratingTone, Runnable toLobby) {
        JPanel body = Widgets.clear(new java.awt.GridBagLayout());
        java.awt.GridBagConstraints c = new java.awt.GridBagConstraints();
        c.gridx = 0;
        c.insets = new java.awt.Insets(0, 0, 4, 0);
        JLabel icon = new JLabel(Icons.of(glyph, 64, tone));
        body.add(icon, c);
        JLabel big = Widgets.title(title, 40);
        big.setForeground(tone);
        body.add(big, c);
        body.add(Widgets.label(Texts.capitalize(reason), Font.BOLD, 20, Theme.TEXT_2), c);
        c.insets = new java.awt.Insets(10, 0, 6, 0);
        body.add(Widgets.label(rating, Font.BOLD, 24, ratingTone), c);
        body.setBorder(BorderFactory.createEmptyBorder(6, 40, 6, 40));
        FlatButton look = Widgets.button("Xem bàn", Kind.SECONDARY);
        look.setGlyph(Icons.Glyph.EYE, 18);
        FlatButton lobby = Widgets.button("Về sảnh", Kind.PRIMARY);
        lobby.setGlyph(Icons.Glyph.HOME, 18);
        JDialog d = create(owner, "Kết thúc ván", body, look, lobby);
        look.addActionListener(e -> d.dispose());
        lobby.addActionListener(e -> {
            d.dispose();
            toLobby.run();
        });
        d.setVisible(true);
    }
}
