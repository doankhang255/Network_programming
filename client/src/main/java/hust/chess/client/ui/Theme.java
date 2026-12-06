package hust.chess.client.ui;

import java.awt.Color;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.UIManager;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.FontUIResource;
import javax.swing.plaf.metal.MetalLookAndFeel;
import javax.swing.plaf.metal.OceanTheme;

/**
 * Colours and fonts of the client: a dark theme in the style of chess.com (warm dark surfaces,
 * green main actions, green board). Every screen takes its colours from here.
 */
final class Theme {

    // surfaces
    static final Color BACKGROUND = new Color(0x312E2B);
    static final Color SURFACE = new Color(0x262421);
    static final Color SURFACE_2 = new Color(0x3C3936);
    static final Color SURFACE_HOVER = new Color(0x45423E);
    static final Color BORDER = new Color(0x4A4744);
    static final Color INPUT = new Color(0x1E1C1A);

    // text
    static final Color TEXT = new Color(0xFFFFFF);
    static final Color TEXT_2 = new Color(0xBABABA);
    static final Color TEXT_3 = new Color(0x8B8987);

    // accents
    static final Color GREEN = new Color(0x81B64C);
    static final Color GREEN_DARK = new Color(0x45753C);
    static final Color GREEN_HOVER = new Color(0x95C45F);
    static final Color RED = new Color(0xE02828);
    static final Color RED_SOFT = new Color(0xCA3431);
    static final Color GOLD = new Color(0xF4C430);
    static final Color BLUE = new Color(0x4C8ED9);
    static final Color ORANGE = new Color(0xE79C3C);

    // board
    static final Color LIGHT_SQUARE = new Color(0xEBECD0);
    static final Color DARK_SQUARE = new Color(0x779556);
    static final Color HIGHLIGHT = new Color(255, 255, 51, 110);
    static final Color MOVE_DOT = new Color(0, 0, 0, 36);
    static final Color CHECK = new Color(0xFF3B30);

    // clock (chess.com: the running clock is white with dark digits)
    static final Color CLOCK_IDLE_BG = new Color(0x262421);
    static final Color CLOCK_IDLE_TEXT = new Color(0x8B8987);
    static final Color CLOCK_ACTIVE_BG = new Color(0xFFFFFF);
    static final Color CLOCK_ACTIVE_TEXT = new Color(0x262421);
    static final Color CLOCK_LOW_BG = new Color(0xA32B2B);

    static final int RADIUS = 10;

    private static String family;
    private static String symbolFamily;

    private Theme() {
    }

