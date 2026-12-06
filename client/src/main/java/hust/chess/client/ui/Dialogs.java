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

        JPanel content = new JPanel(new BorderLayout(0, 16));
        content.setBackground(Theme.SURFACE);
        content.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.BORDER, 1), BorderFactory.createEmptyBorder(20, 24, 18, 24)));
        JLabel heading = Widgets.label(title, Font.BOLD, 18, Theme.TEXT);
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
        JLabel label = Widgets.label("<html><div style='width:320px'>" + html + "</div></html>", Font.PLAIN, 15,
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
        String[] glyphs = colour == Colour.WHITE
                ? new String[] {"♕", "♖", "♗", "♘"}
                : new String[] {"♛", "♜", "♝", "♞"};
        String[] names = {"Hậu", "Xe", "Tượng", "Mã"};
        char[] letters = {'q', 'r', 'b', 'n'};
        JPanel grid = Widgets.clear(new GridLayout(1, 4, 10, 0));
        JDialog[] holder = new JDialog[1];
        for (int i = 0; i < 4; i++) {
            int index = i;
            FlatButton b = new FlatButton(glyphs[i], Kind.SECONDARY, 34f);
            b.setFont(Theme.symbols(40f));
            b.setToolTipText(names[i]);
            b.setPreferredSize(new Dimension(78, 84));
            b.addActionListener(e -> {
                choice[0] = letters[index];
                holder[0].dispose();
            });
            grid.add(b);
        }
        FlatButton cancel = Widgets.button("Hủy", Kind.GHOST);
        holder[0] = create(owner, "Phong cấp thành", grid, cancel);
        cancel.addActionListener(e -> holder[0].dispose());
        holder[0].setVisible(true);
        return choice[0];
    }
}
