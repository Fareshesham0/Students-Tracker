package rr;

import javax.swing.*;
import javax.swing.border.*;
import java.awt.*;
import java.awt.event.*;
import java.util.List;

/** Small building blocks for the screens: flat buttons, cards, labels, dialogs. */
public final class Ui {
    private Ui() {}

    public enum Kind { NORMAL, PRIMARY, QUICK, QUICK_ACTIVE }

    public static final class FlatButton extends JButton {
        private final Kind kind;
        private boolean hover;

        public FlatButton(String text, Kind kind) {
            super(text);
            this.kind = kind;
            setContentAreaFilled(false); setBorderPainted(false); setFocusPainted(false); setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            boolean strong = kind == Kind.PRIMARY || kind == Kind.QUICK_ACTIVE;
            setFont(Theme.font(strong ? Font.BOLD : Font.PLAIN, strong ? 13f : 12f));
            setBorder(BorderFactory.createEmptyBorder(Theme.px(kind == Kind.PRIMARY ? 8 : 6), Theme.px(kind == Kind.PRIMARY ? 16 : 12), Theme.px(kind == Kind.PRIMARY ? 8 : 6), Theme.px(kind == Kind.PRIMARY ? 16 : 12)));
            addMouseListener(new MouseAdapter() {
                public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                public void mouseExited(MouseEvent e) { hover = false; repaint(); }
            });
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            boolean on = isEnabled();
            Color bg, fg;
            if (kind == Kind.PRIMARY || kind == Kind.QUICK_ACTIVE) {
                bg = !on ? Theme.c("#9db3c0") : hover ? Theme.PRIMARY_DARK : Theme.PRIMARY;
                fg = Color.WHITE;
                if (Theme.dark && hover && on) bg = Color.decode("#4f8a9c");
            } else {
                bg = !on ? Theme.c("#edf1f4") : hover ? Theme.c("#d3dfe6") : Theme.c("#e3ebf0");
                fg = !on ? Theme.c("#9aa8b3") : kind == Kind.QUICK ? Theme.c("#334e68") : Theme.TEXT;
            }
            g.setColor(bg);
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
            if (isFocusOwner() && on) {
                g.setColor(kind == Kind.PRIMARY || kind == Kind.QUICK_ACTIVE ? Color.WHITE : Theme.PRIMARY);
                g.setStroke(new BasicStroke(1.5f));
                g.drawRoundRect(2, 2, getWidth() - 5, getHeight() - 5, 6, 6);
            }
            g.setFont(getFont());
            g.setColor(fg);
            FontMetrics fm = g.getFontMetrics();
            String t = getText();
            g.drawString(t, (getWidth() - fm.stringWidth(t)) / 2, (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
            g.dispose();
        }

        @Override public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(getFont());
            Insets in = getInsets();
            return new Dimension(fm.stringWidth(getText()) + in.left + in.right, fm.getHeight() + in.top + in.bottom);
        }
    }

    public static JButton button(String text, Runnable action) { return button(text, Kind.NORMAL, action); }

    public static JButton button(String text, Kind kind, Runnable action) {
        JButton b = new FlatButton(text, kind);
        if (action != null) b.addActionListener(e -> action.run());
        return b;
    }

    public static JLabel label(String text, int style, float size, Color color) {
        JLabel l = new JLabel();
        l.putClientProperty("html.disable", Boolean.TRUE);
        l.setText(text);
        l.setFont(Theme.font(style, size));
        l.setForeground(color);
        return l;
    }

    public static JLabel label(String text) { return label(text, Font.PLAIN, 13f, Theme.TEXT); }
    public static JLabel muted(String text) { return label(text, Font.PLAIN, 12f, Theme.MUTED); }
    public static JLabel title(String text, float size) { return label(text, Font.BOLD, size, Theme.TEXT); }

    /** Text that looks like a label but can be highlighted and copied (Ctrl+C or right-click > Copy). */
    public static JTextField copyable(String text, int style, float size, Color color) {
        JTextField f = new JTextField(Util.nz(text));
        f.setEditable(false);
        f.setFont(Theme.font(style, size));
        f.setForeground(color);
        f.setCaretColor(color);
        f.setOpaque(false);
        f.setBackground(new Color(0, 0, 0, 0));
        f.setBorder(BorderFactory.createEmptyBorder(1, 0, 1, 0));
        f.setSelectionColor(Theme.c("#9cc3d0"));
        f.setSelectedTextColor(Color.BLACK);
        f.setAlignmentX(Component.LEFT_ALIGNMENT);
        f.setCaretPosition(0);
        copyMenu(f);
        return f;
    }

