package rr;

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.time.LocalDate;
import java.util.*;
import java.util.List;
import static rr.Theme.*;

/** The Dashboard tab: summary cards, students by country, expiries by month, progress and upcoming expiries. */
public final class Dashboard extends JPanel {
    private final App app;
    private final Map<String, JLabel[]> cards = new LinkedHashMap<>();
    private final Map<String, Color> accents = new HashMap<>();
    private JLabel subtitle, countryTotal, monthTotal, upcomingCount;
    private JPanel banner;
    private JPanel headerPanel, headerTitles, headerActions, cardsRow;
    private boolean headerStacked = false;
    private int cardCols = 5;
    private JLabel bannerLabel;
    private JButton bannerButton;
    private final CountryChart countryChart = new CountryChart();
    private final MonthChart monthChart = new MonthChart();
    private final PipelineBar pipeline = new PipelineBar();
    private final Map<String, JLabel> pipelineLabels = new LinkedHashMap<>();
    private ScrollPanel upcomingList;

    static final String[][] PIPELINE = {
        {"notyet", "Not yet", "#9aa9b5", "Not yet"},
        {"collected", "Documents collected", "#4f8a9c", "Ready to submit"},
        {"submitted", "Submitted to EMGS", "#7a69a8", "Submitted to EMGS"},
        {"emgs_passport", "EMGS request passport", "#b87e5a", "EMGS request passport"},
        {"emgs_hold", "On hold (EMGS issue)", "#c25a64", "On hold (EMGS issue)"},
        {"done", "Renewal done", "#4c9a6a", "Renewal done"}};

