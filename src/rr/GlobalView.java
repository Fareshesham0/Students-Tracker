package rr;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.*;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.List;
import static rr.Theme.*;

/**
 * The Global tab: interactive 3D Earth globe with animated student arcs to Kuala Lumpur,
 * clickable country pills that zoom in and open a country student drawer, and live HUD panels.
 */
public final class GlobalView extends JPanel {
    private static final Color COL_CRIT = col("#ff5a6e");
    private static final Color COL_WARN = col("#ffa53d");
    private static final Color COL_OK = col("#3fdca0");
    private static final Color COL_DONE = col("#7d93c9");
    private static final Color COL_HUB = col("#ffd23f");

    private final App app;
    private final GlobeCanvas globe;

    // Header widgets
    private JLabel subHeaderLabel, topTitleLabel;
    private JTextField searchBox;
    private JPopupMenu searchPopup;
    private JPanel topBarPanel, topLeftWrap, topRightWrap, topTitleCenter, topSearchWrap;
    private JPanel topLeftControls, topRightControls;
    private boolean topStacked = false;
    private JButton mapModeBtn, panelsBtn, presentBtn, exitPresentBtn;
    private boolean panelsHidden = false;
    private boolean presentationMode = false;
    private javax.swing.Timer presentTimer;
    private int presentIdx = -1;

    // Left HUD: CardLayout switching between "overview" and "country" drawer
    private JPanel leftCardHost;
    private CardLayout leftCards;

    // Left overview widgets
    private JLabel dateLabel, heroLabel, breakdownLabel, unmappedLabel;
    private JPanel unmappedPill;
    private JButton openDueBtn;
    private final Map<String, JLabel> legendCounts = new LinkedHashMap<>();

    // Left country drawer widgets
    private JLabel drawerCountryName, drawerCountryCode;
    private JPanel drawerFilterChips;
    private JPanel drawerStudentList;
    private JScrollPane drawerScroll;

    // Right HUD widgets
    private JLabel rightHeadingLabel;
    private JLabel cardEmailsVal, cardEmailsSub;
    private JLabel cardVisaVal, cardVisaSub;
    private JLabel cardDocsVal, cardDocsSub;
    private JLabel cardPassVal, cardPassSub;
    private MiniMonthChart miniMonthChart;
    private JLabel stageSummaryLabel;
    private final Map<String, StageRow> stageRows = new LinkedHashMap<>();

    // Bottom urgent card
    private JPanel urgentCard;
    private JPanel urgentList;
    private JButton seeAllDueBtn;
    private LocalDate urgentDismissedOn = null;
    private boolean isUrgentDismissed() { return LocalDate.now().equals(urgentDismissedOn); }

    // Live data & selection state
    private List<Student> lastAll = List.of();
    private final Map<String, CountryAgg> lastByCode = new LinkedHashMap<>();
    private final List<Student> unmappedStudents = new ArrayList<>();
    private String selectedCountryCode = null;
    private int drawerUrgencyFilter = -1; // -1 = all, 3=crit, 2=warn, 1=ok, 0=done
    private boolean tabActive = true;
    private boolean windowActive = true;
    private JPanel rightHudPanel;

