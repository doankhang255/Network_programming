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

    /** Font with a little space between letters, for upper-case titles and buttons. */
    static Font tracked(Font font) {
        return font.deriveFont(java.util.Map.of(java.awt.font.TextAttribute.TRACKING, 0.005f));
    }

    /** Section title in upper case: "ĐANG ONLINE". */
    static JLabel title(String text, float size) {
        JLabel label = new JLabel(text);
        label.setFont(tracked(Theme.font(Font.BOLD, size)));
        label.setForeground(Theme.TEXT);
        return label;
    }

    static JLabel label(String text, int style, float size, Color colour) {
        JLabel label = new JLabel(text);
        label.setFont(Theme.font(style, size));
        label.setForeground(colour);
        return label;
    }

    // ------------------------------------------------------------------ buttons

    /** Kinds of button: green main action, gold special action, grey normal action, red dangerous, text-only. */
    enum Kind { PRIMARY, GOLD, BLACK, SECONDARY, DANGER, GHOST }

    /**
     * Chunky game button: rounded, a darker bottom edge that sinks when pressed, text in upper case, optional
     * icon ({@link #setGlyph}); a button with only an icon is square.
     */
    static final class FlatButton extends JButton {
        private final Kind kind;
        private boolean hover;
        private float fontSize;
        private Icons.Glyph glyph;
        private int glyphSize;

        /** Shows an icon before the text (or alone, when the text is empty). */
        FlatButton setGlyph(Icons.Glyph newGlyph, int size) {
            glyph = newGlyph;
            glyphSize = size;
            revalidate();
            repaint();
            return this;
        }

        FlatButton(String text, Kind kind, float fontSize) {
            super(text);
            this.kind = kind;
            this.fontSize = fontSize;
            setFont(tracked(Theme.font(Font.BOLD, fontSize)));
            setForeground(kind == Kind.GOLD || kind == Kind.PRIMARY ? Theme.INK : Theme.TEXT);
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

        private String shown() {
            return getText();
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(getFont());
            Insets in = getInsets();
            String text = shown();
            int textWidth = text == null || text.isEmpty() ? 0 : fm.stringWidth(text);
            int iconWidth = glyph == null ? 0 : glyphSize + (textWidth > 0 ? 10 : 0);
            int h = Math.max(Math.round(fontSize * 2.6f), glyph == null ? 0 : glyphSize + 16);
            int w = in.left + in.right + textWidth + iconWidth;
            if (textWidth == 0 && glyph != null) {
                w = Math.max(h + 4, glyphSize + 24); // icon only: about square
            }
            return new Dimension(w, h);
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
                case GOLD -> {
                    face = hover ? Color.WHITE : Theme.GOLD;
                    edge = Theme.GOLD_DARK;
                }
                case BLACK -> { // on a silver background
                    face = hover ? new Color(0x2A2E33) : new Color(0x111214);
                    edge = Color.BLACK;
                }
                case DANGER -> {
                    face = hover ? new Color(0xBE3E46) : Theme.RED_SOFT;
                    edge = Theme.RED_DARK;
                }
                case GHOST -> {
                    face = hover ? Theme.SURFACE_HOVER : new Color(0, 0, 0, 0);
                    edge = new Color(0, 0, 0, 0);
                }
                default -> {
                    face = hover ? Theme.SURFACE_HOVER : Theme.SURFACE_2;
                    edge = Theme.EDGE;
                }
            }
            if (!enabled) {
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.4f));
            }
            int shift = pressed ? 2 : 0;
            int edgeHeight = kind == Kind.GHOST ? 0 : 1;
            g2.setColor(edge);
            g2.fillRoundRect(0, shift, w, h - shift, Theme.RADIUS, Theme.RADIUS);
            g2.setColor(face);
            g2.fillRoundRect(0, shift, w, h - edgeHeight - shift + (pressed ? edgeHeight : 0), Theme.RADIUS, Theme.RADIUS);
            if (isFocusOwner() && enabled) {
                g2.setColor(kind == Kind.PRIMARY ? Theme.INK : Theme.TEXT_2);
                g2.drawRoundRect(3, 3, w - 7, h - 7, 12, 12);
            }
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            String text = shown() == null ? "" : shown();
            int iconSpace = glyph == null ? 0 : glyphSize + (text.isEmpty() ? 0 : 10);
            int textWidth = text.isEmpty() ? 0 : fm.stringWidth(text);
            if (textWidth + iconSpace > w - 12 && !text.isEmpty()) { // too narrow: cut the text
                while (text.length() > 1 && fm.stringWidth(text + "…") + iconSpace > w - 12) {
                    text = text.substring(0, text.length() - 1);
                }
                text = text + "…";
                textWidth = fm.stringWidth(text);
            }
            Color ink = kind == Kind.GHOST ? (hover ? Theme.TEXT : Theme.TEXT_2) : getForeground();
            int left = (w - textWidth - iconSpace) / 2;
            int faceHeight = h - edgeHeight;
            if (glyph != null) {
                Icons.paint(g2, glyph, left, shift + (faceHeight - glyphSize) / 2f, glyphSize, ink);
            }
            int y = shift + (faceHeight - fm.getHeight()) / 2 + fm.getAscent();
            g2.setColor(ink);
            g2.drawString(text, left + iconSpace, y);
            g2.dispose();
        }
    }

    static FlatButton button(String text, Kind kind) {
        return new FlatButton(text, kind, 14f);
    }

    static FlatButton bigButton(String text, Kind kind) {
        FlatButton b = new FlatButton(text, kind, 17f);
        b.setBorder(BorderFactory.createEmptyBorder(14, 24, 18, 24));
        return b;
    }

    /** Square button with only an icon; the tooltip says what it does. */
    static FlatButton iconButton(Icons.Glyph glyph, Kind kind, String tooltip, int size) {
        FlatButton b = new FlatButton("", kind, 15f);
        b.setGlyph(glyph, size);
        b.setToolTipText(tooltip);
        b.setBorder(BorderFactory.createEmptyBorder(8, 10, 12, 10));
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

    /** Circle with the player's first letter, coloured from the name; an optional coloured ring (the status). */
    static final class Avatar extends JComponent {
        private String name = "";
        private final int size;
        private Color ring;

        void setRing(Color colour) {
            ring = colour;
            repaint();
        }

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
            int inset = ring == null ? 0 : Math.max(3, size / 14);
            if (ring != null) {
                g2.setColor(ring);
                g2.fillOval(0, 0, size, size);
            }
            g2.setColor(Theme.avatarColour(name));
            g2.fillOval(inset, inset, size - 2 * inset, size - 2 * inset);
            String letter = name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase();
            g2.setFont(Theme.font(Font.BOLD, size * 0.46f));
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
            g2.setColor(error ? Theme.RED : owner.isFocusOwner() ? Theme.GOLD : Theme.BORDER);
            g2.setStroke(new BasicStroke(2f));
            g2.drawRoundRect(x + 1, y + 1, width - 3, height - 3, Theme.RADIUS + 2, Theme.RADIUS + 2);
            Object glyph = owner.getClientProperty("glyph");
            if (glyph instanceof Icons.Glyph icon) {
                Icons.paint(g2, icon, x + 14, y + (height - 20) / 2f, 20, owner.isFocusOwner() ? Theme.GOLD : Theme.TEXT_3);
            }
            g2.dispose();
        }

        @Override
        public Insets getBorderInsets(Component c) {
            boolean icon = owner.getClientProperty("glyph") != null;
            return new Insets(13, icon ? 44 : 14, 13, 14);
        }
    }

    /** Marks an input as holding a wrong value (red border) or clears the mark. */
    static void setError(JComponent field, boolean error) {
        field.putClientProperty("error", error);
        field.repaint();
    }

    private static void styleInput(JTextComponent field, String placeholder) {
        field.setFont(Theme.font(Font.PLAIN, 17));
        field.setBackground(Theme.INPUT);
        field.setOpaque(false);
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

    /** Rounded dark background (the field itself is not opaque, so its square corners do not show). */
    private static void paintFieldBackground(JTextComponent field, Graphics g) {
        Graphics2D g2 = smooth(g);
        g2.setColor(Theme.INPUT);
        g2.fillRoundRect(1, 1, field.getWidth() - 2, field.getHeight() - 2, Theme.RADIUS + 2, Theme.RADIUS + 2);
        g2.dispose();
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

    /** Puts an icon at the left of an input (the user / lock signs of the login form). */
    static <T extends JTextComponent> T withGlyph(T field, Icons.Glyph glyph) {
        field.putClientProperty("glyph", glyph);
        field.revalidate();
        return field;
    }

    static JTextField textField(String placeholder, int columns) {
        JTextField field = new JTextField(columns) {
            @Override
            protected void paintComponent(Graphics g) {
                paintFieldBackground(this, g);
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
                paintFieldBackground(this, g);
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
            text.setFont(Theme.font(Font.BOLD, 15));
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
            int right = layers.getWidth() - 360;     // before the leaderboard / logout buttons and the player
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
                case SUCCESS -> Theme.LIME;
                case ERROR -> Theme.RED;
                default -> Theme.GOLD;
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
            g2.setStroke(new BasicStroke(6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.setColor(Theme.SURFACE_HOVER);
            g2.drawOval(x, y, s, s);
            g2.setColor(Theme.GOLD);
            g2.drawArc(x, y, s, s, -angle, 100);
            g2.dispose();
        }
    }
}