    public Dashboard(App app) {
        super(new BorderLayout(0, 12));
        this.app = app;
        setBackground(BG);
        setBorder(BorderFactory.createEmptyBorder(16, 24, 16, 24));
        JPanel north = Ui.vbox();
        north.add(buildHeader());
        north.add(Ui.gap(12));
        north.add(buildBanner());
        north.add(Ui.gap(12));
        cardsRow = buildCards();
        north.add(cardsRow);
        add(north, BorderLayout.NORTH);
        add(buildBody(), BorderLayout.CENTER);
        addComponentListener(new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent e) { adaptLayout(getWidth()); }
        });
    }

    private void adaptLayout(int w) {
        if (w <= 0 || headerPanel == null || headerActions == null) return;
        boolean stack = w < Theme.px(1120);
        if (stack != headerStacked) {
            headerStacked = stack;
            headerPanel.removeAll();
            if (stack) {
                headerActions.setLayout(new Ui.WrapLayout(FlowLayout.LEFT, 6, 4));
                headerPanel.add(headerTitles, BorderLayout.NORTH);
                headerPanel.add(headerActions, BorderLayout.CENTER);
            } else {
                headerActions.setLayout(new FlowLayout(FlowLayout.RIGHT, 8, 0));
                headerPanel.add(headerTitles, BorderLayout.WEST);
                headerPanel.add(headerActions, BorderLayout.EAST);
            }
        }
        int cols = w < Theme.px(780) ? 3 : 5;
        if (cardsRow != null && cols != cardCols) {
            cardCols = cols;
            cardsRow.setLayout(new GridLayout(0, cols, 10, 10));
        }
        revalidate();
        repaint();
    }

    private JComponent buildHeader() {
        headerPanel = Ui.panel(new BorderLayout(0, 8));
        headerTitles = Ui.vbox();
        subtitle = Ui.label(" ", Font.PLAIN, 14f, MUTED);
        Ui.addAll(headerTitles, Ui.title("Dashboard", 26f), subtitle);
        headerPanel.add(headerTitles, BorderLayout.WEST);
        headerActions = Ui.panel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        for (JButton b : app.sizeButtons()) headerActions.add(b);
        headerActions.add(Ui.button("? How to use", () -> Dialogs.help(app)));
        headerActions.add(Ui.button("University", () -> Dialogs.universitySettings(app)));
        headerActions.add(Ui.button(app.themeButtonText(), app::toggleTheme));
        headerActions.add(Ui.button("Export PDF", app::exportDashboardPdf));
        headerActions.add(Ui.button("+ Add student", Ui.Kind.PRIMARY, () -> app.editStudent(null)));
        headerActions.add(Ui.button("Open student list", () -> app.showList("All students", null, null)));
        headerPanel.add(headerActions, BorderLayout.EAST);
        headerPanel.setAlignmentX(Component.LEFT_ALIGNMENT);
        return headerPanel;
    }

    private JComponent buildBanner() {
        banner = new JPanel(new BorderLayout());
        banner.setBackground(c("#e3f1e8"));
        bannerLabel = Ui.label(" ", Font.PLAIN, 14f, TEXT);
        bannerLabel.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        banner.add(bannerLabel, BorderLayout.CENTER);
        bannerButton = Ui.button("Review now", () -> app.showList("Today", null, null));
        JPanel bp = Ui.panel(new FlowLayout(FlowLayout.RIGHT, 12, 6));
        bp.add(bannerButton);
        banner.add(bp, BorderLayout.EAST);
        banner.setAlignmentX(Component.LEFT_ALIGNMENT);
        banner.setMaximumSize(new Dimension(Integer.MAX_VALUE, 60));
        return banner;
    }

    private JPanel buildCards() {
        JPanel row = Ui.panel(new GridLayout(1, 5, 12, 0));
        Object[][] specs = {
            {"students", "Students", PRIMARY, "Active students"}, {"countries", "Countries", GREEN, null}, {"reminders", "Emails due", AMBER, "due"},
            {"submitted", "Submitted to EMGS", PURPLE, "Submitted to EMGS"}, {"passports", "Passports", BROWN, "Passport expiring (6 months)"}};
        for (Object[] sp : specs) {
            Ui.Card card = new Ui.Card((Color) sp[2]);
            JLabel value = Ui.label("0", Font.BOLD, 28f, TEXT), sub = Ui.label(" ", Font.PLAIN, 12f, MUTED);
            Ui.addAll(card.body, Ui.label((String) sp[1], Font.PLAIN, 13f, MUTED), value, sub);
            cards.put((String) sp[0], new JLabel[]{value, sub});
            accents.put((String) sp[0], (Color) sp[2]);
            if ("due".equals(sp[3])) Ui.clickable(card, app::showDueToday);
            else if (sp[3] != null) Ui.clickable(card, () -> app.showList((String) sp[3], null, null));
            row.add(card);
        }
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        return row;
    }

    private JComponent buildBody() {
        JPanel body = new JPanel(new GridBagLayout());
        body.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.fill = GridBagConstraints.BOTH; g.weighty = 1; g.gridy = 0;

        JPanel left = Ui.panel(new BorderLayout(0, 10));
        Ui.Card country = new Ui.Card(null);
        JPanel head = Ui.panel(new BorderLayout());
        countryTotal = Ui.label(" ", Font.PLAIN, 13f, MUTED);
        head.add(Ui.title("Students by country", 16f), BorderLayout.WEST);
        head.add(countryTotal, BorderLayout.EAST);
        Ui.addAll(country.body, head, Ui.label("Click a country to see its students.", Font.PLAIN, 12f, MUTED), Ui.gap(6));
        JScrollPane sp = new JScrollPane(countryChart);
        sp.setBorder(null);
        sp.getViewport().setBackground(CARD);
        sp.getVerticalScrollBar().setUnitIncrement(18);
        sp.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        sp.setAlignmentX(Component.LEFT_ALIGNMENT);
        sp.setPreferredSize(new Dimension(300, 150));
        country.body.add(sp);
        left.add(country, BorderLayout.CENTER);

        Ui.Card month = new Ui.Card(null);
        JPanel mh = Ui.panel(new BorderLayout());
        monthTotal = Ui.label(" ", Font.PLAIN, 13f, MUTED);
        mh.add(Ui.title("Visa expiries by month", 16f), BorderLayout.WEST);
        mh.add(monthTotal, BorderLayout.EAST);
        monthChart.setPreferredSize(new Dimension(300, 118));
        monthChart.setAlignmentX(Component.LEFT_ALIGNMENT);
        Ui.addAll(month.body, mh, monthChart);
        left.add(month, BorderLayout.SOUTH);
        g.gridx = 0; g.weightx = 3; g.insets = new Insets(0, 0, 0, 8);
        body.add(left, g);

        JPanel right = Ui.panel(new BorderLayout(0, 10));
        Ui.Card progress = new Ui.Card(null);
        Ui.addAll(progress.body, Ui.title("Application status", 16f), Ui.gap(8));
        pipeline.setPreferredSize(new Dimension(300, 16));
        pipeline.setMaximumSize(new Dimension(Integer.MAX_VALUE, 16));
        progress.body.add(pipeline);
        pipeline.setAlignmentX(Component.LEFT_ALIGNMENT);
        progress.body.add(Ui.gap(8));
        for (String[] p : PIPELINE) {
            JPanel row = Ui.panel(new BorderLayout(6, 0));
            JPanel leftLbl = Ui.panel(new FlowLayout(FlowLayout.LEFT, 0, 0));
            leftLbl.add(Ui.label("●", Font.BOLD, 13f, c(p[2])));
            leftLbl.add(Ui.label("  " + p[1], Font.PLAIN, 13f, TEXT));
            JLabel count = Ui.label("0", Font.BOLD, 13f, TEXT);
            row.add(leftLbl, BorderLayout.WEST);
            row.add(count, BorderLayout.EAST);
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));
            row.setAlignmentX(Component.LEFT_ALIGNMENT);
            pipelineLabels.put(p[0], count);
            if (!p[3].isEmpty()) Ui.clickable(row, () -> app.showList(p[3], null, null));
            progress.body.add(row);
        }
        right.add(progress, BorderLayout.NORTH);

        Ui.Card upcoming = new Ui.Card(null);
        JPanel uh = Ui.panel(new BorderLayout());
        upcomingCount = Ui.label(" ", Font.PLAIN, 12f, MUTED);
        uh.add(Ui.title("Next visa expiries", 16f), BorderLayout.WEST);
        uh.add(upcomingCount, BorderLayout.EAST);
        Ui.addAll(upcoming.body, uh, Ui.gap(4));
        upcomingList = new ScrollPanel();
        upcomingList.setLayout(new BoxLayout(upcomingList, BoxLayout.Y_AXIS));
        upcomingList.setBackground(CARD);
        JScrollPane up = new JScrollPane(upcomingList);
        up.setBorder(null);
        up.getViewport().setBackground(CARD);
        up.getVerticalScrollBar().setUnitIncrement(18);
        up.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        up.setAlignmentX(Component.LEFT_ALIGNMENT);
        up.setPreferredSize(new Dimension(200, 120));
        upcoming.body.add(up);
        right.add(upcoming, BorderLayout.CENTER);
        g.gridx = 1; g.weightx = 2; g.insets = new Insets(0, 8, 0, 0);
        body.add(right, g);
        return body;
    }

    private static String hex(Color c) { return String.format("#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue()); }

    /** Fills the dashboard from the current data. */
    public void update(List<Student> all, Map<String, Integer> counts, int emailDue) {
        LocalDate today = LocalDate.now();
        List<Student> active = new ArrayList<>();
        for (Student s : all) if (!s.archived) active.add(s);
        List<String> raw = new ArrayList<>();
        for (Student s : active) raw.add(s.country);
        List<Util.CountryCount> groups = Util.countryCounts(raw);
        List<Util.CountryCount> named = new ArrayList<>();
        for (Util.CountryCount g : groups) if (!g.label().equals("Not set")) named.add(g);
        int archivedCount = all.size() - active.size();
        int passportsSoon = 0;
        for (Student s : active) if (Util.passportSoon(s, today)) passportsSoon++;
        int submitted = counts.getOrDefault("submitted_all", 0);
        set("students", active.size(), archivedCount > 0 ? archivedCount + " archived" : "in your list", false);
        set("countries", named.size(), named.isEmpty() ? "No country added yet" : "Most: " + named.get(0).label() + " (" + named.get(0).count() + ")", false);
        set("reminders", emailDue, emailDue > 0 ? "emails to send" : "none to send", true);
        set("submitted", submitted, submitted > 0 ? "with EMGS" : "none submitted", false);
        set("passports", passportsSoon, passportsSoon > 0 ? "in 6 months" : "none soon", true);
        String uni = app.store.uniName();
        subtitle.setText(Util.fmtLong(today) + "  ·  " + (uni.isEmpty() ? "a quick look at your students and renewals" : uni));

        List<String> parts = new ArrayList<>();
        if (emailDue > 0) parts.add(Util.plural(emailDue, "visa email") + " to send");
        Color tint = c("#e3f1e8");
        String message;
        bannerButton.setVisible(true);
        for (var l : bannerButton.getActionListeners()) bannerButton.removeActionListener(l);
        if (all.isEmpty()) {
            message = "Welcome! Import your student list from Excel, CSV or Word, or add your first student.";
            bannerButton.setText("Add first student");
            bannerButton.addActionListener(e -> app.editStudent(null));
        } else if (!parts.isEmpty()) {
            tint = c("#fbf0d9");
            message = "Today: " + String.join(" and ", parts) + ".";
            bannerButton.setText("Review now");
            bannerButton.addActionListener(e -> app.showList("Today", null, null));
        } else { message = "You're all caught up. Nothing is due today."; bannerButton.setVisible(false); }
        banner.setBackground(tint);
        bannerLabel.setText(message);

        countryChart.setGroups(groups);
        countryTotal.setText(active.size() + " students · " + named.size() + " countries");
        Map<String, Integer> pipe = new LinkedHashMap<>();
        for (String[] p : PIPELINE) { int n = counts.getOrDefault(p[0], 0); pipe.put(p[0], n); pipelineLabels.get(p[0]).setText(String.valueOf(n)); }
        pipeline.setData(pipe);

        // months
        List<int[]> months = new ArrayList<>();
        int y = today.getYear(), m = today.getMonthValue();
        for (int i = 0; i < 12; i++) { months.add(new int[]{y, m, 0}); if (++m > 12) { m = 1; y++; } }
        int total = 0;
        for (Student s : active) {
            LocalDate e = Util.asDate(s.visaExpiry);
            if (e == null || Util.complete(s) || Util.finished(s)) continue;
            for (int[] mm : months) if (mm[0] == e.getYear() && mm[1] == e.getMonthValue()) { mm[2]++; total++; }
        }
        monthChart.setData(months);
        monthTotal.setText(total + " expiring in 12 months");

        // upcoming
        record Up(LocalDate d, String name, String country) {}
        List<Up> ups = new ArrayList<>();
        for (Student s : active) {
            LocalDate e = Util.asDate(s.visaExpiry);
            if (e != null && !e.isBefore(today) && !Util.complete(s) && !Util.finished(s)) ups.add(new Up(e, s.name, Util.cleanCountry(s.country)));
        }
        ups.sort(Comparator.comparing(Up::d).thenComparing(u -> Util.lower(u.name())));
        upcomingList.removeAll();
        upcomingCount.setText(ups.isEmpty() ? " " : ups.size() + " upcoming");
        if (ups.isEmpty()) upcomingList.add(Ui.label("No upcoming visa dates yet.", Font.PLAIN, 13f, MUTED));
        boolean first = true;
        for (Up u : ups) {
            if (!first) { JPanel line = new JPanel(); line.setBackground(BORDER); line.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1)); line.setPreferredSize(new Dimension(1, 1)); upcomingList.add(line); }
            first = false;
            JPanel row = new JPanel(new BorderLayout());
            row.setBackground(CARD);
            row.setBorder(BorderFactory.createEmptyBorder(6, 0, 6, 8));
            JPanel l = new JPanel(); l.setLayout(new BoxLayout(l, BoxLayout.Y_AXIS)); l.setOpaque(false);
            JLabel uName = Ui.label(u.name(), Font.BOLD, 13f, TEXT); uName.putClientProperty("html.disable", Boolean.TRUE);
            JLabel uCtry = Ui.label(u.country().isEmpty() ? "Country not set" : u.country(), Font.PLAIN, 12f, MUTED); uCtry.putClientProperty("html.disable", Boolean.TRUE);
            Ui.addAll(l, uName, uCtry);
            JPanel r = new JPanel(); r.setLayout(new BoxLayout(r, BoxLayout.Y_AXIS)); r.setOpaque(false);
            long days = java.time.temporal.ChronoUnit.DAYS.between(today, u.d());
            JLabel date = Ui.label(Util.fmtDMY(u.d()), Font.BOLD, 13f, TEXT);
            JLabel cd = Ui.label(days == 0 ? "today" : "in " + Util.plural((int) days, "day"), Font.PLAIN, 12f, days <= 30 ? RED : days <= 90 ? AMBER : MUTED);
            date.setAlignmentX(Component.RIGHT_ALIGNMENT); cd.setAlignmentX(Component.RIGHT_ALIGNMENT);
            r.add(date); r.add(cd);
            row.add(l, BorderLayout.WEST); row.add(r, BorderLayout.EAST);
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 56));
            Ui.clickable(row, () -> app.showList("All students", null, u.name()));
            upcomingList.add(row);
        }
        upcomingList.revalidate();
        upcomingList.repaint();
        revalidate();
        repaint();
    }

    private void set(String key, int number, String caption, boolean attention) {
        JLabel[] l = cards.get(key);
        l[0].setText(String.valueOf(number));
        l[0].setForeground(attention && number > 0 ? accents.get(key) : TEXT);
        l[1].setText(caption);
    }

    // ------------------------------------------------------------ custom-drawn pieces
    static class ScrollPanel extends JPanel implements Scrollable {
        public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return 18; }
        public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return 90; }
        public boolean getScrollableTracksViewportWidth() { return true; }
        public boolean getScrollableTracksViewportHeight() { return false; }
    }

    final class CountryChart extends ScrollPanel {
        private List<Util.CountryCount> groups = List.of();
        private int hover = -1;
        private static final int ROW = 36;

        CountryChart() {
            setBackground(CARD);
            addMouseMotionListener(new MouseMotionAdapter() {
                public void mouseMoved(MouseEvent e) { int i = e.getY() / ROW; if (i != hover) { hover = i < groups.size() ? i : -1; repaint(); } setCursor(hover >= 0 ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : Cursor.getDefaultCursor()); }
            });
            addMouseListener(new MouseAdapter() {
                public void mouseExited(MouseEvent e) { hover = -1; repaint(); }
                public void mouseClicked(MouseEvent e) { int i = e.getY() / ROW; if (i >= 0 && i < groups.size()) app.showCountries(groups.get(i).label()); }
            });
        }

        void setGroups(List<Util.CountryCount> g) { groups = g; revalidate(); repaint(); }
        @Override public Dimension getPreferredSize() { return new Dimension(300, Math.max(groups.size() * ROW, 120)); }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(CARD);
            g.fillRect(0, 0, getWidth(), getHeight());
            int w = getWidth();
            if (groups.isEmpty()) {
                g.setColor(MUTED); g.setFont(font(Font.PLAIN, 14f));
                String[] t = {"No students yet.", "Add a student or import your list to see countries here."};
                for (int i = 0; i < t.length; i++) g.drawString(t[i], (w - g.getFontMetrics().stringWidth(t[i])) / 2, 50 + i * 22);
                g.dispose();
                return;
            }
            int total = 0, top = 0;
            for (Util.CountryCount c : groups) { total += c.count(); top = Math.max(top, c.count()); }
            int labelW = Math.min(190, Math.max(110, (int) (w * 0.30)));
            int barMax = Math.max(40, w - labelW - 124);
            for (int i = 0; i < groups.size(); i++) {
                Util.CountryCount c = groups.get(i);
                int y = i * ROW;
                if (i == hover) { g.setColor(c("#eef4f6")); g.fillRect(0, y + 2, w, ROW - 4); }
                g.setColor(TEXT); g.setFont(font(Font.PLAIN, 13f));
                FontMetrics fm = g.getFontMetrics();
                String label = c.label();
                while (fm.stringWidth(label) > labelW - 16 && label.length() > 3) label = label.substring(0, label.length() - 2);
                if (!label.equals(c.label())) label += "…";
                g.drawString(label, 8, y + (ROW + fm.getAscent() - fm.getDescent()) / 2);
                int len = Math.max(6, barMax * c.count() / top);
                g.setColor(c.label().equals("Not set") ? NOT_SET : COUNTRY_COLORS[i % COUNTRY_COLORS.length]);
                g.fill(new RoundRectangle2D.Double(labelW, y + 10, len, ROW - 20, 6, 6));
                g.setColor(TEXT); g.setFont(font(Font.BOLD, 13f));
                g.drawString(c.count() + "   " + Util.fmtPct(c.count(), total), labelW + len + 10, y + (ROW + fm.getAscent() - fm.getDescent()) / 2);
            }
            g.dispose();
        }
    }

    final class MonthChart extends JComponent {
        private List<int[]> data = List.of();
        private int hover = -1;

        MonthChart() {
            addMouseMotionListener(new MouseMotionAdapter() {
                public void mouseMoved(MouseEvent e) {
                    int i = data.isEmpty() ? -1 : (int) (e.getX() / ((double) getWidth() / data.size()));
                    if (i >= data.size()) i = -1;
                    if (i != hover) { hover = i; repaint(); }
                    setCursor(hover >= 0 ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : Cursor.getDefaultCursor());
                }
            });
            addMouseListener(new MouseAdapter() {
                public void mouseExited(MouseEvent e) { hover = -1; repaint(); }
                public void mouseClicked(MouseEvent e) { if (hover >= 0) app.showList(Util.MONTHS[data.get(hover)[1] - 1] + " renewals", null, null); }
            });
        }

        void setData(List<int[]> d) { data = d; repaint(); }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            g.setColor(CARD); g.fillRect(0, 0, w, h);
            if (data.isEmpty()) { g.dispose(); return; }
            int top = 1;
            for (int[] d : data) top = Math.max(top, d[2]);
            double slot = (double) w / data.size();
            double barW = Math.min(34, slot * 0.55);
            int base = h - 30, chartH = base - 22;
            for (int i = 0; i < data.size(); i++) {
                int[] d = data.get(i);
                double x0 = i * slot + (slot - barW) / 2, mid = x0 + barW / 2;
                if (i == hover) { g.setColor(c("#eef4f6")); g.fillRect((int) (i * slot) + 1, 0, (int) slot - 2, h); }
                if (d[2] > 0) {
                    double bh = Math.max(6, (double) chartH * d[2] / top);
                    g.setColor(i < 2 ? RED : i < 5 ? AMBER : TEAL);
                    g.fill(new RoundRectangle2D.Double(x0, base - bh, barW, bh, 5, 5));
                    g.setColor(TEXT); g.setFont(font(Font.BOLD, 12f));
                    String n = String.valueOf(d[2]);
                    g.drawString(n, (float) (mid - g.getFontMetrics().stringWidth(n) / 2.0), (float) (base - bh - 5));
                } else { g.setColor(BORDER); g.fillRect((int) x0, base - 2, (int) barW, 2); }
                g.setFont(font(i == 0 ? Font.BOLD : Font.PLAIN, 12f));
                String lab = Util.MONTHS[d[1] - 1].substring(0, 3);
                if (i == 0) {
                    int sw = g.getFontMetrics().stringWidth(lab), tw = sw + 12;
                    double px = Math.max(1, mid - tw / 2.0);
                    g.setColor(PRIMARY);
                    g.fill(new RoundRectangle2D.Double(px, base + 2, tw, 18, 18, 18));
                    g.setColor(Color.WHITE);
                    g.drawString(lab, (float) (px + (tw - sw) / 2.0), base + 14);
                } else {
                    g.setColor(MUTED);
                    g.drawString(lab, (float) (mid - g.getFontMetrics().stringWidth(lab) / 2.0), base + 14);
                }
                if (i == 0 || d[1] == 1) {
                    g.setFont(font(Font.PLAIN, 10f));
                    g.setColor(MUTED);
                    String yr = String.valueOf(d[0]);
                    g.drawString(yr, (float) Math.max(1, mid - g.getFontMetrics().stringWidth(yr) / 2.0), base + 26);
                }
            }
            g.dispose();
        }
    }

    final class PipelineBar extends JComponent {
        private Map<String, Integer> data = Map.of();
        void setData(Map<String, Integer> d) { data = d; repaint(); }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            int w = getWidth(), h = getHeight();
            int total = 0;
            for (int v : data.values()) total += v;
            if (total == 0) { g.setColor(c("#e6edf1")); g.fillRect(0, 0, w, h); g.dispose(); return; }
            double x = 0;
            for (String[] p : PIPELINE) {
                int n = data.getOrDefault(p[0], 0);
                if (n == 0) continue;
                double end = x + (double) w * n / total;
                g.setColor(c(p[2]));
                g.fill(new Rectangle2D.Double(x, 0, end - x, h));
                g.setColor(CARD);
                g.setStroke(new BasicStroke(2f));
                g.draw(new Rectangle2D.Double(x, 0, end - x, h));
                x = end;
            }
            g.dispose();
        }
    }
}