    public GlobalView(App app) {
        super(new BorderLayout());
        this.app = app;
        setOpaque(true);
        setBackground(globalBg());

        globe = new GlobeCanvas();

        JLayeredPane layers = new JLayeredPane() {
            @Override public void doLayout() {
                int w = getWidth(), h = getHeight();
                for (Component c : getComponents()) c.setBounds(0, 0, w, h);
            }
        };
        layers.add(globe, JLayeredPane.DEFAULT_LAYER);
        layers.add(buildHudOverlay(), JLayeredPane.PALETTE_LAYER);
        add(layers, BorderLayout.CENTER);

        // Restore last saved map mode (2D / 3D) and panels visibility
        if ("2d".equals(app.store.get("global_map_mode", "3d"))) {
            globe.setFlatMode(true);
            if (mapModeBtn != null) mapModeBtn.setText("3D Globe");
        }
        if ("1".equals(app.store.get("global_panels_hidden", "0"))) {
            setPanelsHidden(true, false);
        }

        // Adapt side/bottom HUD widths cleanly on smaller or 150%-scaled laptop screens
        addComponentListener(new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent e) { adaptLayoutToWidth(getWidth()); }
        });

        // Ctrl+K focuses search box; Esc exits country view
        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke("ctrl K"), "globalSearch");
        getActionMap().put("globalSearch", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) {
                if (isShowing() && searchBox != null) { searchBox.requestFocusInWindow(); searchBox.selectAll(); }
            }
        });
        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke("ESCAPE"), "globalEsc");
        getActionMap().put("globalEsc", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) {
                if (!isShowing()) return;
                if (presentationMode) setPresentationMode(false);
                else if (selectedCountryCode != null) clearCountrySelection();
            }
        });
        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke("F11"), "globalPresent");
        getActionMap().put("globalPresent", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) {
                if (isShowing()) setPresentationMode(!presentationMode);
            }
        });
    }

    public void setActive(boolean active) {
        this.tabActive = active;
        globe.setAnimating(tabActive && windowActive);
    }

    public void setWindowActive(boolean active) {
        this.windowActive = active;
        globe.setAnimating(tabActive && windowActive);
    }

    private void adaptLayoutToWidth(int w) {
        if (w <= 0 || leftCardHost == null || rightHudPanel == null || urgentCard == null) return;
        boolean compact = w < Theme.px(1080);
        int sideW = compact ? Theme.px(230) : Theme.px(295);
        int rightW = compact ? Theme.px(235) : Theme.px(290);
        int availCenter = w - Theme.px(44) - sideW - rightW - Theme.px(16);

        leftCardHost.setPreferredSize(new Dimension(sideW, 100));
        rightHudPanel.setPreferredSize(new Dimension(rightW, 100));

        if (topSearchWrap != null) {
            int sw = compact ? Theme.px(125) : Theme.px(185);
            topSearchWrap.setPreferredSize(new Dimension(sw, Theme.px(30)));
        }
        if (topBarPanel != null && topLeftWrap != null && topRightWrap != null && topTitleCenter != null) {
            int needed1Row = topLeftWrap.getPreferredSize().width
                + topRightWrap.getPreferredSize().width
                + topTitleCenter.getPreferredSize().width
                + Theme.px(72);
            boolean shouldStack = w < needed1Row;
            if (shouldStack != topStacked) {
                topStacked = shouldStack;
                topBarPanel.removeAll();
                if (shouldStack) {
                    JPanel controlsRow = new TransparentPanel(new BorderLayout());
                    controlsRow.add(topLeftWrap, BorderLayout.WEST);
                    controlsRow.add(topRightWrap, BorderLayout.EAST);
                    topBarPanel.add(controlsRow, BorderLayout.NORTH);
                    topBarPanel.add(topTitleCenter, BorderLayout.SOUTH);
                } else {
                    topBarPanel.add(topLeftWrap, BorderLayout.WEST);
                    topBarPanel.add(topTitleCenter, BorderLayout.CENTER);
                    topBarPanel.add(topRightWrap, BorderLayout.EAST);
                }
            }
            if (topTitleLabel != null) {
                String uniName = app.store.uniName();
                float baseSz = uniName.isEmpty() ? 28f : 22f;
                topTitleLabel.setFont(font(Font.BOLD, shouldStack ? Math.min(18f, baseSz) : baseSz));
            }
        }

        if (availCenter >= Theme.px(250)) {
            int urgentW = Math.min(Theme.px(420), availCenter);
            urgentCard.setPreferredSize(new Dimension(urgentW, Theme.px(142)));
            urgentCard.setVisible(!panelsHidden && !isUrgentDismissed() && selectedCountryCode == null && urgentCard.getClientProperty("hasDue") == Boolean.TRUE);
        } else {
            urgentCard.setVisible(false);
        }
        revalidate();
    }

    private void setPanelsHidden(boolean hide) {
        setPanelsHidden(hide, true);
    }

    private void setPanelsHidden(boolean hide, boolean persist) {
        panelsHidden = hide;
        if (panelsBtn != null) panelsBtn.setText(hide ? "Show panels" : "Hide panels");
        if (leftCardHost != null) leftCardHost.setVisible(!hide || selectedCountryCode != null);
        if (rightHudPanel != null) rightHudPanel.setVisible(!hide);
        if (urgentCard != null) {
            if (hide) urgentCard.setVisible(false);
            else adaptLayoutToWidth(getWidth());
        }
        if (persist) {
            app.store.set("global_panels_hidden", hide ? "1" : "0");
            app.store.save();
        }
        revalidate();
        repaint();
    }

    public void dispose() {
        if (presentTimer != null) presentTimer.stop();
        globe.stopTimer();
    }

    @Override public void removeNotify() {
        if (presentTimer != null) presentTimer.stop();
        globe.stopTimer();
        super.removeNotify();
    }

    // ------------------------------------------------------------ palette helpers
    private static Color globalBg() { return dark ? col("#060b1d") : col("#e8eff7"); }
    private static Color hudCardBg() { return dark ? new Color(11, 20, 44, 224) : new Color(255, 255, 255, 236); }
    private static Color hudCardBorder() { return dark ? new Color(46, 74, 134, 160) : new Color(186, 202, 222, 215); }
    private static Color hudText() { return dark ? col("#edf3ff") : col("#192a3e"); }
    private static Color hudMuted() { return dark ? col("#8fa5cc") : col("#536880"); }
    private static Color hudSubtle() { return dark ? col("#5f77a3") : col("#73879e"); }

    private String selectedRawCountryOrNull() {
        if (selectedCountryCode == null) return null;
        CountryAgg agg = lastByCode.get(selectedCountryCode);
        return agg != null ? agg.rawLabel : null;
    }

    // ------------------------------------------------------------ selection actions
    private void selectCountry(CountryAgg agg) {
        if (agg == null) { clearCountrySelection(); return; }
        selectedCountryCode = agg.geo.code();
        drawerUrgencyFilter = -1;
        globe.focusOn(agg.geo.code(), agg.geo.lat(), agg.geo.lng(), 1.38);
        if (leftCardHost != null) leftCardHost.setVisible(true);
        leftCards.show(leftCardHost, "country");
        urgentCard.setVisible(false);
        refreshScopedPanels();
        if (drawerScroll != null) SwingUtilities.invokeLater(() -> drawerScroll.getVerticalScrollBar().setValue(0));
    }

    private void clearCountrySelection() {
        selectedCountryCode = null;
        drawerUrgencyFilter = -1;
        globe.clearFocus();
        leftCards.show(leftCardHost, "overview");
        if (leftCardHost != null) leftCardHost.setVisible(!panelsHidden);
        refreshScopedPanels();
    }

    // ------------------------------------------------------------ HUD layout
    private JPanel buildHudOverlay() {
        JPanel hud = new TransparentPanel(new BorderLayout(0, 0));
        hud.setBorder(BorderFactory.createEmptyBorder(Theme.px(12), Theme.px(22), Theme.px(14), Theme.px(22)));

        hud.add(buildTopBar(), BorderLayout.NORTH);

        JPanel mid = new TransparentPanel(new BorderLayout());
        mid.add(buildLeftHost(), BorderLayout.WEST);
        mid.add(buildRightHud(), BorderLayout.EAST);

        JPanel centerCol = new TransparentPanel(new BorderLayout());
        JPanel bottomWrap = new TransparentPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        urgentCard = buildUrgentCard();
        bottomWrap.add(urgentCard);
        centerCol.add(bottomWrap, BorderLayout.SOUTH);
        mid.add(centerCol, BorderLayout.CENTER);

        hud.add(mid, BorderLayout.CENTER);
        return hud;
    }

    private void setPresentationMode(boolean on) {
        presentationMode = on;
        if (topLeftControls != null) topLeftControls.setVisible(!on);
        if (topRightControls != null) topRightControls.setVisible(!on);
        if (exitPresentBtn != null) exitPresentBtn.setVisible(on);
        if (on) {
            presentIdx = -1;
            if (presentTimer == null) {
                presentTimer = new javax.swing.Timer(6500, e -> advancePresentation());
            }
            presentTimer.restart();
            advancePresentation();
        } else {
            if (presentTimer != null) presentTimer.stop();
            clearCountrySelection();
        }
        revalidate();
        repaint();
    }

    private void advancePresentation() {
        if (!presentationMode || !isShowing()) return;
        List<CountryAgg> ranked = new ArrayList<>(lastByCode.values());
        ranked.sort(Comparator.comparingInt((CountryAgg a) -> -a.due).thenComparingInt(a -> -a.total));
        int limit = Math.min(6, ranked.size());
        if (limit == 0) return;
        presentIdx = (presentIdx + 1) % (limit + 1);
        if (presentIdx == 0) clearCountrySelection();
        else selectCountry(ranked.get(presentIdx - 1));
    }

    private JComponent buildTopBar() {
        topBarPanel = new TransparentPanel(new BorderLayout(0, Theme.px(4)));
        topBarPanel.setBorder(BorderFactory.createEmptyBorder(0, 0, Theme.px(8), 0));

        // Left controls: 2D/3D Map toggle, Present, University Settings
        topLeftWrap = new TransparentPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        topLeftControls = new TransparentPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        mapModeBtn = styleHudButton(Ui.button("2D Map", () -> {
            boolean flat = !globe.isFlatMode();
            globe.setFlatMode(flat);
            mapModeBtn.setText(flat ? "3D Globe" : "2D Map");
            app.store.set("global_map_mode", flat ? "2d" : "3d");
            app.store.save();
        }));
        mapModeBtn.setToolTipText("Switch between 3D Globe and 2D Flat World Map");
        panelsBtn = styleHudButton(Ui.button("Hide panels", () -> setPanelsHidden(!panelsHidden)));
        panelsBtn.setToolTipText("Hide or show the side stat panels for a cleaner globe view");
        presentBtn = styleHudButton(Ui.button("Present", () -> setPresentationMode(true)));
        presentBtn.setToolTipText("Start presentation showcase mode (F11 / Esc to exit)");
        JButton uniBtn = styleHudButton(Ui.button("University", () -> Dialogs.universitySettings(app)));
        uniBtn.setToolTipText("Customize university name, campus city, coordinates, and logo");
        topLeftControls.add(mapModeBtn);
        topLeftControls.add(panelsBtn);
        topLeftControls.add(presentBtn);
        topLeftControls.add(uniBtn);
        topLeftWrap.add(topLeftControls);
        topBarPanel.add(topLeftWrap, BorderLayout.WEST);

        // Center title (+ optional custom university logo & name)
        topTitleCenter = new TransparentPanel();
        topTitleCenter.setLayout(new BoxLayout(topTitleCenter, BoxLayout.Y_AXIS));
        JPanel titleRow = new TransparentPanel(new FlowLayout(FlowLayout.CENTER, 8, 0));
        java.nio.file.Path logoPath = app.store.uniLogoPath();
        if (logoPath != null) {
            try {
                BufferedImage rawLogo = ImageIO.read(logoPath.toFile());
                if (rawLogo != null) {
                    int lsz = Theme.px(30);
                    Image scaled = rawLogo.getScaledInstance(lsz, lsz, Image.SCALE_SMOOTH);
                    titleRow.add(new JLabel(new ImageIcon(scaled)));
                }
            } catch (Exception ignored) { }
        }
        String uniName = app.store.uniName();
        topTitleLabel = new JLabel(uniName.isEmpty() ? "Global" : uniName + " — Global", SwingConstants.CENTER);
        topTitleLabel.setFont(font(Font.BOLD, uniName.isEmpty() ? 28f : 22f));
        topTitleLabel.setForeground(hudText());
        titleRow.add(topTitleLabel);
        titleRow.setAlignmentX(Component.CENTER_ALIGNMENT);

        subHeaderLabel = new JLabel("Your data", SwingConstants.CENTER);
        subHeaderLabel.setFont(font(Font.PLAIN, 12f));
        subHeaderLabel.setForeground(hudMuted());
        subHeaderLabel.setAlignmentX(Component.CENTER_ALIGNMENT);
        topTitleCenter.add(titleRow);
        topTitleCenter.add(subHeaderLabel);
        topBarPanel.add(topTitleCenter, BorderLayout.CENTER);

        // Right controls: size, theme, search-to-fly (+ Exit Present button when presenting)
        topRightWrap = new TransparentPanel(new FlowLayout(FlowLayout.RIGHT, 6, 4));

        exitPresentBtn = styleHudButton(Ui.button("Exit Present (Esc)", () -> setPresentationMode(false)));
        exitPresentBtn.setVisible(false);
        topRightWrap.add(exitPresentBtn);

        topRightControls = new TransparentPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        for (JButton b : app.sizeButtons()) topRightControls.add(styleHudButton(b));
        JButton themeBtn = styleHudButton(Ui.button(dark ? "Light" : "Dark", app::toggleTheme));
        themeBtn.setToolTipText(app.themeButtonText());
        topRightControls.add(themeBtn);

        topSearchWrap = new GlassCard(18);
        topSearchWrap.setLayout(new BorderLayout(6, 0));
        topSearchWrap.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));
        topSearchWrap.setPreferredSize(new Dimension(Theme.px(185), Theme.px(30)));

        JComponent magIcon = new JComponent() {
            @Override public Dimension getPreferredSize() { return new Dimension(14, 14); }
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(hudMuted());
                g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                int cy = getHeight() / 2;
                g2.drawOval(1, cy - 5, 8, 8);
                g2.drawLine(8, cy + 2, 12, cy + 6);
                g2.dispose();
            }
        };

        searchBox = new JTextField();
        searchBox.setOpaque(false);
        searchBox.setBorder(null);
        searchBox.setForeground(hudText());
        searchBox.setCaretColor(hudText());
        searchBox.setFont(font(Font.PLAIN, 12.5f));
        searchBox.setToolTipText("Type a student or country to fly there, or press Enter (Ctrl+K)");
        searchBox.addActionListener(e -> {
            if (searchPopup != null) searchPopup.setVisible(false);
            String q = searchBox.getText().trim();
            app.showList("All students", selectedRawCountryOrNull(), q.isEmpty() ? null : q);
        });
        searchBox.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) { updateSearchPopup(topSearchWrap); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { updateSearchPopup(topSearchWrap); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { updateSearchPopup(topSearchWrap); }
        });
        JLabel hint = new JLabel("Ctrl K");
        hint.setFont(font(Font.PLAIN, 10f));
        hint.setForeground(hudSubtle());
        topSearchWrap.add(magIcon, BorderLayout.WEST);
        topSearchWrap.add(searchBox, BorderLayout.CENTER);
        topSearchWrap.add(hint, BorderLayout.EAST);
        topRightControls.add(topSearchWrap);

        topRightWrap.add(topRightControls);
        topBarPanel.add(topRightWrap, BorderLayout.EAST);
        return topBarPanel;
    }

    /** Instant Search-to-Fly dropdown: matches countries and students as you type. */
    private void updateSearchPopup(JComponent anchor) {
        String q = searchBox.getText().trim().toLowerCase(Locale.ROOT);
        if (searchPopup != null) searchPopup.setVisible(false);
        if (q.length() < 2) return;

        JPopupMenu pop = new JPopupMenu();
        pop.setFocusable(false);
        pop.setBackground(dark ? col("#0d1734") : Color.WHITE);
        pop.setBorder(BorderFactory.createLineBorder(hudCardBorder(), 1));

        int added = 0;
        // 1. Matching countries
        for (CountryAgg agg : lastByCode.values()) {
            if (added >= 3) break;
            if (agg.geo.name().toLowerCase(Locale.ROOT).contains(q)
                    || agg.geo.code().toLowerCase(Locale.ROOT).contains(q)
                    || agg.rawLabel.toLowerCase(Locale.ROOT).contains(q)) {
                JMenuItem mi = new JMenuItem("Fly to " + agg.geo.name() + " (" + agg.geo.code() + ")  ·  " + agg.total + " students");
                mi.setFont(font(Font.BOLD, 12f));
                mi.setBackground(dark ? col("#0d1734") : Color.WHITE);
                mi.setForeground(hudText());
                mi.addActionListener(ev -> {
                    pop.setVisible(false);
                    searchBox.setText("");
                    selectCountry(agg);
                });
                pop.add(mi);
                added++;
            }
        }

        // 2. Matching students
        int stuAdded = 0;
        for (Student s : lastAll) {
            if (s.archived) continue;
            if (stuAdded >= 6) break;
            if (Util.lower(s.name).contains(q) || Util.lower(s.studentId).contains(q) || Util.lower(s.country).contains(q)) {
                String cLabel = Util.cleanCountry(s.country);
                JMenuItem mi = new JMenuItem(s.name + (cLabel.isEmpty() ? "" : "  —  " + cLabel));
                mi.setFont(font(Font.PLAIN, 12f));
                mi.setBackground(dark ? col("#0d1734") : Color.WHITE);
                mi.setForeground(hudText());
                mi.addActionListener(ev -> {
                    pop.setVisible(false);
                    searchBox.setText("");
                    CountryGeo.Info geo = CountryGeo.lookup(cLabel);
                    if (geo != null && lastByCode.containsKey(geo.code())) {
                        selectCountry(lastByCode.get(geo.code()));
                        SwingUtilities.invokeLater(() -> Dialogs.details(app, s));
                    } else {
                        app.showStudentInList(s);
                    }
                });
                pop.add(mi);
                stuAdded++;
            }
        }

        if (added + stuAdded == 0) return;
        searchPopup = pop;
        pop.show(anchor, Math.min(0, anchor.getWidth() - 280), anchor.getHeight() + 4);
    }

    private JButton styleHudButton(JButton b) {
        b.setBackground(dark ? new Color(18, 30, 62) : new Color(255, 255, 255));
        b.setForeground(hudText());
        b.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(hudCardBorder(), 1),
            BorderFactory.createEmptyBorder(4, 9, 4, 9)));
        return b;
    }

    private JComponent buildLeftHost() {
        leftCards = new CardLayout();
        leftCardHost = new TransparentPanel(leftCards);
        leftCardHost.setPreferredSize(new Dimension(Theme.px(300), 100));
        leftCardHost.add(buildLeftOverview(), "overview");
        leftCardHost.add(buildCountryDrawer(), "country");
        leftCards.show(leftCardHost, "overview");
        return leftCardHost;
    }

    private JComponent buildLeftOverview() {
        JPanel col = new TransparentPanel();
        col.setLayout(new BoxLayout(col, BoxLayout.Y_AXIS));
        col.setBorder(BorderFactory.createEmptyBorder(Theme.px(18), 0, 0, Theme.px(10)));

        dateLabel = leftLabel(" ", Font.PLAIN, 12.5f, hudMuted());
        heroLabel = leftLabel("<html><b>0 students need you today</b></html>", Font.BOLD, 24f, hudText());
        breakdownLabel = leftLabel(" ", Font.PLAIN, 12.5f, hudMuted());

        openDueBtn = new JButton("OPEN DUE LIST  →");
        openDueBtn.setFont(font(Font.BOLD, 11.5f));
        openDueBtn.setForeground(hudText());
        openDueBtn.setContentAreaFilled(false);
        openDueBtn.setFocusPainted(false);
        openDueBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        openDueBtn.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 0, 1, 0, dark ? new Color(143, 165, 204, 120) : new Color(83, 104, 128, 120)),
            BorderFactory.createEmptyBorder(2, 0, 4, 0)));
        openDueBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
        openDueBtn.addActionListener(e -> app.showList("Due today", null, null));

        unmappedPill = new GlassCard(14);
        unmappedPill.setLayout(new BorderLayout());
        unmappedPill.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        unmappedPill.setMaximumSize(new Dimension(Theme.px(280), Theme.px(52)));
        unmappedPill.setAlignmentX(Component.LEFT_ALIGNMENT);
        unmappedLabel = new JLabel(" ");
        unmappedLabel.setFont(font(Font.PLAIN, 11.5f));
        unmappedLabel.setForeground(COL_WARN);
        unmappedPill.add(unmappedLabel, BorderLayout.CENTER);
        unmappedPill.setVisible(false);
        Ui.clickable(unmappedPill, this::showUnmappedDialog);

        col.add(dateLabel);
        col.add(Ui.gap(10));
        col.add(heroLabel);
        col.add(Ui.gap(10));
        col.add(breakdownLabel);
        col.add(Ui.gap(14));
        col.add(openDueBtn);
        col.add(Ui.gap(16));
        col.add(unmappedPill);
        col.add(Ui.gap(18));

        Object[][] legendSpecs = {
            {"crit", "Visa expiring", COL_CRIT, "Visa expiring (30 days)"},
            {"warn", "Action needed", COL_WARN, "Today"},
            {"ok", "On track", COL_OK, "In Study"},
            {"done", "Complete", COL_DONE, "All students"}
        };
        for (Object[] sp : legendSpecs) {
            JPanel row = new TransparentPanel(new BorderLayout(8, 0));
            row.setMaximumSize(new Dimension(Theme.px(250), Theme.px(28)));
            row.setAlignmentX(Component.LEFT_ALIGNMENT);
            JLabel left = new JLabel("●  " + sp[1]);
            left.setFont(font(Font.PLAIN, 12.5f));
            left.setForeground(hudMuted());
            String hex = toHex((Color) sp[2]);
            left.setText("<html><span style='color:" + hex + "'>●</span>&nbsp;&nbsp;" + sp[1] + "</html>");
            JLabel cnt = new JLabel("0");
            cnt.setFont(font(Font.BOLD, 13f));
            cnt.setForeground(hudText());
            row.add(left, BorderLayout.WEST);
            row.add(cnt, BorderLayout.EAST);
            String filter = (String) sp[3];
            Ui.clickable(row, () -> app.showList(filter, null, null));
            legendCounts.put((String) sp[0], cnt);
            col.add(row);
            col.add(Ui.gap(2));
        }

        col.add(Box.createVerticalGlue());
        col.add(leftLabel("Drag globe · Scroll to zoom · Click a country", Font.PLAIN, 11f, hudSubtle()));
        return col;
    }

    private JComponent buildCountryDrawer() {
        JPanel wrap = new TransparentPanel(new BorderLayout());
        wrap.setBorder(BorderFactory.createEmptyBorder(Theme.px(4), 0, Theme.px(4), Theme.px(8)));

        GlassCard card = new GlassCard(18);
        card.setLayout(new BorderLayout(0, 8));
        card.setBorder(BorderFactory.createEmptyBorder(14, 14, 12, 10));

        // Drawer header
        JPanel head = new JPanel();
        head.setOpaque(false);
        head.setLayout(new BoxLayout(head, BoxLayout.Y_AXIS));

        JPanel navRow = new JPanel(new BorderLayout());
        navRow.setOpaque(false);
        navRow.setAlignmentX(Component.LEFT_ALIGNMENT);

        JButton backBtn = new JButton("<  All countries");
        backBtn.setFont(font(Font.PLAIN, 12f));
        backBtn.setForeground(hudMuted());
        backBtn.setContentAreaFilled(false);
        backBtn.setFocusPainted(false);
        backBtn.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 6));
        backBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        backBtn.addActionListener(e -> clearCountrySelection());

        JButton openListBtn = new JButton("Open list →");
        openListBtn.setFont(font(Font.BOLD, 11f));
        openListBtn.setForeground(hudMuted());
        openListBtn.setContentAreaFilled(false);
        openListBtn.setFocusPainted(false);
        openListBtn.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 0));
        openListBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        openListBtn.addActionListener(e -> {
            String raw = selectedRawCountryOrNull();
            if (raw != null) app.showList("All students", raw, null);
        });

        navRow.add(backBtn, BorderLayout.WEST);
        navRow.add(openListBtn, BorderLayout.EAST);

        JPanel titleRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        titleRow.setOpaque(false);
        titleRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        drawerCountryName = new JLabel("Country");
        drawerCountryName.putClientProperty("html.disable", Boolean.TRUE);
        drawerCountryName.setFont(font(Font.BOLD, 22f));
        drawerCountryName.setForeground(hudText());

        drawerCountryCode = new JLabel("ISO");
        drawerCountryCode.setFont(font(Font.BOLD, 11f));
        drawerCountryCode.setForeground(hudMuted());
        drawerCountryCode.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(hudCardBorder(), 1),
            BorderFactory.createEmptyBorder(2, 6, 2, 6)));
        titleRow.add(drawerCountryName);
        titleRow.add(drawerCountryCode);

        drawerFilterChips = new JPanel(new Ui.WrapLayout(FlowLayout.LEFT, 6, 5));
        drawerFilterChips.setOpaque(false);
        drawerFilterChips.setAlignmentX(Component.LEFT_ALIGNMENT);

        head.add(navRow);
        head.add(Ui.gap(6));
        head.add(titleRow);
        head.add(Ui.gap(6));
        head.add(drawerFilterChips);
        head.add(Ui.gap(4));

        JSeparator sep = new JSeparator();
        sep.setForeground(hudCardBorder());
        sep.setBackground(hudCardBorder());
        sep.setAlignmentX(Component.LEFT_ALIGNMENT);
        head.add(sep);

        card.add(head, BorderLayout.NORTH);

        // Scrollable student list
        drawerStudentList = new JPanel();
        drawerStudentList.setOpaque(false);
        drawerStudentList.setLayout(new BoxLayout(drawerStudentList, BoxLayout.Y_AXIS));

        drawerScroll = new JScrollPane(drawerStudentList);
        drawerScroll.setBorder(null);
        drawerScroll.setOpaque(false);
        drawerScroll.getViewport().setOpaque(false);
        drawerScroll.getVerticalScrollBar().setUnitIncrement(22);
        drawerScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        card.add(drawerScroll, BorderLayout.CENTER);

        wrap.add(card, BorderLayout.CENTER);
        return wrap;
    }

    private JComponent buildRightHud() {
        JPanel wrap = new TransparentPanel(new BorderLayout());
        rightHudPanel = wrap;
        wrap.setPreferredSize(new Dimension(Theme.px(290), 100));

        JPanel col = new JPanel() {
            @Override public Dimension getPreferredSize() {
                Dimension d = super.getPreferredSize();
                Container p = getParent();
                int pw = (p != null && p.getWidth() > 0) ? p.getWidth() : Theme.px(290);
                return new Dimension(pw, d.height);
            }
        };
        col.setOpaque(false);
        col.setLayout(new BoxLayout(col, BoxLayout.Y_AXIS));
        col.setBorder(BorderFactory.createEmptyBorder(Theme.px(12), Theme.px(10), Theme.px(8), Theme.px(6)));

        rightHeadingLabel = leftLabel("TODAY AT A GLANCE", Font.BOLD, 11f, hudMuted());
        col.add(rightHeadingLabel);
        col.add(Ui.gap(8));

        JPanel grid = new TransparentPanel(new GridLayout(2, 2, Theme.px(8), Theme.px(8)));
        grid.setAlignmentX(Component.LEFT_ALIGNMENT);
        grid.setMaximumSize(new Dimension(Integer.MAX_VALUE, Theme.px(178)));

        cardEmailsVal = new JLabel("0"); cardEmailsSub = new JLabel(" ");
        cardVisaVal = new JLabel("0");   cardVisaSub = new JLabel(" ");
        cardDocsVal = new JLabel("0");   cardDocsSub = new JLabel(" ");
        cardPassVal = new JLabel("0");   cardPassSub = new JLabel(" ");

        grid.add(statCard("Emails due", cardEmailsVal, cardEmailsSub, COL_WARN, () -> app.showList("Today", selectedRawCountryOrNull(), null)));
        grid.add(statCard("Visa ≤ 30 days", cardVisaVal, cardVisaSub, COL_CRIT, () -> app.showList("Visa expiring (30 days)", selectedRawCountryOrNull(), null)));
        grid.add(statCard("Submitted to EMGS", cardDocsVal, cardDocsSub, COL_DONE, () -> app.showList("Submitted to EMGS", selectedRawCountryOrNull(), null)));
        grid.add(statCard("Passport ≤ 6 mo", cardPassVal, cardPassSub, COL_OK, () -> app.showList("Passport expiring (6 months)", selectedRawCountryOrNull(), null)));
        col.add(grid);
        col.add(Ui.gap(14));

        JPanel mh = new TransparentPanel(new BorderLayout(4, 0));
        mh.setAlignmentX(Component.LEFT_ALIGNMENT);
        mh.setMaximumSize(new Dimension(Integer.MAX_VALUE, Theme.px(22)));
        mh.add(leftLabel("Visa expiries", Font.BOLD, 12.5f, hudText()), BorderLayout.WEST);
        mh.add(leftLabel("next 12 mo", Font.PLAIN, 11f, hudMuted()), BorderLayout.EAST);
        col.add(mh);
        col.add(Ui.gap(6));

        miniMonthChart = new MiniMonthChart();
        miniMonthChart.setAlignmentX(Component.LEFT_ALIGNMENT);
        miniMonthChart.setPreferredSize(new Dimension(Theme.px(220), Theme.px(84)));
        miniMonthChart.setMaximumSize(new Dimension(Integer.MAX_VALUE, Theme.px(88)));
        col.add(miniMonthChart);
        col.add(Ui.gap(12));

        JPanel sh = new TransparentPanel(new BorderLayout(4, 0));
        sh.setAlignmentX(Component.LEFT_ALIGNMENT);
        sh.setMaximumSize(new Dimension(Integer.MAX_VALUE, Theme.px(22)));
        sh.add(leftLabel("Application status", Font.BOLD, 12.5f, hudText()), BorderLayout.WEST);
        stageSummaryLabel = leftLabel(" ", Font.PLAIN, 11f, hudMuted());
        sh.add(stageSummaryLabel, BorderLayout.EAST);
        col.add(sh);
        col.add(Ui.gap(6));

        String[][] stages = {
            {"Not yet", "Not yet"},
            {"Collected", "Ready to submit"},
            {"Submitted to EMGS", "Submitted to EMGS"},
            {"EMGS request passport", "EMGS request passport"},
            {"On hold (EMGS issue)", "On hold (EMGS issue)"},
            {"Done", "Renewal done"}
        };
        for (String[] st : stages) {
            StageRow sr = new StageRow(st[0], st[1]);
            stageRows.put(st[0], sr);
            col.add(sr);
            col.add(Ui.gap(2));
        }
        col.add(Box.createVerticalGlue());

        JScrollPane rightScroll = new JScrollPane(col);
        rightScroll.setBorder(BorderFactory.createEmptyBorder());
        rightScroll.setViewportBorder(null);
        rightScroll.setOpaque(false);
        rightScroll.getViewport().setOpaque(false);
        rightScroll.getVerticalScrollBar().setUnitIncrement(18);
        rightScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        rightScroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        wrap.add(rightScroll, BorderLayout.CENTER);
        return wrap;
    }

    private JPanel statCard(String title, JLabel val, JLabel sub, Color accent, Runnable onClick) {
        GlassCard card = new GlassCard(14);
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 10));
        JLabel t = leftLabel(title, Font.PLAIN, 11.5f, hudMuted());
        val.setFont(font(Font.BOLD, 24f));
        val.setForeground(hudText());
        val.setAlignmentX(Component.LEFT_ALIGNMENT);
        sub.setFont(font(Font.PLAIN, 11f));
        sub.setForeground(accent);
        sub.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(t);
        card.add(Ui.gap(2));
        card.add(val);
        card.add(Ui.gap(2));
        card.add(sub);
        Ui.clickable(card, onClick);
        return card;
    }

    private JPanel buildUrgentCard() {
        GlassCard card = new GlassCard(16);
        card.setLayout(new BorderLayout(0, 6));
        card.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
        card.setPreferredSize(new Dimension(Theme.px(420), Theme.px(142)));

        JPanel head = new TransparentPanel(new BorderLayout());
        head.add(leftLabel("MOST URGENT TODAY", Font.BOLD, 10.5f, hudMuted()), BorderLayout.WEST);
        JButton close = new JButton("×");
        close.setFont(font(Font.BOLD, 14f));
        close.setForeground(hudMuted());
        close.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 4));
        close.setContentAreaFilled(false);
        close.setFocusPainted(false);
        close.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        close.addActionListener(e -> { urgentDismissedOn = LocalDate.now(); urgentCard.setVisible(false); });
        head.add(close, BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);

        urgentList = new TransparentPanel();
        urgentList.setLayout(new BoxLayout(urgentList, BoxLayout.Y_AXIS));
        card.add(urgentList, BorderLayout.CENTER);

        seeAllDueBtn = new JButton("See all due today  →");
        seeAllDueBtn.setFont(font(Font.BOLD, 11.5f));
        seeAllDueBtn.setForeground(hudText());
        seeAllDueBtn.setContentAreaFilled(false);
        seeAllDueBtn.setFocusPainted(false);
        seeAllDueBtn.setHorizontalAlignment(SwingConstants.LEFT);
        seeAllDueBtn.setBorder(BorderFactory.createEmptyBorder(2, 0, 0, 0));
        seeAllDueBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        seeAllDueBtn.addActionListener(e -> app.showList("Due today", null, null));
        card.add(seeAllDueBtn, BorderLayout.SOUTH);
        return card;
    }

    private static JLabel plainLeftLabel(String text, int style, float size, Color color) {
        JLabel l = new JLabel();
        l.putClientProperty("html.disable", Boolean.TRUE);
        l.setText(text);
        l.setFont(font(style, size));
        l.setForeground(color);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    private static JLabel leftLabel(String text, int style, float size, Color color) {
        JLabel l = new JLabel(text);
        l.setFont(font(style, size));
        l.setForeground(color);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    private static String toHex(Color c) {
        return String.format("#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue());
    }

    private static int urgencyOf(Student s, int months, LocalDate today) {
        if (Util.finished(s) || Util.complete(s)) return 0;
        if (Util.visaSoon(s, today)) return 3;
        if (Util.emailDue(s, months, today) || Util.readyToStart(s, months, today)
            || Util.hasMissingDocuments(s) || Util.passportSoon(s, today)) return 2;
        return 1;
    }

    private static Color urgencyColor(int u) {
        return switch (u) {
            case 3 -> COL_CRIT;
            case 2 -> COL_WARN;
            case 0 -> COL_DONE;
            default -> COL_OK;
        };
    }

    // ------------------------------------------------------------ data update
    public void update(List<Student> all) {
        this.lastAll = all;
        LocalDate today = LocalDate.now();
        int months = app.store.reminderMonths();

        List<Student> active = new ArrayList<>();
        for (Student s : all) if (!s.archived) active.add(s);

        lastByCode.clear();
        unmappedStudents.clear();
        int emailsDue = 0, readyStart = 0, visaSoon = 0;
        int nCrit = 0, nWarn = 0, nOk = 0, nDone = 0;
        List<Student> dueList = new ArrayList<>();
        int unmappedCount = 0;

        for (Student s : active) {
            boolean eDue = Util.emailDue(s, months, today);
            boolean rStart = Util.readyToStart(s, months, today);
            boolean vSoon = Util.visaSoon(s, today);
            if (eDue) emailsDue++;
            if (rStart) readyStart++;
            if (vSoon) visaSoon++;

            int urg = urgencyOf(s, months, today);
            switch (urg) {
                case 3 -> nCrit++;
                case 2 -> nWarn++;
                case 0 -> nDone++;
                default -> nOk++;
            }

            boolean isDue = eDue || rStart || vSoon;
            if (isDue) dueList.add(s);

            String rawCountry = Util.cleanCountry(s.country);
            CountryGeo.Info geo = CountryGeo.lookup(rawCountry);
            if (geo == null) {
                unmappedCount++;
                unmappedStudents.add(s);
            } else {
                CountryAgg agg = lastByCode.computeIfAbsent(geo.code(), k -> new CountryAgg(geo, rawCountry));
                agg.students.add(s);
                agg.total++;
                if (isDue) agg.due++;
                if (urg > agg.maxUrgency) agg.maxUrgency = urg;
            }
        }

        // Top header & Left overview
        subHeaderLabel.setText("Your data  ·  " + active.size() + " students  ·  " + lastByCode.size() + " countries");
        dateLabel.setText(Util.fmtLong(today));

        int needToday = dueList.size();
        if (needToday > 0) {
            heroLabel.setText("<html><span style='color:#ffa53d'>" + needToday + "</span> "
                + (needToday == 1 ? "student needs" : "students need") + "<br>you today</html>");
        } else {
            heroLabel.setText("<html><span style='color:#3fdca0'>All caught up</span><br>today</html>");
        }

        breakdownLabel.setText("<html>" + emailsDue + " reminder " + (emailsDue == 1 ? "email" : "emails") + " due · "
            + readyStart + " " + (readyStart == 1 ? "renewal" : "renewals") + " ready to start · "
            + visaSoon + " " + (visaSoon == 1 ? "visa" : "visas") + " expired or within 30 days</html>");

        openDueBtn.setVisible(needToday > 0);
        if (unmappedCount > 0) {
            unmappedLabel.setText("<html>!  " + unmappedCount + " student(s) not on the map: country not recognised</html>");
            unmappedPill.setVisible(true);
        } else {
            unmappedPill.setVisible(false);
        }

        legendCounts.get("crit").setText(String.valueOf(nCrit));
        legendCounts.get("warn").setText(String.valueOf(nWarn));
        legendCounts.get("ok").setText(String.valueOf(nOk));
        legendCounts.get("done").setText(String.valueOf(nDone));

        // Most urgent today card (bottom center)
        dueList.sort(Comparator.comparingLong((Student s) -> {
            LocalDate d = Util.asDate(s.visaExpiry);
            return d == null ? Long.MAX_VALUE : ChronoUnit.DAYS.between(today, d);
        }).thenComparing(s -> Util.lower(s.name)));

        urgentList.removeAll();
        int shown = Math.min(3, dueList.size());
        for (int i = 0; i < shown; i++) urgentList.add(buildUrgentRow(dueList.get(i), today, months));
        seeAllDueBtn.setText("See all " + dueList.size() + " due today  →");
        urgentList.revalidate();
        urgentList.repaint();

        // Validate current country selection still exists
        if (selectedCountryCode != null && !lastByCode.containsKey(selectedCountryCode)) {
            selectedCountryCode = null;
            globe.clearFocus();
            leftCards.show(leftCardHost, "overview");
        }

        globe.setCountries(new ArrayList<>(lastByCode.values()));
        refreshScopedPanels();
    }

    /** Updates the right HUD (scoped to selected country or all) and the country student drawer. */
    private void refreshScopedPanels() {
        LocalDate today = LocalDate.now();
        int months = app.store.reminderMonths();

        CountryAgg sel = selectedCountryCode != null ? lastByCode.get(selectedCountryCode) : null;
        List<Student> scope = new ArrayList<>();
        if (sel != null) {
            scope.addAll(sel.students);
            rightHeadingLabel.setText(sel.geo.name().toUpperCase(Locale.ROOT) + " AT A GLANCE");
            urgentCard.setVisible(false);
            populateCountryDrawer(sel, today, months);
        } else {
            for (Student s : lastAll) if (!s.archived) scope.add(s);
            rightHeadingLabel.setText("TODAY AT A GLANCE");
            boolean anyDue = false;
            for (Student s : scope) {
                if (Util.emailDue(s, months, today) || Util.readyToStart(s, months, today) || Util.visaSoon(s, today)) {
                    anyDue = true; break;
                }
            }
            boolean showUrgent = !panelsHidden && !isUrgentDismissed() && anyDue;
            urgentCard.putClientProperty("hasDue", anyDue);
            if (getWidth() > 0) adaptLayoutToWidth(getWidth());
            else urgentCard.setVisible(showUrgent);
        }

        int emailsDue = 0, readyStart = 0, visaSoon = 0, visaExpired = 0, submittedEmgs = 0, passSoon = 0, stillStudying = 0;
        Map<String, Integer> stageCounts = new LinkedHashMap<>();
        for (String st : Util.RENEWAL_STATUSES) stageCounts.put(st, 0);

        for (Student s : scope) {
            boolean fin = Util.finished(s);
            if (Util.emailDue(s, months, today)) emailsDue++;
            if (Util.readyToStart(s, months, today)) readyStart++;
            if (Util.visaSoon(s, today)) {
                visaSoon++;
                LocalDate vd = Util.asDate(s.visaExpiry);
                if (vd != null && vd.isBefore(today)) visaExpired++;
            }
            if (!fin && Util.isSubmitted(s.renewalStatus)) submittedEmgs++;
            if (Util.passportSoon(s, today)) passSoon++;
            if (!fin) {
                stillStudying++;
                String rs = stageCounts.containsKey(s.renewalStatus) ? s.renewalStatus : "Not yet";
                stageCounts.put(rs, stageCounts.get(rs) + 1);
            }
        }

        cardEmailsVal.setText(String.valueOf(emailsDue));
        cardEmailsSub.setText(readyStart + " ready to start");
        cardVisaVal.setText(String.valueOf(visaSoon));
        cardVisaSub.setText(visaExpired > 0 ? visaExpired + " already expired" : "within 30 days");
        cardDocsVal.setText(String.valueOf(submittedEmgs));
        cardDocsSub.setText(submittedEmgs > 0 ? "with EMGS" : "none submitted");
        cardPassVal.setText(String.valueOf(passSoon));
        cardPassSub.setText(passSoon > 0 ? "remind to renew" : "none soon");

        List<int[]> monthsData = new ArrayList<>();
        int y = today.getYear(), m = today.getMonthValue();
        for (int i = 0; i < 12; i++) { monthsData.add(new int[]{y, m, 0}); if (++m > 12) { m = 1; y++; } }
        for (Student s : scope) {
            LocalDate e = Util.asDate(s.visaExpiry);
            if (e == null || Util.complete(s) || Util.finished(s)) continue;
            for (int[] mm : monthsData) if (mm[0] == e.getYear() && mm[1] == e.getMonthValue()) mm[2]++;
        }
        miniMonthChart.setData(monthsData);

        stageSummaryLabel.setText(stillStudying + " still studying");
        int maxStage = 1;
        for (int v : stageCounts.values()) if (v > maxStage) maxStage = v;
        for (Map.Entry<String, StageRow> e : stageRows.entrySet()) {
            e.getValue().setCount(stageCounts.getOrDefault(e.getKey(), 0), maxStage);
        }
    }

    private void populateCountryDrawer(CountryAgg agg, LocalDate today, int months) {
        drawerCountryName.setText(agg.geo.name());
        drawerCountryCode.setText(agg.geo.code());

        int[] uCounts = new int[4];
        for (Student s : agg.students) uCounts[urgencyOf(s, months, today)]++;

        drawerFilterChips.removeAll();
        Object[][] chips = {
            {3, uCounts[3] + " visa expiring", COL_CRIT},
            {2, uCounts[2] + " action needed", COL_WARN},
            {1, uCounts[1] + " on track", COL_OK},
            {0, uCounts[0] + " complete", COL_DONE}
        };
        for (Object[] ch : chips) {
            int u = (int) ch[0];
            if (uCounts[u] == 0 && drawerUrgencyFilter != u) continue;
            drawerFilterChips.add(buildFilterChip(u, (String) ch[1], (Color) ch[2]));
        }
        drawerFilterChips.revalidate();
        drawerFilterChips.repaint();

        List<Student> list = new ArrayList<>();
        for (Student s : agg.students) {
            int u = urgencyOf(s, months, today);
            if (drawerUrgencyFilter == -1 || drawerUrgencyFilter == u) list.add(s);
        }
        list.sort(Comparator.comparingInt((Student s) -> -urgencyOf(s, months, today))
            .thenComparingLong(s -> {
                LocalDate d = Util.asDate(s.visaExpiry);
                return d == null ? Long.MAX_VALUE : ChronoUnit.DAYS.between(today, d);
            })
            .thenComparing(s -> Util.lower(s.name)));

        drawerStudentList.removeAll();
        if (list.isEmpty()) {
            JLabel empty = leftLabel("No students in this category.", Font.PLAIN, 12f, hudMuted());
            empty.setBorder(BorderFactory.createEmptyBorder(14, 4, 14, 4));
            drawerStudentList.add(empty);
        } else {
            for (Student s : list) {
                drawerStudentList.add(buildDrawerStudentRow(s, today, months));
            }
        }
        drawerStudentList.add(Box.createVerticalGlue());
        drawerStudentList.revalidate();
        drawerStudentList.repaint();
    }

    private JComponent buildFilterChip(int urgencyVal, String text, Color dotCol) {
        boolean active = drawerUrgencyFilter == urgencyVal;
        JPanel chip = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 2)) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(active
                    ? new Color(dotCol.getRed(), dotCol.getGreen(), dotCol.getBlue(), 62)
                    : (dark ? new Color(20, 34, 70, 180) : new Color(235, 242, 250, 220)));
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
                g2.setColor(new Color(dotCol.getRed(), dotCol.getGreen(), dotCol.getBlue(), active ? 220 : 120));
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
                g2.dispose();
            }
        };
        chip.setOpaque(false);
        chip.setBorder(BorderFactory.createEmptyBorder(1, 5, 1, 6));
        JLabel lbl = new JLabel("<html><span style='color:" + toHex(dotCol) + "'>●</span>&nbsp;" + escapeHtml(text) + "</html>");
        lbl.setFont(font(active ? Font.BOLD : Font.PLAIN, 10.5f));
        lbl.setForeground(active ? hudText() : hudMuted());
        chip.add(lbl);
        Ui.clickable(chip, () -> {
            drawerUrgencyFilter = (drawerUrgencyFilter == urgencyVal) ? -1 : urgencyVal;
            refreshScopedPanels();
        });
        return chip;
    }

    private JComponent buildDrawerStudentRow(Student s, LocalDate today, int months) {
        int urg = urgencyOf(s, months, today);
        Color ringCol = urgencyColor(urg);

        JPanel row = new JPanel(new BorderLayout(10, 0)) {
            boolean hovered = false;
            {
                addMouseListener(new MouseAdapter() {
                    @Override public void mouseEntered(MouseEvent e) { hovered = true; repaint(); }
                    @Override public void mouseExited(MouseEvent e) { hovered = false; repaint(); }
                });
            }
            @Override protected void paintComponent(Graphics g) {
                if (hovered) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(dark ? new Color(36, 58, 110, 120) : new Color(210, 224, 240, 150));
                    g2.fillRoundRect(0, 1, getWidth() - 1, getHeight() - 2, 10, 10);
                    g2.dispose();
                }
            }
        };
        row.setOpaque(false);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, Theme.px(50)));
        row.setPreferredSize(new Dimension(Theme.px(250), Theme.px(50)));
        row.setBorder(BorderFactory.createEmptyBorder(5, 4, 5, 6));

        // Circular initials avatar
        String initials = initialsOf(s.name);
        JComponent avatar = new JComponent() {
            @Override public Dimension getPreferredSize() { return new Dimension(Theme.px(32), Theme.px(32)); }
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int sz = Math.min(getWidth(), getHeight()) - 2;
                int x = (getWidth() - sz) / 2, y = (getHeight() - sz) / 2;
                g2.setColor(dark ? new Color(16, 28, 58) : new Color(240, 246, 252));
                g2.fillOval(x, y, sz, sz);
                g2.setStroke(new BasicStroke(1.8f));
                g2.setColor(ringCol);
                g2.drawOval(x, y, sz, sz);
                g2.setFont(font(Font.BOLD, 10.5f));
                FontMetrics fm = g2.getFontMetrics();
                g2.setColor(hudText());
                g2.drawString(initials, x + (sz - fm.stringWidth(initials)) / 2, y + (sz + fm.getAscent() - fm.getDescent()) / 2);
                g2.dispose();
            }
        };

        // Name + subtitle
        JPanel info = new JPanel();
        info.setOpaque(false);
        info.setLayout(new BoxLayout(info, BoxLayout.Y_AXIS));
        info.setMinimumSize(new Dimension(0, 0));
        JLabel nameLbl = plainLeftLabel(s.name, Font.BOLD, 12f, hudText());
        nameLbl.setMinimumSize(new Dimension(0, 0));
        String statusText = Util.nz(s.renewalStatus).isEmpty() ? "Not yet" : s.renewalStatus;
        String extra = !Util.nz(s.studyStatus).isEmpty() ? s.studyStatus : Util.dmy(s.visaExpiry);
        String subText = statusText + (extra.isEmpty() ? "" : " · " + extra);
        JLabel subLbl = plainLeftLabel(subText, Font.PLAIN, 10.5f, hudMuted());
        subLbl.setMinimumSize(new Dimension(0, 0));
        info.add(nameLbl);
        info.add(subLbl);

        // Right days pill
        LocalDate vd = Util.asDate(s.visaExpiry);
        String badgeText;
        if (urg == 0) {
            badgeText = "Done";
        } else if (vd != null) {
            long days = ChronoUnit.DAYS.between(today, vd);
            badgeText = days < 0 ? (-days) + "d ago" : days + "d";
        } else {
            badgeText = "—";
        }
        JLabel badge = new JLabel(badgeText, SwingConstants.CENTER);
        badge.setFont(font(Font.BOLD, 10.5f));
        badge.setForeground(ringCol);
        badge.setOpaque(true);
        badge.setBackground(new Color(ringCol.getRed(), ringCol.getGreen(), ringCol.getBlue(), 38));
        badge.setBorder(BorderFactory.createEmptyBorder(2, 7, 2, 7));

        JPanel badgeWrap = new JPanel(new GridBagLayout());
        badgeWrap.setOpaque(false);
        badgeWrap.add(badge);

        row.add(avatar, BorderLayout.WEST);
        row.add(info, BorderLayout.CENTER);
        row.add(badgeWrap, BorderLayout.EAST);

        // Clicking a student jumps to Student list, selects them, and opens their details
        Ui.clickable(row, () -> app.showStudentInList(s));
        return row;
    }

    private static String initialsOf(String name) {
        if (name == null || name.isBlank()) return "?";
        String[] parts = name.trim().split("\\s+");
        if (parts.length == 1) return parts[0].substring(0, Math.min(2, parts[0].length())).toUpperCase(Locale.ROOT);
        return ("" + parts[0].charAt(0) + parts[1].charAt(0)).toUpperCase(Locale.ROOT);
    }

    private JPanel buildUrgentRow(Student s, LocalDate today, int months) {
        JPanel row = new TransparentPanel(new BorderLayout(8, 0));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, Theme.px(26)));
        row.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));

        boolean vSoon = Util.visaSoon(s, today);
        Color dotCol = vSoon ? COL_CRIT : COL_WARN;

        JLabel dot = new JLabel("●");
        dot.setFont(font(Font.BOLD, 11f));
        dot.setForeground(dotCol);

        JLabel nameLbl = new JLabel() {
            @Override public JToolTip createToolTip() {
                JToolTip tip = super.createToolTip();
                tip.putClientProperty("html.disable", Boolean.TRUE);
                return tip;
            }
        };
        nameLbl.putClientProperty("html.disable", Boolean.TRUE);
        nameLbl.setText(s.name);
        nameLbl.setFont(font(Font.BOLD, 12f));
        nameLbl.setForeground(hudText());
        nameLbl.setMinimumSize(new Dimension(0, 0));
        nameLbl.setToolTipText(s.name);

        String reason;
        String badge;
        LocalDate vd = Util.asDate(s.visaExpiry);
        LocalDate rd = Util.reminderDate(s.visaExpiry, months);
        if (vSoon && vd != null) {
            long days = ChronoUnit.DAYS.between(today, vd);
            reason = days < 0 ? "Visa expired" : "Visa expiring";
            badge = days < 0 ? (-days) + "d ago" : "in " + days + "d";
        } else if (Util.readyToStart(s, months, today)) {
            reason = "Renewal ready to start";
            long days = rd != null ? ChronoUnit.DAYS.between(rd, today) : 0;
            badge = days > 0 ? days + "d ago" : "today";
        } else {
            reason = "Reminder email due";
            long days = rd != null ? ChronoUnit.DAYS.between(rd, today) : 0;
            badge = days > 0 ? days + "d ago" : "today";
        }

        JPanel right = new TransparentPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        JLabel rLbl = new JLabel(reason);
        rLbl.setFont(font(Font.PLAIN, 11f));
        rLbl.setForeground(dotCol);
        JLabel bLbl = new JLabel(badge);
        bLbl.setFont(font(Font.BOLD, 10.5f));
        bLbl.setForeground(dotCol);
        bLbl.setOpaque(true);
        bLbl.setBackground(new Color(dotCol.getRed(), dotCol.getGreen(), dotCol.getBlue(), 38));
        bLbl.setBorder(BorderFactory.createEmptyBorder(1, 6, 1, 6));
        right.add(rLbl);
        right.add(bLbl);

        row.add(dot, BorderLayout.WEST);
        row.add(nameLbl, BorderLayout.CENTER);
        row.add(right, BorderLayout.EAST);
        Ui.clickable(row, () -> app.showStudentInList(s));
        return row;
    }

    private void showUnmappedDialog() {
        if (unmappedStudents.isEmpty()) return;
        JDialog d = Ui.dialog(app.frame, "Students not on the map (" + unmappedStudents.size() + ")", 560, 420);
        JPanel body = new JPanel();
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setOpaque(false);
        body.add(Ui.label("These students have a blank or unrecognised country. Click a student to view or edit their country:", Font.PLAIN, 12.5f, MUTED));
        body.add(Ui.gap(10));
        for (Student s : unmappedStudents) {
            JPanel row = new JPanel(new BorderLayout(10, 0));
            row.setBackground(CARD);
            row.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER),
                BorderFactory.createEmptyBorder(8, 12, 8, 12)));
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 52));
            String cText = Util.cleanCountry(s.country).isEmpty() ? "(blank)" : Util.cleanCountry(s.country);
            JLabel left = Ui.label(s.name + (s.studentId.isEmpty() ? "" : "  ·  " + s.studentId), Font.BOLD, 13f, TEXT);
            left.putClientProperty("html.disable", Boolean.TRUE);
            left.setMinimumSize(new Dimension(0, 0));
            JLabel right = Ui.label("Country: " + cText, Font.PLAIN, 12f, AMBER);
            right.putClientProperty("html.disable", Boolean.TRUE);
            row.add(left, BorderLayout.CENTER);
            row.add(right, BorderLayout.EAST);
            Ui.clickable(row, () -> { d.dispose(); app.showStudentInList(s); });
            body.add(row);
            body.add(Ui.gap(6));
        }
        JScrollPane sp = Ui.scroll(body);
        sp.setBorder(null);
        sp.getViewport().setBackground(BG);
        Ui.dialogBody(d, sp, Ui.button("Close", d::dispose));
        d.setVisible(true);
    }

    private static String escapeHtml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    // ------------------------------------------------------------ helper UI components
    private static final class TransparentPanel extends JPanel {
        TransparentPanel() { setOpaque(false); }
        TransparentPanel(LayoutManager lm) { super(lm); setOpaque(false); }
        @Override public boolean contains(int x, int y) {
            for (Component c : getComponents()) {
                if (!c.isVisible()) continue;
                Point p = SwingUtilities.convertPoint(this, x, y, c);
                if (c.contains(p.x, p.y)) return true;
            }
            return false;
        }
    }

    private static final class GlassCard extends JPanel {
        private final int radius;
        GlassCard(int radius) { this.radius = radius; setOpaque(false); }
        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(hudCardBg());
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, radius, radius);
            g2.setColor(hudCardBorder());
            g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, radius, radius);
            g2.dispose();
        }
    }

    private final class StageRow extends JPanel {
        private final JLabel countLbl;
        private int count = 0, max = 1;
        StageRow(String label, String filterTarget) {
            super(new BorderLayout(6, 0));
            setOpaque(false);
            setAlignmentX(Component.LEFT_ALIGNMENT);
            setMaximumSize(new Dimension(Integer.MAX_VALUE, Theme.px(21)));
            JLabel name = new JLabel(label);
            name.setFont(font(Font.PLAIN, 11f));
            name.setForeground(hudMuted());
            name.setPreferredSize(new Dimension(Theme.px(110), Theme.px(18)));

            JComponent bar = new JComponent() {
                @Override protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    int y = getHeight() / 2 - 2, w = getWidth();
                    g2.setColor(dark ? new Color(255, 255, 255, 26) : new Color(30, 50, 80, 26));
                    g2.fillRoundRect(0, y, w, 4, 4, 4);
                    if (count > 0) {
                        int fw = Math.max(4, (int) Math.round(w * (double) count / Math.max(1, max)));
                        g2.setColor(COL_WARN);
                        g2.fillRoundRect(0, y, fw, 4, 4, 4);
                    }
                    g2.dispose();
                }
            };

            countLbl = new JLabel("0", SwingConstants.RIGHT);
            countLbl.setFont(font(Font.BOLD, 11f));
            countLbl.setForeground(hudText());
            countLbl.setPreferredSize(new Dimension(Theme.px(32), Theme.px(18)));

            add(name, BorderLayout.WEST);
            add(bar, BorderLayout.CENTER);
            add(countLbl, BorderLayout.EAST);
            Ui.clickable(this, () -> app.showList(filterTarget, selectedRawCountryOrNull(), null));
        }

        void setCount(int c, int m) {
            this.count = c;
            this.max = Math.max(1, m);
            countLbl.setText(String.valueOf(c));
            repaint();
        }
    }

    private final class MiniMonthChart extends JPanel {
        private List<int[]> data = List.of();
        private final List<Rectangle> bars = new ArrayList<>();
        private int hover = -1;

        MiniMonthChart() {
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseMotionListener(new MouseMotionAdapter() {
                @Override public void mouseMoved(MouseEvent e) {
                    int h = hit(e.getPoint());
                    if (h != hover) { hover = h; repaint(); }
                }
            });
            addMouseListener(new MouseAdapter() {
                @Override public void mouseExited(MouseEvent e) { hover = -1; repaint(); }
                @Override public void mouseClicked(MouseEvent e) {
                    int h = hit(e.getPoint());
                    if (h >= 0 && h < data.size()) {
                        String mName = Util.MONTHS[data.get(h)[1] - 1];
                        app.showList(mName + " renewals", selectedRawCountryOrNull(), null);
                    }
                }
            });
        }

        void setData(List<int[]> d) { this.data = d; repaint(); }

        private int hit(Point p) {
            for (int i = 0; i < bars.size(); i++) if (bars.get(i).contains(p)) return i;
            return -1;
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            bars.clear();
            if (data.isEmpty()) { g2.dispose(); return; }
            int w = getWidth(), h = getHeight();
            int n = data.size();
            int max = 1;
            for (int[] mm : data) if (mm[2] > max) max = mm[2];
            double slot = (double) w / n;
            int barW = Math.max(6, (int) Math.round(slot) - 6);
            int topPad = 14, botPad = 18;
            int avail = Math.max(14, h - topPad - botPad);

            g2.setFont(font(Font.PLAIN, slot < 20 ? 8.5f : 9.5f));
            FontMetrics fm = g2.getFontMetrics();
            for (int i = 0; i < n; i++) {
                int cnt = data.get(i)[2];
                int cx = (int) Math.round((i + 0.5) * slot);
                int bh = cnt == 0 ? 3 : Math.max(6, (int) Math.round(avail * (double) cnt / max));
                int bx = cx - barW / 2;
                int by = topPad + avail - bh;
                Color c = i < 2 ? COL_CRIT : (i == 2 ? COL_WARN : (dark ? col("#394b75") : col("#7b96b8")));
                if (i == hover) c = c.brighter();
                g2.setColor(c);
                g2.fillRoundRect(bx, by, barW, bh, 4, 4);
                bars.add(new Rectangle(bx - 2, topPad, barW + 4, avail + botPad));

                if (cnt > 0) {
                    String s = String.valueOf(cnt);
                    g2.setColor(hudText());
                    g2.drawString(s, cx - fm.stringWidth(s) / 2, by - 3);
                }
                String ml = Util.MONTHS[data.get(i)[1] - 1].substring(0, 3);
                g2.setColor(hudMuted());
                g2.drawString(ml, cx - fm.stringWidth(ml) / 2, h - 4);
            }
            g2.dispose();
        }
    }

    // ------------------------------------------------------------ country aggregate
    private static final class CountryAgg {
        final CountryGeo.Info geo;
        final String rawLabel;
        final List<Student> students = new ArrayList<>();
        int total = 0;
        int due = 0;
        int maxUrgency = 1;

        CountryAgg(CountryGeo.Info geo, String rawLabel) {
            this.geo = geo;
            this.rawLabel = rawLabel;
        }

        Color color() { return urgencyColor(maxUrgency); }
    }

    // ------------------------------------------------------------ Interactive 3D Globe
    private final class GlobeCanvas extends JPanel {
        private static BufferedImage TEX_IMG;
        private static int[] TEX_RGB;
        private static int TEX_W, TEX_H;
        private static boolean texLoaded = false;
        private static List<float[]> BORDER_LINES;
        private static List<float[]> BORDER_LATLNG;
        private static boolean bordersLoaded = false;

        private boolean flatMode = false;
        private double flatPanX = 0, flatPanY = 0;
        private BufferedImage flatCache;
        private int flatCacheW = -1, flatCacheH = -1;
        private boolean flatCacheDark = false;

        private List<CountryAgg> countries = List.of();
        private final List<PillHit> pillHits = new ArrayList<>();
        private PillHit hoveredPill = null;

        private double camLat = Math.toRadians(16.0);
        private double camLng = Math.toRadians(58.0);
        private double velLat = 0, velLng = 0;
        private double zoomFactor = 1.0;

        // Cache keys so stationary globe renders once at full HD and reuses buffer
        private double cachedLat = Double.NaN, cachedLng = Double.NaN;
        private int cachedBufSize = -1;
        private boolean cachedDark = false;

        // Smooth fly-to animation target
        private String focusedCode = null;
        private boolean flying = false;
        private double flyStartLat, flyStartLng, flyStartZoom;
        private double flyTargetLat, flyTargetLng, flyTargetZoom;
        private double flyProgress = 1.0;

        private boolean dragging = false;
        private int lastMouseX, lastMouseY;
        private long lastDragRepaintMs = 0;
        private double animTime = 0;
        private BufferedImage bgCache;
        private int bgCacheW = -1, bgCacheH = -1;
        private boolean bgCacheDark = false;

        private final double[] starX = new double[140];
        private final double[] starY = new double[140];
        private final float[] starA = new float[140];

        private BufferedImage sphereImg;
        private int[] spherePixels;
        private int lutSize = -1;
        private float[] lutNx, lutNy, lutNz, lutEdgeAlpha;

        private final javax.swing.Timer timer;

        GlobeCanvas() {
            setOpaque(true);
            ensureTextureLoaded();
            ensureBordersLoaded();

            Random rnd = new Random(42);
            for (int i = 0; i < starX.length; i++) {
                starX[i] = rnd.nextDouble();
                starY[i] = rnd.nextDouble();
                starA[i] = 0.2f + rnd.nextFloat() * 0.65f;
            }

            addMouseListener(new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) {
                    if (SwingUtilities.isLeftMouseButton(e)) {
                        dragging = true;
                        flying = false;
                        lastMouseX = e.getX();
                        lastMouseY = e.getY();
                        velLat = 0; velLng = 0;
                    }
                }
                @Override public void mouseReleased(MouseEvent e) {
                    dragging = false;
                    repaint();
                }
                @Override public void mouseClicked(MouseEvent e) {
                    PillHit hit = findPill(e.getX(), e.getY());
                    if (hit != null) {
                        selectCountry(hit.agg);
                    }
                }
                @Override public void mouseExited(MouseEvent e) {
                    if (hoveredPill != null) { hoveredPill = null; setToolTipText(null); repaint(); }
                }
            });

            addMouseMotionListener(new MouseMotionAdapter() {
                @Override public void mouseDragged(MouseEvent e) {
                    if (!dragging) return;
                    int dx = e.getX() - lastMouseX;
                    int dy = e.getY() - lastMouseY;
                    lastMouseX = e.getX();
                    lastMouseY = e.getY();
                    if (flatMode) {
                        flatPanX += dx;
                        flatPanY += dy;
                    } else {
                        double sens = 0.0055 / Math.sqrt(zoomFactor);
                        velLng = -dx * sens;
                        velLat = dy * sens;
                        camLng += velLng;
                        camLat = clamp(camLat + velLat, Math.toRadians(-68), Math.toRadians(68));
                    }
                    long now = System.currentTimeMillis();
                    if (now - lastDragRepaintMs >= 33) {
                        lastDragRepaintMs = now;
                        repaint();
                    }
                }
                @Override public void mouseMoved(MouseEvent e) {
                    PillHit hit = findPill(e.getX(), e.getY());
                    if (hit != hoveredPill) {
                        hoveredPill = hit;
                        if (hit != null) {
                            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                            String dueStr = hit.agg.due > 0 ? " · " + hit.agg.due + " due today" : "";
                            setToolTipText(hit.agg.geo.name() + " (" + hit.agg.geo.code() + ") — "
                                + Util.plural(hit.agg.total, "student") + dueStr + "  (click to inspect)");
                        } else {
                            setCursor(Cursor.getPredefinedCursor(Cursor.DEFAULT_CURSOR));
                            setToolTipText(null);
                        }
                        repaint();
                    }
                }
            });

            addMouseWheelListener(e -> {
                flying = false;
                double factor = e.getWheelRotation() < 0 ? 1.08 : 0.92;
                zoomFactor = clamp(zoomFactor * factor, 0.72, 2.4);
                repaint();
            });

            timer = new javax.swing.Timer(45, e -> tick());
            timer.start();
        }

        boolean isFlatMode() { return flatMode; }

        void setFlatMode(boolean flat) {
            this.flatMode = flat;
            this.flatPanX = 0;
            this.flatPanY = 0;
            if (!flat) {
                this.zoomFactor = focusedCode != null ? 1.38 : 1.0;
            } else {
                this.zoomFactor = 1.0;
                this.flying = false;
            }
            repaint();
        }

        void focusOn(String code, double latDeg, double lngDeg, double targetZoom) {
            focusedCode = code;
            if (flatMode) {
                repaint();
                return;
            }
            flyStartLat = camLat;
            flyStartLng = camLng;
            flyStartZoom = zoomFactor;
            // Frame slightly between country and Kuala Lumpur if close, otherwise center on country
            flyTargetLat = clamp(Math.toRadians(latDeg), Math.toRadians(-58), Math.toRadians(58));
            double tLng = Math.toRadians(lngDeg);
            // Shortest angular path around the sphere
            double diff = tLng - camLng;
            while (diff > Math.PI) diff -= Math.PI * 2;
            while (diff < -Math.PI) diff += Math.PI * 2;
            flyTargetLng = camLng + diff;
            flyTargetZoom = targetZoom;
            flyProgress = 0.0;
            flying = true;
            velLat = 0; velLng = 0;
        }

        void clearFocus() {
            focusedCode = null;
            if (flatMode) {
                repaint();
                return;
            }
            flyStartLat = camLat;
            flyStartLng = camLng;
            flyStartZoom = zoomFactor;
            flyTargetLat = camLat;
            flyTargetLng = camLng;
            flyTargetZoom = 1.0;
            flyProgress = 0.0;
            flying = true;
        }

        void setAnimating(boolean on) {
            if (on) { if (!timer.isRunning()) timer.start(); }
            else { if (timer.isRunning()) timer.stop(); }
        }

        void stopTimer() { timer.stop(); }

        void setCountries(List<CountryAgg> list) {
            this.countries = list;
            repaint();
        }

        private void tick() {
            boolean fast = dragging || flying || Math.abs(velLng) > 0.0005 || Math.abs(velLat) > 0.0005;
            int desiredDelay = fast ? 35 : 120;
            if (timer.getDelay() != desiredDelay) timer.setDelay(desiredDelay);
            animTime += desiredDelay / 1000.0;
            if (flying) {
                flyProgress = Math.min(1.0, flyProgress + 0.055);
                double k = 1.0 - Math.pow(1.0 - flyProgress, 3.0); // cubic ease-out
                camLat = flyStartLat + (flyTargetLat - flyStartLat) * k;
                camLng = flyStartLng + (flyTargetLng - flyStartLng) * k;
                zoomFactor = flyStartZoom + (flyTargetZoom - flyStartZoom) * k;
                if (flyProgress >= 1.0) flying = false;
            } else if (!dragging) {
                if (Math.abs(velLng) > 0.0002 || Math.abs(velLat) > 0.0002) {
                    camLng += velLng;
                    camLat = clamp(camLat + velLat, Math.toRadians(-68), Math.toRadians(68));
                    velLng *= 0.90;
                    velLat *= 0.90;
                } else if (hoveredPill == null && focusedCode == null) {
                    camLng += 0.0040;
                }
            }
            if (!flying) {
                if (camLng > Math.PI) camLng -= Math.PI * 2;
                if (camLng < -Math.PI) camLng += Math.PI * 2;
            }
            repaint();
        }

        private PillHit findPill(int x, int y) {
            for (int i = pillHits.size() - 1; i >= 0; i--) {
                if (pillHits.get(i).bounds.contains(x, y)) return pillHits.get(i);
            }
            return null;
        }

        private static synchronized void ensureTextureLoaded() {
            if (texLoaded) return;
            texLoaded = true;
            try (InputStream in = GlobeCanvas.class.getResourceAsStream("/earth_day.jpg")) {
                if (in != null) {
                    BufferedImage raw = ImageIO.read(in);
                    if (raw != null) {
                        int tw = raw.getWidth(), th = raw.getHeight();
                        BufferedImage img = new BufferedImage(tw, th, BufferedImage.TYPE_INT_RGB);
                        Graphics2D g = img.createGraphics();
                        g.drawImage(raw, 0, 0, null);
                        g.dispose();
                        TEX_IMG = img;
                        TEX_W = tw; TEX_H = th;
                        TEX_RGB = ((DataBufferInt) img.getRaster().getDataBuffer()).getData();
                    }
                }
            } catch (Exception ignored) { }
        }

        private static synchronized void ensureBordersLoaded() {
            if (bordersLoaded) return;
            bordersLoaded = true;
            List<float[]> lines = new ArrayList<>();
            List<float[]> llLines = new ArrayList<>();
            try (InputStream in = GlobeCanvas.class.getResourceAsStream("/borders.txt")) {
                if (in != null) {
                    try (java.io.BufferedReader br = new java.io.BufferedReader(
                            new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = br.readLine()) != null) {
                            if (line.isBlank()) continue;
                            String[] pts = line.split(";");
                            if (pts.length < 2) continue;
                            float[] xyz = new float[pts.length * 3];
                            float[] ll = new float[pts.length * 2];
                            int k = 0, m = 0;
                            for (String pt : pts) {
                                int comma = pt.indexOf(',');
                                if (comma < 0) continue;
                                double latDeg = Double.parseDouble(pt.substring(0, comma));
                                double lngDeg = Double.parseDouble(pt.substring(comma + 1));
                                ll[m++] = (float) latDeg;
                                ll[m++] = (float) lngDeg;
                                double lat = Math.toRadians(latDeg);
                                double lng = Math.toRadians(lngDeg);
                                double cl = Math.cos(lat);
                                xyz[k++] = (float) (cl * Math.sin(lng));
                                xyz[k++] = (float) Math.sin(lat);
                                xyz[k++] = (float) (cl * Math.cos(lng));
                            }
                            if (k >= 6) {
                                lines.add(k == xyz.length ? xyz : Arrays.copyOf(xyz, k));
                                llLines.add(m == ll.length ? ll : Arrays.copyOf(ll, m));
                            }
                        }
                    }
                }
            } catch (Exception ignored) { }
            BORDER_LINES = lines;
            BORDER_LATLNG = llLines;
        }

        private void ensureLut(int size) {
            if (lutSize == size && sphereImg != null) return;
            lutSize = size;
            sphereImg = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
            spherePixels = ((DataBufferInt) sphereImg.getRaster().getDataBuffer()).getData();
            int total = size * size;
            lutNx = new float[total];
            lutNy = new float[total];
            lutNz = new float[total];
            lutEdgeAlpha = new float[total];
            float half = (size - 1) * 0.5f;
            float invHalf = 1f / half;
            for (int py = 0; py < size; py++) {
                float ny = (half - py) * invHalf;
                for (int px = 0; px < size; px++) {
                    float nx = (px - half) * invHalf;
                    float r2 = nx * nx + ny * ny;
                    int idx = py * size + px;
                    if (r2 <= 1.0f) {
                        lutNx[idx] = nx;
                        lutNy[idx] = ny;
                        lutNz[idx] = (float) Math.sqrt(Math.max(0f, 1.0f - r2));
                        float dist = (float) Math.sqrt(r2);
                        float edge = (1.0f - dist) * half;
                        lutEdgeAlpha[idx] = edge >= 1.2f ? 1.0f : Math.max(0f, edge / 1.2f);
                    } else {
                        lutEdgeAlpha[idx] = 0f;
                    }
                }
            }
        }

        private void renderSphere(int size) {
            if (sphereImg != null && cachedBufSize == size && cachedDark == dark
                    && Math.abs(cachedLat - camLat) < 1e-6 && Math.abs(cachedLng - camLng) < 1e-6) {
                return;
            }
            cachedBufSize = size;
            cachedDark = dark;
            cachedLat = camLat;
            cachedLng = camLng;

            ensureLut(size);
            double cosLat = Math.cos(camLat), sinLat = Math.sin(camLat);
            double cosLng = Math.cos(camLng), sinLng = Math.sin(camLng);

            double sunX = 0.42, sunY = 0.34, sunZ = 0.84;
            double sunLen = Math.sqrt(sunX * sunX + sunY * sunY + sunZ * sunZ);
            sunX /= sunLen; sunY /= sunLen; sunZ /= sunLen;

            boolean isDark = dark;
            int[] tex = TEX_RGB;
            int tw = TEX_W, th = TEX_H;
            double invTwoPi = 1.0 / (2.0 * Math.PI);
            double invPi = 1.0 / Math.PI;

            int total = size * size;
            for (int idx = 0; idx < total; idx++) {
                float alpha = lutEdgeAlpha[idx];
                if (alpha <= 0f) { spherePixels[idx] = 0; continue; }

                double nx = lutNx[idx], ny = lutNy[idx], nz = lutNz[idx];
                double wy = ny * cosLat + nz * sinLat;
                double z1 = -ny * sinLat + nz * cosLat;
                double wx = nx * cosLng + z1 * sinLng;
                double wz = -nx * sinLng + z1 * cosLng;

                double r, g, b;
                if (tex != null) {
                    double u = (Math.atan2(wx, wz) + Math.PI) * invTwoPi;
                    double v = Math.acos(clamp(wy, -1.0, 1.0)) * invPi;

                    // Bilinear texture filtering for smooth, crisp detail when zoomed in
                    double fx = u * tw - 0.5;
                    double fy = v * th - 0.5;
                    int x0 = (int) Math.floor(fx);
                    int y0 = (int) Math.floor(fy);
                    double txFrac = fx - x0;
                    double tyFrac = fy - y0;
                    int x0w = ((x0 % tw) + tw) % tw;
                    int x1w = (x0w + 1) % tw;
                    int y0c = y0 < 0 ? 0 : (y0 >= th ? th - 1 : y0);
                    int y1c = (y0 + 1) < 0 ? 0 : ((y0 + 1) >= th ? th - 1 : (y0 + 1));

                    int row0 = y0c * tw, row1 = y1c * tw;
                    int c00 = tex[row0 + x0w], c10 = tex[row0 + x1w];
                    int c01 = tex[row1 + x0w], c11 = tex[row1 + x1w];

                    double w00 = (1.0 - txFrac) * (1.0 - tyFrac);
                    double w10 = txFrac * (1.0 - tyFrac);
                    double w01 = (1.0 - txFrac) * tyFrac;
                    double w11 = txFrac * tyFrac;

                    r = ((c00 >> 16) & 0xff) * w00 + ((c10 >> 16) & 0xff) * w10 + ((c01 >> 16) & 0xff) * w01 + ((c11 >> 16) & 0xff) * w11;
                    g = ((c00 >> 8) & 0xff) * w00 + ((c10 >> 8) & 0xff) * w10 + ((c01 >> 8) & 0xff) * w01 + ((c11 >> 8) & 0xff) * w11;
                    b = (c00 & 0xff) * w00 + (c10 & 0xff) * w10 + (c01 & 0xff) * w01 + (c11 & 0xff) * w11;

                    // Richer ocean blue & slightly crisper landmass contrast
                    if (b > r + 10 && b > g) {
                        r *= 0.80;
                        g *= 0.92;
                        b = Math.min(255.0, b * 1.18);
                    } else {
                        r = clamp((r - 128.0) * 1.12 + 128.0, 0, 255);
                        g = clamp((g - 128.0) * 1.12 + 128.0, 0, 255);
                        b = clamp((b - 128.0) * 1.08 + 128.0, 0, 255);
                    }
                } else {
                    r = 24; g = 62; b = 128;
                }

                double ndl = nx * sunX + ny * sunY + nz * sunZ;
                double lit = isDark ? (0.46 + 0.76 * Math.max(0.0, ndl)) : (0.60 + 0.50 * Math.max(0.0, ndl));

                double fresnel = Math.pow(1.0 - nz, 2.5);
                double rimR = isDark ? 56.0 : 95.0;
                double rimG = isDark ? 128.0 : 155.0;
                double rimB = isDark ? 255.0 : 225.0;
                double rimStrength = isDark ? 0.82 : 0.42;

                int fr = (int) clamp(r * lit + rimR * fresnel * rimStrength, 0, 255);
                int fg = (int) clamp(g * lit + rimG * fresnel * rimStrength, 0, 255);
                int fb = (int) clamp(b * lit + rimB * fresnel * rimStrength, 0, 255);
                int fa = alpha >= 0.999f ? 255 : (int) (alpha * 255f);

                spherePixels[idx] = (fa << 24) | (fr << 16) | (fg << 8) | fb;
            }
        }

        private double[] latLngToWorld(double latDeg, double lngDeg) {
            double lat = Math.toRadians(latDeg), lng = Math.toRadians(lngDeg);
            double cl = Math.cos(lat);
            return new double[]{cl * Math.sin(lng), Math.sin(lat), cl * Math.cos(lng)};
        }

        private double[] worldToView(double wx, double wy, double wz) {
            double cosLat = Math.cos(camLat), sinLat = Math.sin(camLat);
            double cosLng = Math.cos(camLng), sinLng = Math.sin(camLng);
            double x1 = wx * cosLng - wz * sinLng;
            double z1 = wx * sinLng + wz * cosLng;
            double vx = x1;
            double vy = wy * cosLat - z1 * sinLat;
            double vz = wy * sinLat + z1 * cosLat;
            return new double[]{vx, vy, vz};
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB);

            int w = getWidth(), h = getHeight();
            double cx = w * 0.5;
            double cy = h * 0.48;
            double baseR = Math.min(w * 0.24, h * 0.34);
            double radius = Math.max(100, baseR * zoomFactor);

            // 1 & 2. Cached space/atlas background + coordinate grid (avoids per-frame GPU radial gradient fill)
            if (bgCache == null || bgCacheW != w || bgCacheH != h || bgCacheDark != dark) {
                bgCacheW = w; bgCacheH = h; bgCacheDark = dark;
                BufferedImage bg = new BufferedImage(Math.max(1, w), Math.max(1, h), BufferedImage.TYPE_INT_RGB);
                Graphics2D bg2 = bg.createGraphics();
                Paint bgPaint = new RadialGradientPaint(
                    new Point2D.Double(cx, cy), (float) Math.max(w, h) * 0.65f,
                    new float[]{0f, 0.55f, 1f},
                    dark
                        ? new Color[]{col("#0d1b44"), col("#070f28"), col("#040815")}
                        : new Color[]{col("#f4f8fc"), col("#e4edf7"), col("#d5e2f0")}
                );
                bg2.setPaint(bgPaint);
                bg2.fillRect(0, 0, w, h);
                bg2.setColor(dark ? new Color(70, 110, 195, 18) : new Color(90, 120, 160, 22));
                int step = 48;
                for (int x = step; x < w; x += step) bg2.drawLine(x, 0, x, h);
                for (int y = step; y < h; y += step) bg2.drawLine(0, y, w, y);
                bg2.dispose();
                bgCache = bg;
            }
            g2.drawImage(bgCache, 0, 0, null);

            // 3. Stars (dark mode)
            if (dark) {
                for (int i = 0; i < starX.length; i++) {
                    float tw = (float) (0.55 + 0.45 * Math.sin(animTime * 1.4 + i * 2.1));
                    int a = (int) clamp(starA[i] * tw * 190, 15, 220);
                    g2.setColor(new Color(200, 220, 255, a));
                    int sx = (int) (starX[i] * w), sy = (int) (starY[i] * h);
                    int sz = (i % 7 == 0) ? 2 : 1;
                    g2.fillOval(sx, sy, sz, sz);
                }
            }

            if (flatMode) {
                paintFlatMap(g2, w, h);
                g2.dispose();
                return;
            }

            // 4. Outer atmospheric halo
            float haloR = (float) (radius * 1.24);
            Paint halo = new RadialGradientPaint(
                new Point2D.Double(cx, cy), haloR,
                new float[]{0.72f, 0.84f, 1.0f},
                dark
                    ? new Color[]{new Color(50, 118, 255, 125), new Color(40, 102, 245, 58), new Color(25, 70, 200, 0)}
                    : new Color[]{new Color(80, 145, 225, 65), new Color(110, 165, 230, 22), new Color(110, 165, 230, 0)}
            );
            g2.setPaint(halo);
            g2.fill(new Ellipse2D.Double(cx - haloR, cy - haloR, haloR * 2, haloR * 2));

            // 5. Textured 3D Earth sphere (adaptive HD: full 1024px when steady/focused, smooth while rotating/dragging)
            boolean activeDrag = dragging || flying || Math.abs(velLng) > 0.0005 || Math.abs(velLat) > 0.0005;
            boolean autoSpin = !activeDrag && hoveredPill == null && focusedCode == null;
            int maxBuf = activeDrag ? 520 : (autoSpin ? 640 : 1024);
            int bufSize = (int) clamp(Math.round(radius * 2), 240, maxBuf);
            renderSphere(bufSize);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.drawImage(sphereImg, (int) Math.round(cx - radius), (int) Math.round(cy - radius),
                (int) Math.round(radius * 2), (int) Math.round(radius * 2), null);

            // 5b. Crisp anti-aliased vector country borders & coastlines on the sphere
            drawBorders(g2, cx, cy, radius);

            // 6. Animated 3D arcs to configured university campus hub
            double hubLat = app.store.uniLat(), hubLng = app.store.uniLng();
            double[] hubW = latLngToWorld(hubLat, hubLng);
            int arcIdx = 0;
            CountryAgg focusedAgg = null;
            for (CountryAgg agg : countries) {
                if (focusedCode != null && focusedCode.equals(agg.geo.code())) { focusedAgg = agg; continue; }
                if (Math.hypot(agg.geo.lat() - hubLat, agg.geo.lng() - hubLng) < 2.0) continue;
                if (arcIdx > 36 && agg.due == 0) continue;
                drawArc(g2, agg, hubW, cx, cy, radius, arcIdx++, false);
            }
            if (focusedAgg != null && Math.hypot(focusedAgg.geo.lat() - hubLat, focusedAgg.geo.lng() - hubLng) >= 2.0) {
                drawArc(g2, focusedAgg, hubW, cx, cy, radius, 0, true);
            }

            // 7. University Hub glow dot + pill when country focused
            double[] hubV = worldToView(hubW[0], hubW[1], hubW[2]);
            if (hubV[2] > 0.05) {
                double hx = cx + hubV[0] * radius;
                double hy = cy - hubV[1] * radius;
                g2.setColor(new Color(255, 210, 63, 85));
                g2.fill(new Ellipse2D.Double(hx - 11, hy - 11, 22, 22));
                g2.setColor(COL_HUB);
                g2.fill(new Ellipse2D.Double(hx - 4, hy - 4, 8, 8));

                if (focusedCode != null) {
                    String hubTxt = app.store.uniHubLabel();
                    g2.setFont(font(Font.BOLD, 11f));
                    FontMetrics fm = g2.getFontMetrics();
                    int bw = fm.stringWidth(hubTxt) + 20, bh = 24;
                    int bx = (int) Math.round(hx - bw / 2.0);
                    int by = (int) Math.round(hy - bh - 12);
                    g2.setColor(COL_HUB);
                    g2.fillRoundRect(bx, by, bw, bh, 12, 12);
                    g2.setColor(col("#1a1400"));
                    g2.drawString(hubTxt, bx + 10, by + (bh + fm.getAscent() - fm.getDescent()) / 2);
                }
            }

            // 8. Country pills (with focused country highlighted on top)
            drawCountryPills(g2, cx, cy, radius);

            g2.dispose();
        }

        private BufferedImage getFlatMapCache(int mw, int mh) {
            if (flatCache != null && flatCacheW == mw && flatCacheH == mh && flatCacheDark == dark) {
                return flatCache;
            }
            flatCacheW = mw;
            flatCacheH = mh;
            flatCacheDark = dark;
            BufferedImage img = new BufferedImage(mw, mh, BufferedImage.TYPE_INT_RGB);
            Graphics2D mg = img.createGraphics();
            mg.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            mg.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            if (TEX_IMG != null) {
                mg.drawImage(TEX_IMG, 0, 0, mw, mh, null);
                mg.setColor(dark ? new Color(6, 14, 34, 72) : new Color(255, 255, 255, 28));
                mg.fillRect(0, 0, mw, mh);
            } else {
                mg.setColor(dark ? col("#0c1d3e") : col("#cfe0f2"));
                mg.fillRect(0, 0, mw, mh);
            }
            if (BORDER_LATLNG != null) {
                mg.setColor(dark ? new Color(165, 210, 255, 85) : new Color(25, 55, 95, 78));
                mg.setStroke(new BasicStroke(0.9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                Path2D.Double bp = new Path2D.Double();
                for (float[] ll : BORDER_LATLNG) {
                    boolean open = false;
                    double prevX = 0;
                    for (int i = 0; i < ll.length; i += 2) {
                        double px = ((ll[i + 1] + 180.0) / 360.0) * mw;
                        double py = ((90.0 - ll[i]) / 180.0) * mh;
                        if (!open || Math.abs(px - prevX) > mw * 0.4) { bp.moveTo(px, py); open = true; }
                        else bp.lineTo(px, py);
                        prevX = px;
                    }
                }
                mg.draw(bp);
            }
            mg.dispose();
            flatCache = img;
            return flatCache;
        }

        /** 2D Flat World Map mode (toggled via the 2D Map / 3D Globe button). */
        private void paintFlatMap(Graphics2D g2, int w, int h) {
            int leftW = (leftCardHost != null && leftCardHost.isVisible() && leftCardHost.getWidth() > 0) ? leftCardHost.getWidth() : 0;
            int rightW = (rightHudPanel != null && rightHudPanel.isVisible() && rightHudPanel.getWidth() > 0) ? rightHudPanel.getWidth() : 0;
            double availW = Math.max(220, w - leftW - rightW - Theme.px(64));
            double availH = Math.max(180, h - Theme.px(210));
            double mapW = Math.min(availW, availH * 2.0) * zoomFactor;
            double mapH = mapW * 0.5;
            double mx = (w - mapW) * 0.5 + flatPanX;
            double my = (h - mapH) * 0.48 + flatPanY;

            Shape oldClip = g2.getClip();
            RoundRectangle2D frameRect = new RoundRectangle2D.Double(mx, my, mapW, mapH, 18, 18);
            g2.setClip(frameRect);

            int imw = Math.max(160, (int) Math.round(mapW));
            int imh = Math.max(80, (int) Math.round(mapH));
            g2.drawImage(getFlatMapCache(imw, imh), (int) Math.round(mx), (int) Math.round(my), null);

            // Animated quadratic arcs to configured University Hub
            double hubLat = app.store.uniLat(), hubLng = app.store.uniLng();
            double hx = mx + ((hubLng + 180.0) / 360.0) * mapW;
            double hy = my + ((90.0 - hubLat) / 180.0) * mapH;

            int arcIdx = 0;
            for (CountryAgg agg : countries) {
                if (Math.hypot(agg.geo.lat() - hubLat, agg.geo.lng() - hubLng) < 2.0) continue;
                boolean highlighted = focusedCode != null && focusedCode.equals(agg.geo.code());
                boolean dimmed = focusedCode != null && !highlighted;
                double sx = mx + ((agg.geo.lng() + 180.0) / 360.0) * mapW;
                double sy = my + ((90.0 - agg.geo.lat()) / 180.0) * mapH;
                double dist = Math.hypot(hx - sx, hy - sy);
                double ctrlX = (sx + hx) * 0.5;
                double ctrlY = Math.min(sy, hy) - Math.min(80, dist * 0.22);

                Color col = agg.color();
                boolean urgent = agg.due > 0 || highlighted;
                int baseAlpha = highlighted ? 235 : (dimmed ? 28 : (urgent ? 135 : 58));
                g2.setColor(new Color(col.getRed(), col.getGreen(), col.getBlue(), baseAlpha));
                g2.setStroke(new BasicStroke(highlighted ? 2.4f : (urgent ? 1.3f : 0.9f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(new QuadCurve2D.Double(sx, sy, ctrlX, ctrlY, hx, hy));

                if (urgent && !dimmed) {
                    double t = (animTime * (highlighted ? 0.55 : 0.32) + arcIdx * 0.17) % 1.0;
                    double omt = 1.0 - t;
                    double px = omt * omt * sx + 2 * omt * t * ctrlX + t * t * hx;
                    double py = omt * omt * sy + 2 * omt * t * ctrlY + t * t * hy;
                    g2.setColor(new Color(col.getRed(), col.getGreen(), col.getBlue(), 150));
                    g2.fill(new Ellipse2D.Double(px - 4.5, py - 4.5, 9, 9));
                    g2.setColor(Color.WHITE);
                    g2.fill(new Ellipse2D.Double(px - 1.8, py - 1.8, 3.6, 3.6));
                }
                arcIdx++;
            }

            // University Hub dot + badge
            g2.setColor(new Color(255, 210, 63, 95));
            g2.fill(new Ellipse2D.Double(hx - 10, hy - 10, 20, 20));
            g2.setColor(COL_HUB);
            g2.fill(new Ellipse2D.Double(hx - 4, hy - 4, 8, 8));

            g2.setClip(oldClip);
            g2.setColor(hudCardBorder());
            g2.setStroke(new BasicStroke(1.3f));
            g2.draw(frameRect);

            if (focusedCode != null) {
                String hubTxt = app.store.uniHubLabel();
                g2.setFont(font(Font.BOLD, 11f));
                FontMetrics fm = g2.getFontMetrics();
                int bw = fm.stringWidth(hubTxt) + 20, bh = 24;
                int bx = (int) Math.round(hx - bw / 2.0);
                int by = (int) Math.round(hy - bh - 12);
                g2.setColor(COL_HUB);
                g2.fillRoundRect(bx, by, bw, bh, 12, 12);
                g2.setColor(col("#1a1400"));
                g2.drawString(hubTxt, bx + 10, by + (bh + fm.getAscent() - fm.getDescent()) / 2);
            }

            // Draw all country pills on the 2D flat map
            pillHits.clear();
            Font codeFont = font(Font.BOLD, 10.5f);
            Font countFont = font(Font.PLAIN, 10.5f);
            FontMetrics fmCode = g2.getFontMetrics(codeFont);
            FontMetrics fmCount = g2.getFontMetrics(countFont);
            List<CountryAgg> ordered = new ArrayList<>(countries);
            ordered.sort(Comparator.comparing(a -> focusedCode != null && focusedCode.equals(a.geo.code())));
            List<Rectangle> placed = new ArrayList<>();
            for (CountryAgg agg : ordered) {
                double px = mx + ((agg.geo.lng() + 180.0) / 360.0) * mapW;
                double py = my + ((90.0 - agg.geo.lat()) / 180.0) * mapH;
                boolean foc = focusedCode != null && focusedCode.equals(agg.geo.code());
                Color dot = agg.color();

                if (foc) {
                    String code = agg.geo.code(), name = agg.geo.name(), cnt = String.valueOf(agg.total);
                    Font bigCode = font(Font.BOLD, 11.5f), bigName = font(Font.PLAIN, 11.5f);
                    FontMetrics fmc = g2.getFontMetrics(bigCode), fmn = g2.getFontMetrics(bigName);
                    int pw = 22 + fmc.stringWidth(code) + 8 + fmn.stringWidth(name) + 10 + fmn.stringWidth(cnt) + 12;
                    int ph = 28;
                    Rectangle rect = new Rectangle((int) Math.round(px - pw / 2.0), (int) Math.round(py - ph - 10), pw, ph);
                    g2.setColor(new Color(255, 255, 255, 248));
                    g2.fillRoundRect(rect.x, rect.y, rect.width, rect.height, 10, 10);
                    g2.setColor(COL_HUB);
                    g2.setStroke(new BasicStroke(1.8f));
                    g2.drawRoundRect(rect.x, rect.y, rect.width, rect.height, 10, 10);
                    g2.setColor(dot);
                    g2.fillOval(rect.x + 9, rect.y + ph / 2 - 3, 7, 7);
                    int tx = rect.x + 21, ty = rect.y + (ph + fmc.getAscent() - fmc.getDescent()) / 2;
                    g2.setFont(bigCode); g2.setColor(col("#131c2e")); g2.drawString(code, tx, ty);
                    tx += fmc.stringWidth(code) + 8;
                    g2.setFont(bigName); g2.setColor(col("#2a3a54")); g2.drawString(name, tx, ty);
                    tx += fmn.stringWidth(name) + 10;
                    g2.setColor(col("#5d6f89")); g2.drawString(cnt, tx, ty);
                    pillHits.add(new PillHit(agg, rect));
                    continue;
                }

                String code = agg.geo.code(), cnt = String.valueOf(agg.total);
                int pw = 18 + fmCode.stringWidth(code) + 6 + fmCount.stringWidth(cnt) + 8;
                int ph = 20;
                Rectangle rect = new Rectangle((int) Math.round(px - pw / 2.0), (int) Math.round(py - ph / 2.0), pw, ph);
                for (int tries = 0; tries < 2; tries++) {
                    boolean ov = false;
                    for (Rectangle o : placed) if (rect.intersects(o)) { ov = true; break; }
                    if (!ov) break;
                    rect.y -= (ph + 2);
                }
                placed.add(rect);

                boolean isHover = hoveredPill != null && hoveredPill.agg == agg;
                boolean dimmed = focusedCode != null && !isHover;
                int bgA = dimmed ? 110 : (isHover ? 245 : 210);
                g2.setColor(dark ? new Color(11, 20, 44, bgA) : new Color(255, 255, 255, bgA));
                g2.fillRoundRect(rect.x, rect.y, rect.width, rect.height, 10, 10);
                g2.setColor(isHover ? dot : hudCardBorder());
                g2.setStroke(new BasicStroke(isHover ? 1.5f : 1.0f));
                g2.drawRoundRect(rect.x, rect.y, rect.width, rect.height, 10, 10);
                g2.setColor(dot);
                g2.fillOval(rect.x + 6, rect.y + ph / 2 - 3, 6, 6);
                int tx = rect.x + 16, ty = rect.y + (ph + fmCode.getAscent() - fmCode.getDescent()) / 2;
                g2.setFont(codeFont); g2.setColor(hudText()); g2.drawString(code, tx, ty);
                g2.setFont(countFont); g2.setColor(hudMuted()); g2.drawString(cnt, tx + fmCode.stringWidth(code) + 5, ty);
                pillHits.add(new PillHit(agg, rect));
            }
        }

        private void drawBorders(Graphics2D g2, double cx, double cy, double R) {
            if (BORDER_LINES == null || BORDER_LINES.isEmpty()) return;
            Shape oldClip = g2.getClip();
            g2.clip(new Ellipse2D.Double(cx - R, cy - R, R * 2, R * 2));

            double cosLat = Math.cos(camLat), sinLat = Math.sin(camLat);
            double cosLng = Math.cos(camLng), sinLng = Math.sin(camLng);

            int alpha = dark ? (zoomFactor > 1.2 ? 95 : 70) : (zoomFactor > 1.2 ? 85 : 62);
            g2.setColor(dark ? new Color(165, 210, 255, alpha) : new Color(25, 55, 95, alpha));
            g2.setStroke(new BasicStroke(zoomFactor > 1.25 ? 1.05f : 0.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

            Path2D.Double path = new Path2D.Double();
            for (float[] xyz : BORDER_LINES) {
                boolean open = false;
                double prevX = 0, prevY = 0;
                for (int i = 0; i < xyz.length; i += 3) {
                    double wx = xyz[i], wy = xyz[i + 1], wz = xyz[i + 2];
                    double x1 = wx * cosLng - wz * sinLng;
                    double z1 = wx * sinLng + wz * cosLng;
                    double vy = wy * cosLat - z1 * sinLat;
                    double vz = wy * sinLat + z1 * cosLat;
                    if (vz > 0.01) {
                        double sx = cx + x1 * R;
                        double sy = cy - vy * R;
                        if (!open) {
                            path.moveTo(sx, sy);
                            open = true;
                        } else if (Math.abs(sx - prevX) + Math.abs(sy - prevY) < R * 0.45) {
                            path.lineTo(sx, sy);
                        } else {
                            path.moveTo(sx, sy);
                        }
                        prevX = sx; prevY = sy;
                    } else {
                        open = false;
                    }
                }
            }
            g2.draw(path);
            g2.setClip(oldClip);
        }

        private void drawArc(Graphics2D g2, CountryAgg agg, double[] hubW, double cx, double cy, double R, int idx, boolean highlighted) {
            double[] p0 = latLngToWorld(agg.geo.lat(), agg.geo.lng());
            double dot = clamp(p0[0] * hubW[0] + p0[1] * hubW[1] + p0[2] * hubW[2], -1.0, 1.0);
            double omega = Math.acos(dot);
            if (omega < 0.04) return;
            double sinOmega = Math.sin(omega);
            double maxLift = 0.14 + Math.min(0.32, omega * 0.14);

            int segs = 28;
            double[] sx = new double[segs + 1];
            double[] sy = new double[segs + 1];
            boolean[] vis = new boolean[segs + 1];

            for (int i = 0; i <= segs; i++) {
                double t = (double) i / segs;
                double a = Math.sin((1.0 - t) * omega) / sinOmega;
                double b = Math.sin(t * omega) / sinOmega;
                double lift = 1.0 + maxLift * Math.sin(Math.PI * t);
                double wx = (a * p0[0] + b * hubW[0]) * lift;
                double wy = (a * p0[1] + b * hubW[1]) * lift;
                double wz = (a * p0[2] + b * hubW[2]) * lift;
                double[] v = worldToView(wx, wy, wz);
                sx[i] = cx + v[0] * R;
                sy[i] = cy - v[1] * R;
                double distFromCenter = Math.hypot(v[0], v[1]);
                vis[i] = v[2] > -0.05 || distFromCenter > 1.0;
            }

            Color col = agg.color();
            boolean urgent = agg.due > 0 || highlighted;
            boolean dimmed = focusedCode != null && !highlighted;
            int baseAlpha = highlighted ? 225 : (dimmed ? 26 : (urgent ? (dark ? 115 : 145) : (dark ? 52 : 70)));
            float strokeW = highlighted ? 2.6f : (urgent ? 1.4f : 1.0f);
            g2.setStroke(new BasicStroke(strokeW, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.setColor(new Color(col.getRed(), col.getGreen(), col.getBlue(), baseAlpha));

            Path2D.Double path = new Path2D.Double();
            boolean open = false;
            for (int i = 0; i <= segs; i++) {
                if (vis[i]) {
                    if (!open) { path.moveTo(sx[i], sy[i]); open = true; }
                    else path.lineTo(sx[i], sy[i]);
                } else {
                    open = false;
                }
            }
            g2.draw(path);

            if (urgent && !dimmed) {
                double speed = highlighted ? 0.55 : 0.32;
                double head = (animTime * speed + idx * 0.17) % 1.0;
                int hi = (int) Math.round(head * segs);
                if (hi >= 0 && hi <= segs && vis[hi]) {
                    double glowSz = highlighted ? 12.0 : 9.0;
                    g2.setColor(new Color(col.getRed(), col.getGreen(), col.getBlue(), highlighted ? 175 : 120));
                    g2.fill(new Ellipse2D.Double(sx[hi] - glowSz / 2, sy[hi] - glowSz / 2, glowSz, glowSz));
                    g2.setColor(Color.WHITE);
                    g2.fill(new Ellipse2D.Double(sx[hi] - 2.0, sy[hi] - 2.0, 4.0, 4.0));
                }
            }
        }

        private void drawCountryPills(Graphics2D g2, double cx, double cy, double R) {
            pillHits.clear();
            record Proj(CountryAgg agg, double x, double y, double z, boolean focused) {}
            List<Proj> visible = new ArrayList<>();
            for (CountryAgg agg : countries) {
                double[] w = latLngToWorld(agg.geo.lat(), agg.geo.lng());
                double[] v = worldToView(w[0], w[1], w[2]);
                if (v[2] > 0.12) {
                    boolean foc = focusedCode != null && focusedCode.equals(agg.geo.code());
                    visible.add(new Proj(agg, cx + v[0] * R, cy - v[1] * R, v[2], foc));
                }
            }
            // Focused country always draws last (on top of everything)
            visible.sort(Comparator.comparing(Proj::focused).thenComparingDouble(Proj::z));

            Font codeFont = font(Font.BOLD, 10.5f);
            Font countFont = font(Font.PLAIN, 10.5f);
            FontMetrics fmCode = g2.getFontMetrics(codeFont);
            FontMetrics fmCount = g2.getFontMetrics(countFont);

            List<Rectangle> placed = new ArrayList<>();
            for (Proj p : visible) {
                if (p.focused) {
                    // Pulsing target ring on the globe surface
                    Color dot = p.agg.color();
                    double pulse = 10 + 10 * ((animTime * 0.9) % 1.0);
                    int ringA = (int) (190 * (1.0 - ((animTime * 0.9) % 1.0)));
                    g2.setStroke(new BasicStroke(1.8f));
                    g2.setColor(new Color(dot.getRed(), dot.getGreen(), dot.getBlue(), ringA));
                    g2.draw(new Ellipse2D.Double(p.x - pulse, p.y - pulse, pulse * 2, pulse * 2));
                    g2.setColor(dot);
                    g2.fill(new Ellipse2D.Double(p.x - 4, p.y - 4, 8, 8));

                    // Expanded bright badge above the point (like Siswa Global v1)
                    String code = p.agg.geo.code();
                    String name = p.agg.geo.name();
                    String cnt = String.valueOf(p.agg.total);
                    Font bigCode = font(Font.BOLD, 11.5f);
                    Font bigName = font(Font.PLAIN, 11.5f);
                    FontMetrics fmc = g2.getFontMetrics(bigCode);
                    FontMetrics fmn = g2.getFontMetrics(bigName);
                    int pw = 22 + fmc.stringWidth(code) + 8 + fmn.stringWidth(name) + 10 + fmn.stringWidth(cnt) + 12;
                    int ph = 28;
                    int px = (int) Math.round(p.x - pw / 2.0);
                    int py = (int) Math.round(p.y - ph - 14);
                    Rectangle rect = new Rectangle(px, py, pw, ph);

                    // Connecting stem
                    g2.setColor(COL_HUB);
                    g2.setStroke(new BasicStroke(1.4f));
                    g2.drawLine((int) Math.round(p.x), py + ph, (int) Math.round(p.x), (int) Math.round(p.y - 5));

                    g2.setColor(new Color(255, 255, 255, 248));
                    g2.fillRoundRect(rect.x, rect.y, rect.width, rect.height, 10, 10);
                    g2.setColor(COL_HUB);
                    g2.setStroke(new BasicStroke(1.8f));
                    g2.drawRoundRect(rect.x, rect.y, rect.width, rect.height, 10, 10);

                    g2.setColor(dot);
                    g2.fillOval(rect.x + 9, rect.y + ph / 2 - 3, 7, 7);

                    int tx = rect.x + 21;
                    int ty = rect.y + (ph + fmc.getAscent() - fmc.getDescent()) / 2;
                    g2.setFont(bigCode);
                    g2.setColor(col("#131c2e"));
                    g2.drawString(code, tx, ty);
                    tx += fmc.stringWidth(code) + 8;
                    g2.setFont(bigName);
                    g2.setColor(col("#2a3a54"));
                    g2.drawString(name, tx, ty);
                    tx += fmn.stringWidth(name) + 10;
                    g2.setColor(col("#5d6f89"));
                    g2.drawString(cnt, tx, ty);

                    pillHits.add(new PillHit(p.agg, rect));
                    continue;
                }

                String code = p.agg.geo.code();
                String cnt = String.valueOf(p.agg.total);
                int pw = 18 + fmCode.stringWidth(code) + 6 + fmCount.stringWidth(cnt) + 8;
                int ph = 20;
                int px = (int) Math.round(p.x - pw / 2.0);
                int py = (int) Math.round(p.y - ph / 2.0);

                Rectangle rect = new Rectangle(px, py, pw, ph);
                for (int tries = 0; tries < 2; tries++) {
                    boolean overlap = false;
                    for (Rectangle other : placed) {
                        if (rect.intersects(other)) { overlap = true; break; }
                    }
                    if (!overlap) break;
                    rect.y -= (ph + 2);
                }
                placed.add(rect);

                boolean isHover = hoveredPill != null && hoveredPill.agg == p.agg;
                boolean dimmed = focusedCode != null && !isHover;
                float fade = (float) clamp((p.z - 0.12) / 0.25, 0.35, 1.0) * (dimmed ? 0.45f : 1.0f);
                int bgA = (int) ((isHover ? 245 : 205) * fade);
                g2.setColor(dark ? new Color(11, 20, 44, bgA) : new Color(255, 255, 255, bgA));
                g2.fillRoundRect(rect.x, rect.y, rect.width, rect.height, 10, 10);

                Color dot = p.agg.color();
                g2.setColor(isHover ? dot : new Color(hudCardBorder().getRed(), hudCardBorder().getGreen(), hudCardBorder().getBlue(), (int) (185 * fade)));
                g2.setStroke(new BasicStroke(isHover ? 1.5f : 1.0f));
                g2.drawRoundRect(rect.x, rect.y, rect.width, rect.height, 10, 10);

                g2.setColor(new Color(dot.getRed(), dot.getGreen(), dot.getBlue(), (int) (255 * fade)));
                g2.fillOval(rect.x + 6, rect.y + ph / 2 - 3, 6, 6);

                int tx = rect.x + 16;
                int ty = rect.y + (ph + fmCode.getAscent() - fmCode.getDescent()) / 2;
                g2.setFont(codeFont);
                g2.setColor(new Color(hudText().getRed(), hudText().getGreen(), hudText().getBlue(), (int) (255 * fade)));
                g2.drawString(code, tx, ty);

                g2.setFont(countFont);
                g2.setColor(new Color(hudMuted().getRed(), hudMuted().getGreen(), hudMuted().getBlue(), (int) (235 * fade)));
                g2.drawString(cnt, tx + fmCode.stringWidth(code) + 5, ty);

                pillHits.add(new PillHit(p.agg, rect));
            }
        }

        private static double clamp(double v, double lo, double hi) {
            return v < lo ? lo : (v > hi ? hi : v);
        }

        private record PillHit(CountryAgg agg, Rectangle bounds) {}
    }
}