    /** Like wrap(), but the text can be highlighted and copied. */
    public static JTextArea copyableWrap(String text, float size, Color color) {
        JTextArea a = new JTextArea(Util.nz(text));
        a.setEditable(false);
        a.setLineWrap(true);
        a.setWrapStyleWord(true);
        a.setFont(Theme.font(Font.PLAIN, size));
        a.setForeground(color);
        a.setOpaque(false);
        a.setBackground(new Color(0, 0, 0, 0));
        a.setBorder(BorderFactory.createEmptyBorder(1, 0, 1, 0));
        a.setSelectionColor(Theme.c("#9cc3d0"));
        a.setSelectedTextColor(Color.BLACK);
        a.setAlignmentX(Component.LEFT_ALIGNMENT);
        copyMenu(a);
        return a;
    }

    private static void copyMenu(javax.swing.text.JTextComponent t) {
        JPopupMenu m = new JPopupMenu();
        JMenuItem copy = new JMenuItem("Copy");
        copy.addActionListener(e -> { if (t.getSelectedText() == null) t.selectAll(); t.copy(); });
        JMenuItem all = new JMenuItem("Select all");
        all.addActionListener(e -> { t.requestFocusInWindow(); t.selectAll(); });
        m.add(copy); m.add(all);
        t.setComponentPopupMenu(m);
    }

    /** Puts text on the clipboard. */
    public static void toClipboard(String text) {
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(text), null);
    }