    /** Text font: Segoe UI on Windows (reads Vietnamese well), otherwise the best one installed. */
    static Font font(int style, float size) {
        if (family == null) {
            Set<String> installed = new HashSet<>(Arrays.asList(
                    GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
            family = Font.DIALOG;
            for (String name : new String[] {"Segoe UI", "Inter", "Roboto", "Noto Sans", "DejaVu Sans"}) {
                if (installed.contains(name)) {
                    family = name;
                    break;
                }
            }
            symbolFamily = family;
            for (String name : new String[] {"Segoe UI Symbol", "DejaVu Sans", "Noto Sans Symbols2", "Arial Unicode MS"}) {
                if (installed.contains(name) && new Font(name, Font.PLAIN, 12).canDisplay('♞')) {
                    symbolFamily = name;
                    break;
                }
            }
        }
        return new Font(family, style, Math.round(size)).deriveFont(size);
    }

    /** Font that has the chess symbols (logo, pieces, promotion buttons). */
    static Font symbols(float size) {
        font(Font.PLAIN, 12);
        return new Font(symbolFamily, Font.PLAIN, Math.round(size)).deriveFont(size);
    }

    static Font mono(int style, float size) {
        String[] names = {"Consolas", "JetBrains Mono", "DejaVu Sans Mono"};
        Set<String> installed = new HashSet<>(Arrays.asList(
                GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
        for (String name : names) {
            if (installed.contains(name)) {
                return new Font(name, style, Math.round(size)).deriveFont(size);
            }
        }
        return new Font(Font.MONOSPACED, style, Math.round(size)).deriveFont(size);
    }

    /**
     * Metal look and feel with dark colours, so the standard parts (tables, scroll bars, text fields,
     * tooltips) match the custom ones. Called once before the window is built.
     */
    static void install() {
        try {
            MetalLookAndFeel.setCurrentTheme(new OceanTheme());
            UIManager.setLookAndFeel(new MetalLookAndFeel());
        } catch (Exception ignored) {
            // keep whatever is there
        }
        Font base = font(Font.PLAIN, 14);
        FontUIResource f = new FontUIResource(base);
        for (Object key : UIManager.getLookAndFeelDefaults().keySet().toArray()) {
            if (key.toString().endsWith(".font")) {
                UIManager.put(key, f);
            }
        }
        put("Panel.background", BACKGROUND);
        put("Label.foreground", TEXT);
        put("OptionPane.background", SURFACE);
        put("OptionPane.messageForeground", TEXT);
        put("Viewport.background", SURFACE);
        put("ScrollPane.background", SURFACE);
        put("Table.background", SURFACE);
        put("Table.foreground", TEXT);
        put("Table.selectionBackground", SURFACE_HOVER);
        put("Table.selectionForeground", TEXT);
        put("Table.gridColor", BORDER);
        put("TableHeader.background", SURFACE);
        put("TableHeader.foreground", TEXT_3);
        put("List.background", SURFACE);
        put("List.foreground", TEXT);
        put("List.selectionBackground", SURFACE_HOVER);
        put("List.selectionForeground", TEXT);
        for (String field : new String[] {"TextField", "PasswordField", "TextArea"}) {
            put(field + ".background", INPUT);
            put(field + ".foreground", TEXT);
            put(field + ".caretForeground", TEXT);
            put(field + ".selectionBackground", GREEN_DARK);
            put(field + ".selectionForeground", TEXT);
            put(field + ".inactiveForeground", TEXT_3);
        }
        put("CheckBox.background", BACKGROUND);
        put("CheckBox.foreground", TEXT_2);
        put("ToolTip.background", SURFACE_2);
        put("ToolTip.foreground", TEXT);
        UIManager.put("ToolTip.border", BorderFactory.createEmptyBorder(6, 8, 6, 8));
        put("ScrollBar.background", SURFACE);
        put("ScrollBar.thumb", SURFACE_HOVER);
        put("ScrollBar.thumbHighlight", SURFACE_HOVER);
        put("ScrollBar.thumbShadow", SURFACE_HOVER);
        put("ScrollBar.thumbDarkShadow", SURFACE_HOVER);
        put("ScrollBar.track", SURFACE);
        put("ScrollBar.trackHighlight", SURFACE);
        put("ScrollBar.shadow", SURFACE);
        put("ScrollBar.highlight", SURFACE);
        put("ScrollBar.darkShadow", SURFACE);
        UIManager.put("ScrollBar.width", 10);
        UIManager.put("ScrollPane.border", BorderFactory.createEmptyBorder());
        UIManager.put("Table.focusCellHighlightBorder", BorderFactory.createEmptyBorder());
        UIManager.put("Button.focus", new ColorUIResource(new Color(0, 0, 0, 0)));
    }

    private static void put(String key, Color colour) {
        UIManager.put(key, new ColorUIResource(colour));
    }

    /** Stable colour for a player's avatar, from the name. */
    static Color avatarColour(String name) {
        Color[] palette = {new Color(0x5D8AA8), new Color(0x8E6C8A), new Color(0xB5754B), new Color(0x4F8A6E),
            new Color(0x9A6A4B), new Color(0x5E6FA3), new Color(0xA35D6A), new Color(0x6B8E3E)};
        return palette[Math.floorMod(name == null ? 0 : name.toLowerCase().hashCode(), palette.length)];
    }
}
