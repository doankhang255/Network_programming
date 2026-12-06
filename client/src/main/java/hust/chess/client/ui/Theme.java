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
 * Colours and fonts of the client: a game look (dark green "table felt", gold for what matters, a brown wooden
 * board, big type). Every screen takes its colours from here.
 */
final class Theme {

    // surfaces: the table felt, from dark (window) to lighter (cards, buttons)
    static final Color BACKGROUND = new Color(0x16241D);
    static final Color SURFACE = new Color(0x22362B);
    static final Color SURFACE_2 = new Color(0x3A5245);
    static final Color SURFACE_HOVER = new Color(0x48634F);
    static final Color BORDER = new Color(0x2F4A3B);
    static final Color INPUT = new Color(0x0F1A14);

    // text
    static final Color TEXT = new Color(0xF3EFE6);
    static final Color TEXT_2 = new Color(0xC9D6CC);
    static final Color TEXT_3 = new Color(0x9FB7A6);

    // accents
    static final Color GREEN = new Color(0x2F7D3A);
    static final Color GREEN_DARK = new Color(0x1D5226);
    static final Color GREEN_HOVER = new Color(0x3A9447);
    static final Color LIME = new Color(0x5FD06E);       // "free", "your turn"
    static final Color RED = new Color(0xE05A4A);
    static final Color RED_SOFT = new Color(0xB5452F);
    static final Color RED_DARK = new Color(0x7C2B1B);
    static final Color GOLD = new Color(0xE0A526);
    static final Color GOLD_DARK = new Color(0x9A6F12);
    static final Color GOLD_INK = new Color(0x3B2604);  // text on gold
    static final Color GOLD_SOFT = new Color(0x3A3320); // gold-tinted card
    static final Color BLUE = new Color(0x5B8EE0);       // "playing"
    static final Color ORANGE = new Color(0xE0A526);     // "searching" (gold)

    // board: classic brown wood, strong contrast
    static final Color LIGHT_SQUARE = new Color(0xEED3A7);
    static final Color DARK_SQUARE = new Color(0xA8754A);
    static final Color BOARD_FRAME = new Color(0x6B4423);
    static final Color HIGHLIGHT = new Color(205, 210, 60, 150);
    static final Color MOVE_DOT = new Color(0, 0, 0, 50);
    static final Color CHECK = new Color(0xE0442F);

    // clock: the running clock is light with dark digits
    static final Color CLOCK_IDLE_BG = new Color(0x22362B);
    static final Color CLOCK_IDLE_TEXT = new Color(0x9FB7A6);
    static final Color CLOCK_ACTIVE_BG = new Color(0xF3EFE6);
    static final Color CLOCK_ACTIVE_TEXT = new Color(0x16241D);
    static final Color CLOCK_LOW_BG = new Color(0xB5452F);

    static final int RADIUS = 10;

    private static String family;
    private static String symbolFamily;

    private Theme() {
    }

    /** Upper case for labels, buttons and titles (Vietnamese letters keep their marks: "VÀO CHƠI"). */
    static String caps(String text) {
        return text == null ? null : text.toUpperCase(new java.util.Locale("vi"));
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
        Font base = font(Font.PLAIN, 15);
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
        Color[] palette = {new Color(0x4D6FB3), new Color(0x8C6AA3), new Color(0xB5754B), new Color(0x3F8A78),
            new Color(0x9A6A4B), new Color(0x7A6AA3), new Color(0xA85868), new Color(0x6B8E3E)};
        return palette[Math.floorMod(name == null ? 0 : name.toLowerCase().hashCode(), palette.length)];
    }
}