    public static String esc(String s) { return Util.nz(s).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\n", "<br>"); }

    /** A label that wraps its text at the given width (in pixels). */
    public static JLabel wrap(String text, int width, float size, Color color) {
        JLabel l = new JLabel("<html><div style='width:" + width + "px'>" + esc(text) + "</div></html>");
        l.setFont(Theme.font(Font.PLAIN, size));
        l.setForeground(color);
        return l;
    }

    /** A column that is as wide as it can be but only as tall as its content. */
    public static final class VBox extends JPanel {
        public VBox() { setLayout(new BoxLayout(this, BoxLayout.Y_AXIS)); setOpaque(false); }
        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
    }

    public static JPanel vbox() { return new VBox(); }

    /** Like FlowLayout, but when the boxes don't fit on one line the panel grows taller so the next line stays visible
     *  (plain FlowLayout hides whatever wraps onto the second line on narrow or scaled screens). */
    public static final class WrapLayout extends FlowLayout {
        public WrapLayout(int align, int hgap, int vgap) { super(align, hgap, vgap); }
        @Override public Dimension preferredLayoutSize(Container target) { return size(target, true); }
        @Override public Dimension minimumLayoutSize(Container target) { Dimension d = size(target, false); d.width -= getHgap() + 1; return d; }

        private Dimension size(Container target, boolean preferred) {
            synchronized (target.getTreeLock()) {
                Container c = target;
                while (c.getSize().width == 0 && c.getParent() != null) c = c.getParent();
                int targetWidth = c.getSize().width;
                if (targetWidth == 0) targetWidth = Integer.MAX_VALUE;
                Insets in = target.getInsets();
                int maxWidth = targetWidth - (in.left + in.right + getHgap() * 2);
                Dimension dim = new Dimension(0, 0);
                int rowWidth = 0, rowHeight = 0;
                for (Component m : target.getComponents()) {
                    if (!m.isVisible()) continue;
                    Dimension d = preferred ? m.getPreferredSize() : m.getMinimumSize();
                    if (rowWidth + d.width > maxWidth && rowWidth > 0) {
                        addRow(dim, rowWidth, rowHeight);
                        rowWidth = 0; rowHeight = 0;
                    }
                    if (rowWidth != 0) rowWidth += getHgap();
                    rowWidth += d.width;
                    rowHeight = Math.max(rowHeight, d.height);
                }
                addRow(dim, rowWidth, rowHeight);
                dim.width += in.left + in.right + getHgap() * 2;
                dim.height += in.top + in.bottom + getVgap() * 2;
                return dim;
            }
        }

        private void addRow(Dimension dim, int rowWidth, int rowHeight) {
            dim.width = Math.max(dim.width, rowWidth);
            if (dim.height > 0) dim.height += getVgap();
            dim.height += rowHeight;
        }
    }

    public static JPanel hbox() {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.X_AXIS));
        p.setOpaque(false);
        return p;
    }

    public static JPanel panel(LayoutManager lm) {
        JPanel p = new JPanel(lm);
        p.setOpaque(false);
        return p;
    }

    /** Adds components left-aligned (for BoxLayout columns). */
    public static <T extends Container> T addAll(T parent, JComponent... items) {
        for (JComponent c : items) {
            c.setAlignmentX(Component.LEFT_ALIGNMENT);
            if (!(c instanceof JScrollPane) && !(c instanceof VBox) && !(c instanceof Box.Filler)) c.setMaximumSize(new Dimension(Integer.MAX_VALUE, c.getPreferredSize().height));
            parent.add(c);
        }
        return parent;
    }

    public static JComponent gap(int h) { return (JComponent) Box.createRigidArea(new Dimension(0, h)); }
    public static JComponent hgap(int w) { return (JComponent) Box.createRigidArea(new Dimension(w, 0)); }

    public static JPanel pad(JComponent inner, int top, int left, int bottom, int right) {
        JPanel p = panel(new BorderLayout());
        p.setBorder(BorderFactory.createEmptyBorder(top, left, bottom, right));
        p.add(inner);
        return p;
    }

    /** A white card with a thin border and an optional coloured edge. */
    public static final class Card extends JPanel {
        public final JPanel body = vbox();
        public Card(Color accent) {
            super(new BorderLayout());
            setBackground(Theme.CARD);
            setBorder(BorderFactory.createLineBorder(Theme.BORDER));
            if (accent != null) {
                JPanel bar = new JPanel();
                bar.setBackground(accent);
                bar.setPreferredSize(new Dimension(5, 1));
                add(bar, BorderLayout.WEST);
            }
            body.setOpaque(false);
            body.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
            add(body);
        }
    }

    public static void clickable(Component c, Runnable r) {
        c.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        c.addMouseListener(new MouseAdapter() { public void mouseClicked(MouseEvent e) { r.run(); } });
        if (c instanceof Container ct) for (Component k : ct.getComponents()) clickable(k, r);
    }

    public static JTextField field(String value, int cols) {
        JTextField f = new JTextField(value, cols);
        f.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.BORDER), BorderFactory.createEmptyBorder(4, 6, 4, 6)));
        return f;
    }

    public static JTextArea area(String value, int rows, int cols) {
        JTextArea a = new JTextArea(value, rows, cols);
        a.setLineWrap(true); a.setWrapStyleWord(true);
        a.setFont(Theme.font(Font.PLAIN, 13f));
        a.setBorder(BorderFactory.createEmptyBorder(5, 7, 5, 7));
        return a;
    }

    public static JScrollPane scroll(Component c) {
        JScrollPane sp = new JScrollPane(c);
        sp.setBorder(BorderFactory.createLineBorder(Theme.BORDER));
        sp.getVerticalScrollBar().setUnitIncrement(16);
        return sp;
    }

    public static JComboBox<String> combo(String[] values, boolean editable) {
        JComboBox<String> c = new JComboBox<>(values);
        c.setEditable(editable);
        DefaultListCellRenderer r = new DefaultListCellRenderer();
        r.putClientProperty("html.disable", Boolean.TRUE);
        c.setRenderer(r);
        return c;
    }

    /** A drop-down whose open list is wide enough to read long titles, even when the box itself is narrow. */
    public static class WideCombo extends JComboBox<String> {
        private boolean layingOut;
        public WideCombo(String[] values) {
            super(values);
            DefaultListCellRenderer r = new DefaultListCellRenderer();
            r.putClientProperty("html.disable", Boolean.TRUE);
            setRenderer(r);
        }
        @Override public void doLayout() { layingOut = true; try { super.doLayout(); } finally { layingOut = false; } }
        @Override public Dimension getSize() {   // the popup asks for this size; the layout must keep the real one
            Dimension d = super.getSize();
            if (!layingOut) d.width = Math.max(d.width, Math.min(super.getPreferredSize().width, Theme.px(700)));
            return d;
        }
    }

    public static JPanel group(String title, JComponent... items) {
        JPanel p = panel(new FlowLayout(FlowLayout.LEFT, Theme.px(6), Theme.px(2)));
        TitledBorder tb = BorderFactory.createTitledBorder(BorderFactory.createLineBorder(Theme.BORDER), " " + title + " ");
        tb.setTitleFont(Theme.font(Font.BOLD, 11f));
        tb.setTitleColor(Theme.c("#334e68"));
        p.setBorder(BorderFactory.createCompoundBorder(tb, BorderFactory.createEmptyBorder(Theme.px(2), Theme.px(4), Theme.px(4), Theme.px(4))));
        for (JComponent c : items) p.add(c);
        return p;
    }

    // ---------- dialogs ----------
    static Dimension clampDialogSize(int w, int h, Rectangle bounds, Insets insets) {
        int maxW = Math.max(320, bounds.width - insets.left - insets.right - 32);
        int maxH = Math.max(240, bounds.height - insets.top - insets.bottom - 32);
        return new Dimension(Math.min(w, maxW), Math.min(h, maxH));
    }

    public static JDialog dialog(Window owner, String title, int w, int h) {
        JDialog d = new JDialog(owner, title, Dialog.ModalityType.APPLICATION_MODAL);
        d.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        d.getContentPane().setBackground(Theme.BG);
        d.getContentPane().setLayout(new BorderLayout());
        GraphicsConfiguration gc = owner != null ? owner.getGraphicsConfiguration() : null;
        if (gc == null) gc = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice().getDefaultConfiguration();
        Rectangle bounds = gc.getBounds();
        Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(gc);
        Dimension size = clampDialogSize(w, h, bounds, insets);
        d.setSize(size);
        d.setLocationRelativeTo(owner);
        int minX = bounds.x + insets.left, maxX = bounds.x + bounds.width - insets.right - size.width;
        int minY = bounds.y + insets.top, maxY = bounds.y + bounds.height - insets.bottom - size.height;
        int x = Math.max(minX, Math.min(d.getX(), Math.max(minX, maxX)));
        int y = Math.max(minY, Math.min(d.getY(), Math.max(minY, maxY)));
        d.setLocation(x, y);
        d.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "rr.closeDialog");
        d.getRootPane().getActionMap().put("rr.closeDialog", new AbstractAction() {
            public void actionPerformed(ActionEvent e) { d.dispatchEvent(new WindowEvent(d, WindowEvent.WINDOW_CLOSING)); }
        });
        Images.apply(d);
        return d;
    }

    /** Standard dialog: padded content in the middle, buttons at the bottom right. */
    public static JPanel dialogBody(JDialog d, JComponent content, JComponent... buttons) {
        JPanel south = panel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        south.setBorder(BorderFactory.createEmptyBorder(0, 18, 14, 18));
        for (int i = buttons.length - 1; i >= 0; i--) south.add(buttons[i]);
        d.add(pad(content, 16, 18, 8, 18), BorderLayout.CENTER);
        d.add(south, BorderLayout.SOUTH);
        return south;
    }

    public static void info(Component parent, String title, String message) { JOptionPane.showMessageDialog(parent, message, title, JOptionPane.INFORMATION_MESSAGE); }
    public static void error(Component parent, String title, String message) { JOptionPane.showMessageDialog(parent, message, title, JOptionPane.ERROR_MESSAGE); }
    public static boolean confirm(Component parent, String title, String message) {
        return JOptionPane.showConfirmDialog(parent, message, title, JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE) == JOptionPane.YES_OPTION;
    }

    public static void table(JTable t) {
        t.setRowHeight(Theme.px(30));
        t.getTableHeader().setFont(Theme.font(Font.BOLD, 12f));
        t.setShowGrid(false);
        t.setShowHorizontalLines(true);
        t.setGridColor(Theme.BORDER);
        t.setIntercellSpacing(new Dimension(0, 1));
        t.getTableHeader().setReorderingAllowed(true);
        t.setFillsViewportHeight(true);
    }

    public static Window windowOf(Component c) { return c instanceof Window w ? w : SwingUtilities.getWindowAncestor(c); }

    /** A two-column form: label on the left, input on the right. */
    public static final class Form extends JPanel {
        private int row;
        public Form() { super(new GridBagLayout()); setOpaque(false); }
        public void add(String label, JComponent input) {
            GridBagConstraints g = new GridBagConstraints();
            g.gridy = row++; g.insets = new Insets(3, 0, 3, 12); g.anchor = GridBagConstraints.WEST;
            g.gridx = 0;
            super.add(label(label), g);
            g.gridx = 1; g.weightx = 1; g.fill = GridBagConstraints.HORIZONTAL; g.insets = new Insets(3, 0, 3, 0);
            super.add(input, g);
        }
        public void addWide(JComponent c) {
            GridBagConstraints g = new GridBagConstraints();
            g.gridy = row++; g.gridx = 0; g.gridwidth = 2; g.anchor = GridBagConstraints.WEST; g.fill = GridBagConstraints.HORIZONTAL; g.weightx = 1;
            g.insets = new Insets(4, 0, 4, 0);
            super.add(c, g);
        }
    }

    public static JCheckBox check(String text, boolean selected) {
        JCheckBox c = new JCheckBox(text, selected);
        c.setOpaque(false);
        c.setForeground(Theme.TEXT);
        return c;
    }

    public static JTextArea readOnlyText(String text) {
        JTextArea a = area(text, 10, 40);
        a.setEditable(false);
        a.setBackground(Theme.CARD);
        return a;
    }

    public static <T> List<T> listOf(T... x) { return java.util.Arrays.asList(x); }
}
