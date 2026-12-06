package hust.chess.client.ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JLayeredPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JRootPane;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.Timer;
import javax.swing.border.AbstractBorder;
import javax.swing.text.JTextComponent;

/** Small custom-painted components shared by the screens: buttons, cards, avatars, inputs, toasts. */
final class Widgets {

    private Widgets() {
    }

    static Graphics2D smooth(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        return g2;
    }

    static JLabel label(String text, int style, float size, Color colour) {
        JLabel label = new JLabel(text);
        label.setFont(Theme.font(style, size));
        label.setForeground(colour);
        return label;
    }

    // ------------------------------------------------------------------ buttons

    /** Kinds of button: green main action, grey normal action, red dangerous action, text-only link. */
    enum Kind { PRIMARY, SECONDARY, DANGER, GHOST }

    /** Rounded button with a darker bottom edge (the "3D" look of chess.com), hover and pressed states. */
    static final class FlatButton extends JButton {
        private final Kind kind;
        private boolean hover;
        private float fontSize;

        FlatButton(String text, Kind kind, float fontSize) {
            super(text);
            this.kind = kind;
            this.fontSize = fontSize;
            setFont(Theme.font(Font.BOLD, fontSize));
            setForeground(Theme.TEXT);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(BorderFactory.createEmptyBorder(10, 18, 12, 18));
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
        public Dimension getPreferredSize() {
            Dimension d = super.getPreferredSize();
            return new Dimension(d.width, Math.max(d.height, Math.round(fontSize * 2.6f)));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = smooth(g);
            int w = getWidth();
            int h = getHeight();
            boolean pressed = getModel().isPressed();
            boolean enabled = isEnabled();
            Color face;
            Color edge;
            switch (kind) {
                case PRIMARY -> {
                    face = hover ? Theme.GREEN_HOVER : Theme.GREEN;
                    edge = Theme.GREEN_DARK;
                }
                case DANGER -> {
                    face = hover ? new Color(0xD94A47) : Theme.RED_SOFT;
                    edge = new Color(0x8C2220);
                }
                case GHOST -> {
                    face = hover ? Theme.SURFACE_HOVER : new Color(0, 0, 0, 0);
                    edge = new Color(0, 0, 0, 0);
                }
                default -> {
                    face = hover ? Theme.SURFACE_HOVER : Theme.SURFACE_2;
                    edge = new Color(0x22201E);
                }
            }
            if (!enabled) {
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.4f));
            }
            int shift = pressed ? 2 : 0;
            int edgeHeight = kind == Kind.GHOST ? 0 : 3;
            g2.setColor(edge);
            g2.fillRoundRect(0, shift, w, h - shift, Theme.RADIUS, Theme.RADIUS);
            g2.setColor(face);
            g2.fillRoundRect(0, shift, w, h - edgeHeight - shift + (pressed ? edgeHeight : 0), Theme.RADIUS, Theme.RADIUS);
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            String text = getText();
            int textWidth = fm.stringWidth(text);
            if (textWidth > w - 12) { // too narrow: cut the text
                while (text.length() > 1 && fm.stringWidth(text + "…") > w - 12) {
                    text = text.substring(0, text.length() - 1);
                }
                text = text + "…";
                textWidth = fm.stringWidth(text);
            }
            int y = shift + (h - edgeHeight - fm.getHeight()) / 2 + fm.getAscent();
            g2.setColor(kind == Kind.GHOST ? Theme.TEXT_2 : getForeground());
            if (kind == Kind.GHOST && hover) {
                g2.setColor(Theme.TEXT);
            }
            g2.drawString(text, (w - textWidth) / 2, y);
            g2.dispose();
        }
    }

    static FlatButton button(String text, Kind kind) {
        return new FlatButton(text, kind, 14f);
    }

    static FlatButton bigButton(String text, Kind kind) {
        FlatButton b = new FlatButton(text, kind, 18f);
        b.setBorder(BorderFactory.createEmptyBorder(14, 22, 16, 22));
        return b;
    }

    // ------------------------------------------------------------------ panels

    /** Panel with a rounded background. */
    static class Card extends JPanel {
        private final Color background;
        private final int radius;

        Card(LayoutManager layout, Color background, int radius) {
            super(layout);
            this.background = background;
            this.radius = radius;
            setOpaque(false);
        }

        Card(LayoutManager layout) {
            this(layout, Theme.SURFACE, Theme.RADIUS);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = smooth(g);
            g2.setColor(background);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), radius, radius);
            g2.dispose();
        }
    }

    /** Transparent panel (lets the parent's background show). */
    static JPanel clear(LayoutManager layout) {
        JPanel p = new JPanel(layout);
        p.setOpaque(false);
        return p;
    }

    // ------------------------------------------------------------------ avatar

    /** Square with rounded corners and the player's first letter, coloured from the name. */
    static final class Avatar extends JComponent {
        private String name = "";
        private final int size;

        Avatar(int size) {
            this.size = size;
            setPreferredSize(new Dimension(size, size));
            setMinimumSize(new Dimension(size, size));
        }

        void setPlayerName(String newName) {
            this.name = newName == null ? "" : newName;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = smooth(g);
            g2.setColor(Theme.avatarColour(name));
            g2.fillRoundRect(0, 0, size, size, size / 3, size / 3);
            String letter = name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase();
            g2.setFont(Theme.font(Font.BOLD, size * 0.5f));
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(Color.WHITE);
            g2.drawString(letter, (size - fm.stringWidth(letter)) / 2, (size - fm.getHeight()) / 2 + fm.getAscent());
            g2.dispose();
        }
    }

    // ------------------------------------------------------------------ inputs

    /** Rounded border; green when the field has the focus, red while it holds a wrong value ({@link #setError}). */
    static final class RoundBorder extends AbstractBorder {
        private final JComponent owner;

        RoundBorder(JComponent owner) {
            this.owner = owner;
        }

        @Override
        public void paintBorder(Component c, Graphics g, int x, int y, int width, int height) {
            Graphics2D g2 = smooth(g);
            boolean error = Boolean.TRUE.equals(owner.getClientProperty("error"));
            g2.setColor(error ? new Color(0xFF6B6B) : owner.isFocusOwner() ? Theme.GREEN : Theme.BORDER);
            g2.setStroke(new BasicStroke(error || owner.isFocusOwner() ? 2f : 1f));
            g2.drawRoundRect(x + 1, y + 1, width - 3, height - 3, Theme.RADIUS, Theme.RADIUS);
            g2.dispose();
        }

        @Override
        public Insets getBorderInsets(Component c) {
            return new Insets(10, 12, 10, 12);
        }
    }

    /** Marks an input as holding a wrong value (red border) or clears the mark. */
    static void setError(JComponent field, boolean error) {
        field.putClientProperty("error", error);
        field.repaint();
    }

    private static void styleInput(JTextComponent field, String placeholder) {
        field.setFont(Theme.font(Font.PLAIN, 15));
        field.setBackground(Theme.INPUT);
        field.setForeground(Theme.TEXT);
        field.setCaretColor(Theme.TEXT);
        field.setBorder(new RoundBorder(field));
        field.putClientProperty("placeholder", placeholder);
        field.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) {
                field.repaint();
            }

            @Override
            public void focusLost(FocusEvent e) {
                field.repaint();
            }
        });
    }

    private static void paintPlaceholder(JTextComponent field, Graphics g) {
        Object placeholder = field.getClientProperty("placeholder");
        if (placeholder != null && field.getDocument().getLength() == 0) {
            Graphics2D g2 = smooth(g);
            g2.setColor(Theme.TEXT_3);
            g2.setFont(field.getFont());
            Insets in = field.getInsets();
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(placeholder.toString(), in.left, (field.getHeight() - fm.getHeight()) / 2 + fm.getAscent());
            g2.dispose();
        }
    }

    static JTextField textField(String placeholder, int columns) {
        JTextField field = new JTextField(columns) {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                paintPlaceholder(this, g);
            }
        };
        styleInput(field, placeholder);
        return field;
    }

    static JPasswordField passwordField(String placeholder, int columns) {
        JPasswordField field = new JPasswordField(columns) {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                paintPlaceholder(this, g);
            }
        };
        styleInput(field, placeholder);
        return field;
    }

    // ------------------------------------------------------------------ toast

    /**
     * Short message that fades out after a few seconds, in the free middle part of the top bar: between the logo
     * and the buttons on the right, so it never covers a control or the board.
     */
    static final class Toast extends JComponent {
        enum Type { INFO, SUCCESS, ERROR }

        private final JLabel text = new JLabel();
        private Type type = Type.INFO;
        private float alpha;
        private final Timer fade;
        private long shownAt;

        Toast() {
            setLayout(null);
            text.setFont(Theme.font(Font.PLAIN, 14));
            text.setForeground(Theme.TEXT);
            text.setHorizontalAlignment(SwingConstants.CENTER);
            add(text);
            setVisible(false);
            fade = new Timer(40, e -> step());
        }

        /** Shows the toast in the window's layered pane. */
        void show(JRootPane root, String message, Type newType) {
            JLayeredPane layers = root.getLayeredPane();
            if (getParent() != layers) {
                layers.add(this, JLayeredPane.POPUP_LAYER);
            }
            this.type = newType;
            FontMetrics fm = text.getFontMetrics(text.getFont());
            int left = 270;                          // after the logo and the app name
            int right = layers.getWidth() - 470;     // before Bảng xếp hạng / Đăng xuất / the player
            int room = Math.max(240, right - left);
            int w = Math.min(room, fm.stringWidth(message) + 64);
            boolean wrap = fm.stringWidth(message) + 64 > room;
            text.setText(wrap ? "<html><div style='text-align:center'>" + message + "</div></html>" : message);
            int h = 46;
            setBounds(left + (room - w) / 2, 6, w, h);
            text.setBounds(22, 0, w - 30, h - 4);
            shownAt = System.currentTimeMillis();
            alpha = 1f;
            setVisible(true);
            fade.restart();
            repaint();
        }

        private void step() {
            long age = System.currentTimeMillis() - shownAt;
            long stay = type == Type.ERROR ? 4500 : 3200;
            if (age > stay) {
                alpha -= 0.08f;
                if (alpha <= 0) {
                    alpha = 0;
                    fade.stop();
                    setVisible(false);
                }
                repaint();
            }
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = smooth(g);
            g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0, alpha)));
            g2.setColor(new Color(0, 0, 0, 90));
            g2.fillRoundRect(2, 4, getWidth() - 4, getHeight() - 4, 14, 14);
            g2.setColor(Theme.SURFACE_2);
            g2.fillRoundRect(0, 0, getWidth() - 2, getHeight() - 4, 14, 14);
            g2.setColor(switch (type) {
                case SUCCESS -> Theme.GREEN;
                case ERROR -> Theme.RED_SOFT;
                default -> Theme.BLUE;
            });
            g2.fillRoundRect(0, 0, 8, getHeight() - 4, 8, 8);
            g2.fillRect(4, 0, 6, getHeight() - 4);
            g2.dispose();
        }

        @Override
        protected void paintChildren(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0, alpha)));
            super.paintChildren(g2);
            g2.dispose();
        }
    }

    // ------------------------------------------------------------------ spinner

    /** Rotating arc shown while searching for a match. */
    static final class Spinner extends JComponent {
        private int angle;
        private final Timer timer = new Timer(30, e -> {
            angle = (angle + 12) % 360;
            repaint();
        });

        Spinner(int size) {
            setPreferredSize(new Dimension(size, size));
            setMinimumSize(new Dimension(size, size));
        }

        void start() {
            timer.start();
        }

        void stop() {
            timer.stop();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = smooth(g);
            int s = Math.min(getWidth(), getHeight()) - 6;
            int x = (getWidth() - s) / 2;
            int y = (getHeight() - s) / 2;
            g2.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.setColor(Theme.SURFACE_HOVER);
            g2.drawOval(x, y, s, s);
            g2.setColor(Theme.GREEN);
            g2.drawArc(x, y, s, s, -angle, 100);
            g2.dispose();
        }
    }
}
