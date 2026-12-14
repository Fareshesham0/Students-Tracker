package rr;

import javax.swing.*;
import java.awt.*;
import java.util.*;

/** Light and dark colours. Colours written for the light theme are mapped to dark ones by c(). */
public final class Theme {
    private Theme() {}

    public static boolean dark = false;
    public static Color BG, CARD, BORDER, TEXT, MUTED, PRIMARY, PRIMARY_DARK, GREEN, AMBER, RED, PURPLE, BROWN, TEAL;
    public static final Color[] COUNTRY_COLORS = {col("#4f8a9c"), col("#6a9f7c"), col("#c59a45"), col("#8b78b0"), col("#c8737b"), col("#5e86b5"), col("#79a8a0"), col("#b98a64")};
    public static final Color NOT_SET = col("#b7c2cb");
    private static final Map<String, String> DARK_MAP = new HashMap<>();
    static {
        String[] pairs = {"#52606d", "#9fb0bd", "#617485", "#9fb0bd", "#243746", "#e6edf2", "#334e68", "#c3d3de", "#a8323e", "#e08a93",
            "#397d4c", "#7fcf9c", "#287343", "#7fcf9c", "#245b52", "#8fd3c2", "#aa7a12", "#e0b250", "#e3f1e8", "#23382c", "#fbf0d9", "#3d3520",
            "#e3ebf0", "#36424c", "#e1e9ee", "#2d373f", "#dce5ea", "#2d373f", "#d3dfe6", "#445360", "#9db3c0", "#5a6b78", "#fff1b8", "#4a4020",
            "#f8d7da", "#4a2a2f", "#d8f0dc", "#24402d", "#5c171d", "#f2c4c8", "#174d25", "#bfe5c9", "#594500", "#f0dfa0", "#eef4f6", "#323d46",
            "#edf1f4", "#2a343c", "#e8eef1", "#8fa0ac", "#e7eef2", "#323d46", "#e6edf1", "#3a4650", "#d8e4ea", "#3d4954", "#d3dee5", "#3a4650",
            "#cfe2e8", "#355a68", "#9aa8b3", "#6f7f8b", "#8b3a00", "#f0a35e", "#7c2525", "#ff9a9a", "#7a5700", "#f0c36a",
            "#7f98a8", "#6f8494", "#9cc3d0", "#6ea3b5"};
        for (int i = 0; i < pairs.length; i += 2) DARK_MAP.put(pairs[i], pairs[i + 1]);
        apply(false);
    }

    public static Color col(String hex) { return Color.decode(hex); }

    /** The colour to use in the current theme for a colour written in the light palette. */
    public static Color c(String lightHex) { return dark && DARK_MAP.containsKey(lightHex) ? col(DARK_MAP.get(lightHex)) : col(lightHex); }

    public static void apply(boolean useDark) {
        dark = useDark;
        BG = col(dark ? "#1d2429" : "#f3f6f8"); CARD = col(dark ? "#273039" : "#ffffff"); BORDER = col(dark ? "#38444f" : "#dde5ea");
        TEXT = col(dark ? "#e6edf2" : "#243746"); MUTED = col(dark ? "#9fb0bd" : "#617485");
        PRIMARY = col("#3f7a8c"); PRIMARY_DARK = col(dark ? "#7dbcd0" : "#2f6272");
        GREEN = col("#4c9a6a"); AMBER = col("#c8922e"); RED = col("#c05761"); PURPLE = col("#7a69a8"); BROWN = col("#b98a64"); TEAL = col("#4f8a9c");
    }

    public static String fontName = pickFont();

