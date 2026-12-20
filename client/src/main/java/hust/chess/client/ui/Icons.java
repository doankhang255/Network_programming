package hust.chess.client.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.swing.Icon;

/**
 * Line icons drawn with Java2D on a 24 × 24 grid (stroke 2, round ends), so buttons can show a picture instead of
 * a sentence; and the chess piece pictures (the "cburnett" set, see resources/pieces/NOTICE.txt).
 */
final class Icons {

    enum Glyph { SWORDS, USER_PLUS, USER, LOCK, FLAG, CLOSE, CHECK, BOLT, TROPHY, PODIUM, LOGOUT, HEART, CROWN, HOME,
        EYE, PLUS, LOG, BELL, PEOPLE, FIRST, PREV, NEXT, LAST }

    private Icons() {
    }

    /** An icon of {@code size} pixels in {@code colour}. */
    static Icon of(Glyph glyph, int size, Color colour) {
        return new Icon() {
            @Override
            public void paintIcon(Component c, Graphics g, int x, int y) {
                paint((Graphics2D) g, glyph, x, y, size, colour);
            }

            @Override
            public int getIconWidth() {
                return size;
            }

            @Override
            public int getIconHeight() {
                return size;
            }
        };
    }

    static void paint(Graphics2D g, Glyph glyph, float x, float y, float size, Color colour) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g2.translate(x, y);
        g2.scale(size / 24.0, size / 24.0);
        g2.setColor(colour);
        g2.setStroke(new BasicStroke(2.1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        switch (glyph) {
            case LOG -> {
                g2.drawLine(4, 6, 10, 12);
                g2.drawLine(10, 12, 4, 18);
                g2.drawLine(13, 18, 21, 18);
            }
            case BELL -> {
                Path2D bell = new Path2D.Float();
                bell.moveTo(3, 17);
                bell.curveTo(7, 12, 2, 4, 12, 3);
                bell.curveTo(22, 4, 17, 12, 21, 17);
                bell.closePath();
                g2.draw(bell);
                g2.drawArc(10, 18, 4, 3, 180, 180);
            }
            case PEOPLE -> {
                g2.drawOval(5, 4, 7, 7);
                g2.drawArc(2, 14, 13, 11, 0, 180);
                g2.drawArc(11, 4, 7, 7, -70, 140);
                g2.drawArc(10, 14, 12, 11, 0, 65);
            }
            case FIRST, PREV, NEXT, LAST -> {
                if (glyph == Glyph.NEXT || glyph == Glyph.LAST) {
                    g2.translate(24, 0);
                    g2.scale(-1, 1);
                }
                g2.drawLine(16, 6, 10, 12);
                g2.drawLine(10, 12, 16, 18);
                if (glyph == Glyph.FIRST || glyph == Glyph.LAST) {
                    g2.drawLine(5, 5, 5, 19);
                }
            }
            case SWORDS -> { // two crossed swords: blade, cross guard, grip, pommel
                g2.draw(new Line2D.Float(19.5f, 4.5f, 8.5f, 15.5f));
                g2.draw(new Line2D.Float(6, 13, 11, 18));
                g2.draw(new Line2D.Float(8.5f, 15.5f, 5, 19));
                g2.fill(new Ellipse2D.Float(3, 18, 3.4f, 3.4f));
                g2.draw(new Line2D.Float(4.5f, 4.5f, 15.5f, 15.5f));
                g2.draw(new Line2D.Float(13, 18, 18, 13));
                g2.draw(new Line2D.Float(15.5f, 15.5f, 19, 19));
                g2.fill(new Ellipse2D.Float(17.6f, 18, 3.4f, 3.4f));
            }
            case USER -> {
                g2.draw(new Ellipse2D.Float(8, 3.5f, 8, 8));
                g2.draw(body(6, 18));
            }
            case USER_PLUS -> {
                g2.draw(new Ellipse2D.Float(5, 3.5f, 8, 8));
                g2.draw(body(3, 15));
                g2.draw(new Line2D.Float(16, 11, 22, 11));
                g2.draw(new Line2D.Float(19, 8, 19, 14));
            }
            case LOCK -> {
                g2.draw(new RoundRectangle2D.Float(5, 11, 14, 10, 4, 4));
                g2.draw(new Arc2D.Float(8, 3, 8, 8, 0, 180, Arc2D.OPEN));
                g2.draw(new Line2D.Float(8, 7, 8, 11));
                g2.draw(new Line2D.Float(16, 7, 16, 11));
            }
            case FLAG -> {
                Path2D p = new Path2D.Float();
                p.moveTo(5, 5);
                p.curveTo(7, 3, 10, 3, 12, 5);
                p.curveTo(14, 7, 17, 7, 19, 5);
                p.lineTo(19, 14);
                p.curveTo(17, 16, 14, 16, 12, 14);
                p.curveTo(10, 12, 7, 12, 5, 14);
                p.closePath();
                g2.draw(p);
                g2.draw(new Line2D.Float(5, 5, 5, 21));
            }
            case CLOSE -> {
                g2.draw(new Line2D.Float(6, 6, 18, 18));
                g2.draw(new Line2D.Float(18, 6, 6, 18));
            }
            case PLUS -> {
                g2.draw(new Line2D.Float(12, 5, 12, 19));
                g2.draw(new Line2D.Float(5, 12, 19, 12));
            }
            case CHECK -> {
                Path2D p = new Path2D.Float();
                p.moveTo(5, 12);
                p.lineTo(10, 17);
                p.lineTo(19, 7);
                g2.draw(p);
            }
            case BOLT -> {
                Path2D p = new Path2D.Float();
                p.moveTo(13, 3);
                p.lineTo(13, 10);
                p.lineTo(19, 10);
                p.lineTo(11, 21);
                p.lineTo(11, 14);
                p.lineTo(5, 14);
                p.closePath();
                g2.draw(p);
            }
            case TROPHY -> {
                Path2D cup = new Path2D.Float();
                cup.moveTo(7.5, 4);
                cup.lineTo(16.5, 4);
                cup.lineTo(16.5, 10);
                cup.curveTo(16.5, 13, 14.5, 15, 12, 15);
                cup.curveTo(9.5, 15, 7.5, 13, 7.5, 10);
                cup.closePath();
                g2.draw(cup);
                Path2D handles = new Path2D.Float();
                handles.moveTo(7.5, 6);
                handles.lineTo(4.5, 6);
                handles.curveTo(4.5, 9, 5.5, 10.5, 7.8, 11);
                handles.moveTo(16.5, 6);
                handles.lineTo(19.5, 6);
                handles.curveTo(19.5, 9, 18.5, 10.5, 16.2, 11);
                g2.draw(handles);
                g2.draw(new Line2D.Float(12, 15, 12, 19));
                g2.draw(new Line2D.Float(8, 20, 16, 20));
            }
            case PODIUM -> {
                g2.draw(new RoundRectangle2D.Float(3.5f, 13, 5.5f, 7.5f, 1.5f, 1.5f));
                g2.draw(new RoundRectangle2D.Float(9.25f, 7, 5.5f, 13.5f, 1.5f, 1.5f));
                g2.draw(new RoundRectangle2D.Float(15, 10.5f, 5.5f, 10, 1.5f, 1.5f));
            }
            case LOGOUT -> {
                Path2D door = new Path2D.Float();
                door.moveTo(14, 8);
                door.lineTo(14, 6);
                door.quadTo(14, 4, 12, 4);
                door.lineTo(5, 4);
                door.quadTo(3, 4, 3, 6);
                door.lineTo(3, 18);
                door.quadTo(3, 20, 5, 20);
                door.lineTo(12, 20);
                door.quadTo(14, 20, 14, 18);
                door.lineTo(14, 16);
                g2.draw(door);
                g2.draw(new Line2D.Float(9, 12, 21, 12));
                Path2D arrow = new Path2D.Float();
                arrow.moveTo(18, 9);
                arrow.lineTo(21, 12);
                arrow.lineTo(18, 15);
                g2.draw(arrow);
            }
            case HEART -> {
                Path2D p = new Path2D.Float();
                p.moveTo(12, 20);
                p.lineTo(4.6, 12.6);
                p.curveTo(2, 10, 2.6, 5.4, 6.5, 5);
                p.curveTo(9, 4.7, 11, 6, 12, 7.5);
                p.curveTo(13, 6, 15, 4.7, 17.5, 5);
                p.curveTo(21.4, 5.4, 22, 10, 19.4, 12.6);
                p.closePath();
                g2.fill(p);
            }
            case CROWN -> {
                Path2D p = new Path2D.Float();
                p.moveTo(12, 6);
                p.lineTo(16, 12);
                p.lineTo(21, 8);
                p.lineTo(19, 18);
                p.lineTo(5, 18);
                p.lineTo(3, 8);
                p.lineTo(8, 12);
                p.closePath();
                g2.draw(p);
            }
            case HOME -> {
                Path2D roof = new Path2D.Float();
                roof.moveTo(3, 12);
                roof.lineTo(12, 3);
                roof.lineTo(21, 12);
                g2.draw(roof);
                Path2D walls = new Path2D.Float();
                walls.moveTo(5.5, 10);
                walls.lineTo(5.5, 19);
                walls.quadTo(5.5, 21, 7.5, 21);
                walls.lineTo(16.5, 21);
                walls.quadTo(18.5, 21, 18.5, 19);
                walls.lineTo(18.5, 10);
                g2.draw(walls);
            }
            case EYE -> {
                Path2D p = new Path2D.Float();
                p.moveTo(2.5, 12);
                p.quadTo(12, 2.5, 21.5, 12);
                p.quadTo(12, 21.5, 2.5, 12);
                p.closePath();
                g2.draw(p);
                g2.draw(new Ellipse2D.Float(9, 9, 6, 6));
            }
            default -> {
            }
        }
        g2.dispose();
    }

    private static Path2D body(float left, float right) {
        Path2D p = new Path2D.Float();
        p.moveTo(left, 21);
        p.lineTo(left, 19);
        p.quadTo(left, 15, left + 4, 15);
        p.lineTo(right - 4, 15);
        p.quadTo(right, 15, right, 19);
        p.lineTo(right, 21);
        return p;
    }

    // ------------------------------------------------------------------ pieces

    private static final Map<Character, BufferedImage> WHITE = new java.util.HashMap<>();
    private static final Map<Character, BufferedImage> BLACK = new java.util.HashMap<>();

    /**
     * Picture of a piece, e.g. {@code piece(true, 'N')} for the white knight, or null if it cannot be loaded
     * (the board then falls back to the font symbols).
     */
    static BufferedImage piece(boolean white, char letter) {
        Map<Character, BufferedImage> cache = white ? WHITE : BLACK;
        char key = Character.toUpperCase(letter);
        if (!cache.containsKey(key)) {
            String name = "/pieces/" + (white ? "w" : "b") + key + ".png";
            BufferedImage image = null;
            try (InputStream in = Icons.class.getResourceAsStream(name)) {
                if (in != null) {
                    image = ImageIO.read(in);
                }
            } catch (IOException ignored) {
                // fall back to the font
            }
            cache.put(key, image);
        }
        return cache.get(key);
    }

    /** Draws a piece picture into a square of {@code size} pixels at (x, y), with smooth scaling. */
    static boolean drawPiece(Graphics2D g, boolean white, char letter, int x, int y, int size) {
        BufferedImage image = piece(white, letter);
        if (image == null) {
            return false;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g2.drawImage(scaled(image, size), x, y, null);
        g2.dispose();
        return true;
    }

    private static final Map<BufferedImage, Map<Integer, Image>> SCALED = new java.util.HashMap<>();

    /** Scaled copies are kept per size: scaling a 256 px picture on every repaint would be slow. */
    private static Image scaled(BufferedImage image, int size) {
        return SCALED.computeIfAbsent(image, k -> new java.util.HashMap<>()).computeIfAbsent(size, s -> {
            BufferedImage out = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = out.createGraphics();
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Image step = image;
            int w = image.getWidth();
            while (w / 2 >= s) { // halve step by step for a sharp result
                w /= 2;
                BufferedImage half = new BufferedImage(w, w, BufferedImage.TYPE_INT_ARGB);
                Graphics2D h = half.createGraphics();
                h.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                h.drawImage(step, 0, 0, w, w, null);
                h.dispose();
                step = half;
            }
            g2.drawImage(step, 0, 0, s, s, null);
            g2.dispose();
            return out;
        });
    }
}