    private static String pickFont() {
        Set<String> names = new HashSet<>(Arrays.asList(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
        for (String f : new String[]{"Segoe UI", "Helvetica Neue", "Noto Sans", "DejaVu Sans", "Arial"}) if (names.contains(f)) return f;
        return Font.SANS_SERIF;
    }

    /** Size of text, buttons and rows: 1.0 = normal. Smaller on small or zoomed screens so the layout fits. */
    public static float zoom = 1f;
    public static final float ZOOM_MIN = 0.7f, ZOOM_MAX = 1.3f;

    public static Font font(int style, float size) { return new Font(fontName, style, 1).deriveFont(style, size * zoom); }

    /** A pixel size scaled by the current zoom. */
    public static int px(int n) { return Math.max(1, Math.round(n * zoom)); }

    /** The size that makes the main screen fit this computer's screen like it does on a full-HD screen at 100%. */
    public static float autoZoom() {
        try {
            GraphicsConfiguration gc = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice().getDefaultConfiguration();
            Rectangle b = gc.getBounds();
            Insets in = Toolkit.getDefaultToolkit().getScreenInsets(gc);
            float w = b.width - in.left - in.right;
            return Math.max(0.72f, Math.min(1f, w / 1780f));
        } catch (Exception e) { return 1f; }
    }

    /** Installs the look and feel and colours for the current theme. Call before building any window. */
    public static void install() {
        try {
            for (UIManager.LookAndFeelInfo info : UIManager.getInstalledLookAndFeels())
                if (info.getName().equals("Nimbus")) {
                    UIManager.put("control", BG); UIManager.put("nimbusBase", dark ? col("#2d4a56") : col("#3f7a8c"));
                    UIManager.put("nimbusBlueGrey", dark ? col("#3a4650") : col("#c9d6dd"));
                    UIManager.put("nimbusLightBackground", CARD); UIManager.put("text", TEXT); UIManager.put("nimbusSelectionBackground", c("#cfe2e8"));
                    UIManager.put("nimbusSelectedText", TEXT); UIManager.put("nimbusFocus", PRIMARY); UIManager.put("nimbusBorder", BORDER);
                    UIManager.put("nimbusDisabledText", c("#9aa8b3")); UIManager.put("nimbusOrange", PRIMARY);
                    UIManager.setLookAndFeel(new javax.swing.plaf.nimbus.NimbusLookAndFeel());
                    break;
                }
        } catch (Exception ignored) { }
        UIManager.put("ScrollBarUI", "rr.FlatUI$Scroll");
        UIManager.put("TabbedPaneUI", "rr.FlatUI$Tabs");
        Font base = font(Font.PLAIN, 13f);
        for (String k : new String[]{"Label.font", "Button.font", "ComboBox.font", "TextField.font", "TextArea.font", "Table.font", "CheckBox.font", "RadioButton.font", "Spinner.font", "OptionPane.messageFont", "OptionPane.buttonFont", "List.font", "TabbedPane.font", "TitledBorder.font", "FormattedTextField.font", "PasswordField.font", "ToolTip.font"})
            UIManager.put(k, base);
        UIManager.put("TableHeader.font", font(Font.BOLD, 12f));
        UIManager.put("Panel.background", BG); UIManager.put("OptionPane.background", BG); UIManager.put("OptionPane.messageForeground", TEXT);
        UIManager.put("Label.foreground", TEXT); UIManager.put("CheckBox.foreground", TEXT); UIManager.put("RadioButton.foreground", TEXT);
        UIManager.put("CheckBox.background", BG); UIManager.put("RadioButton.background", BG);
        UIManager.put("TextField.background", CARD); UIManager.put("TextField.foreground", TEXT); UIManager.put("TextArea.background", CARD);
        UIManager.put("TextArea.foreground", TEXT); UIManager.put("TextField.caretForeground", TEXT); UIManager.put("TextArea.caretForeground", TEXT);
        UIManager.put("ComboBox.background", CARD); UIManager.put("ComboBox.foreground", TEXT); UIManager.put("Spinner.background", CARD);
        UIManager.put("Table.background", CARD); UIManager.put("Table.foreground", TEXT); UIManager.put("Table.gridColor", BORDER);
        UIManager.put("Table.selectionBackground", c("#cfe2e8")); UIManager.put("Table.selectionForeground", TEXT);
        UIManager.put("TableHeader.background", c("#e7eef2")); UIManager.put("TableHeader.foreground", TEXT);
        UIManager.put("List.background", CARD); UIManager.put("List.foreground", TEXT); UIManager.put("List.selectionBackground", c("#cfe2e8")); UIManager.put("List.selectionForeground", TEXT);
        UIManager.put("ScrollPane.background", BG); UIManager.put("Viewport.background", CARD);
        UIManager.put("info", CARD); UIManager.put("infoText", TEXT);
        UIManager.put("ToolTip.background", CARD); UIManager.put("ToolTip.foreground", TEXT);
        UIManager.put("ToolTip.border", BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(BORDER, 1), BorderFactory.createEmptyBorder(4, 8, 4, 8)));
        UIManager.put("ToolTip[Enabled].backgroundPainter", (Painter<JComponent>) (g, c, w, h) -> { g.setColor(CARD); g.fillRect(0, 0, w, h); });
        UIManager.put("TabbedPane.contentAreaColor", BG);
    }
}
