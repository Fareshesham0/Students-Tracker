package rr;

import javax.swing.*;
import javax.swing.event.*;
import javax.swing.table.*;
import java.awt.*;
import java.awt.event.*;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.List;
import static rr.Theme.*;

/** The main window: Dashboard tab and Student list tab, plus the actions both use. */
public final class App {
    public final Store store;
    public JFrame frame;
    private JTabbedPane tabs;
    private GlobalView globalView;
    private Dashboard dashboard;
    private StudentTable table;
    private StudentModel model;
    private JComboBox<String> filterBox, countryBox;
    private JTextField searchField;
    private final Map<String, JButton> quickButtons = new LinkedHashMap<>();
    private final Map<String, JLabel> glance = new LinkedHashMap<>();
    private JLabel status, saveNotice, backupNotice;
    private javax.swing.Timer saveNoticeTimer, searchTimer;
    private JButton editBtn, removeBtn, bulkBtn, nextBtn, draftBtn, sentBtn, archiveBtn, historyBtn, detailsBtn, notesBtn, undoBtn, notifyBtn;
    private JScrollPane tableScroll;
    private Collapser topPort;
    private JButton showTopBtn;
    private boolean loading;
    private String sortColumn;
    private boolean sortReverse;
    final Set<Integer> ticked = new LinkedHashSet<>();
    private List<Store.UndoItem> lastUndo;

    public static final String[] FILTERS;
    static {
        List<String> f = new ArrayList<>(List.of("Today", "Due today", "Active students", "All students", "In Study", "Defer (NonMC)", "Deferred (UnReg)", "VIVA (PG)", "Extended VIVA (PG)", "Study Completed", "Quitted", "Reminders due", "Upcoming reminders", "Not yet", "Ready to submit", "Submitted to EMGS", "EMGS request passport", "On hold (EMGS issue)", "Renewal done", "Passport not returned", "Missing documents", "Waiting for passport return", "Passport expiring (6 months)", "Visa expiring (30 days)", "Archived students"));
        for (String m : Util.MONTHS) f.add(m + " renewals");
        FILTERS = f.toArray(new String[0]);
    }
    static final String[] KEYS = {"tick", "name", "student_id", "country", "study_status", "email", "phone", "home_address", "visa", "reminder", "passport", "passport_expiry", "passport_returned", "documents", "complete", "personal_email", "gender", "intake_semester", "intake_admission", "expected_completion", "programme", "mode", "online_payment"};
    static final String[] LABELS = {"□ #", "Student", "Student ID", "Country", "Study status", "University email", "HP number", "Home address", "Visa expiry", "Email reminder", "Passport number", "Passport expiry", "Passport returned", "Application status", "Complete", "Personal email", "Gender", "Intake semester", "Intake admission", "Expected date to complete", "Programme title", "Mode", "Online payment"};
    static final int[] WIDTHS = {76, 190, 125, 130, 150, 230, 125, 280, 120, 145, 160, 135, 130, 205, 95, 220, 80, 120, 120, 195, 260, 120, 120};
    static final Map<String, String> SORTABLE = Map.ofEntries(Map.entry("name", "Student"), Map.entry("student_id", "Student ID"), Map.entry("study_status", "Study status"),
        Map.entry("visa", "Visa expiry"), Map.entry("documents", "Renewal progress"), Map.entry("country", "Country"), Map.entry("home_address", "Home address"),
        Map.entry("email", "University email"), Map.entry("personal_email", "Personal email"), Map.entry("gender", "Gender"), Map.entry("intake_semester", "Intake semester"),
        Map.entry("intake_admission", "Intake admission"), Map.entry("expected_completion", "Expected date to complete"), Map.entry("programme", "Programme title"), Map.entry("mode", "Mode"), Map.entry("passport", "Passport number"),
        Map.entry("passport_expiry", "Passport expiry"), Map.entry("phone", "HP number"));
    static final Set<String> EDITABLE = Set.of("study_status", "passport_returned", "documents", "complete", "online_payment", "mode", "programme");

    public App(Store store) {
        this.store = store;
        Theme.apply(store.get("theme", "light").equals("dark"));
        Theme.zoom = zoomSetting();
        Theme.install();
        sortColumn = store.get("last_sort_column", "");
        if (!SORTABLE.containsKey(sortColumn)) sortColumn = "";
        sortReverse = store.get("last_sort_reverse", "0").equals("1");
        frame = new JFrame("Students Tracker");
        applyUniversityBranding();
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.setSize(1280, 780);
        frame.setMinimumSize(new Dimension(680, 560));
        frame.setLocationRelativeTo(null);
        frame.setExtendedState(JFrame.MAXIMIZED_BOTH);
        Images.apply(frame);
        frame.addWindowListener(new WindowAdapter() { public void windowClosing(WindowEvent e) { close(); } });
        // Ctrl + / Ctrl - change the size of everything, Ctrl 0 goes back to the automatic size
        JRootPane root = frame.getRootPane();
        String[][] keys = {{"ctrl EQUALS", "bigger"}, {"ctrl PLUS", "bigger"}, {"ctrl ADD", "bigger"}, {"ctrl MINUS", "smaller"}, {"ctrl SUBTRACT", "smaller"}, {"ctrl 0", "auto"}, {"ctrl NUMPAD0", "auto"}};
        for (String[] k : keys) root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(k[0]), k[1]);
        root.getActionMap().put("bigger", new AbstractAction() { public void actionPerformed(ActionEvent e) { changeZoom(0.05f); } });
        root.getActionMap().put("smaller", new AbstractAction() { public void actionPerformed(ActionEvent e) { changeZoom(-0.05f); } });
        root.getActionMap().put("auto", new AbstractAction() { public void actionPerformed(ActionEvent e) { changeZoom(0f); } });
        buildUi();
        refresh();
        new javax.swing.Timer(60_000, e -> refreshIfNewDay()).start();
        frame.addWindowListener(new WindowAdapter() {
            public void windowActivated(WindowEvent e) {
                refreshIfNewDay();
                if (globalView != null) globalView.setWindowActive(true);
            }
            public void windowDeactivated(WindowEvent e) { if (globalView != null) globalView.setWindowActive(false); }
            public void windowIconified(WindowEvent e) { if (globalView != null) globalView.setWindowActive(false); }
            public void windowDeiconified(WindowEvent e) { if (globalView != null) globalView.setWindowActive(true); }
        });
        javax.swing.Timer backup = new javax.swing.Timer(2500, e -> autoBackup());
        backup.setRepeats(false);
        backup.start();
        javax.swing.Timer help = new javax.swing.Timer(900, e -> { if (helpOnStart()) Dialogs.help(this); });
        help.setRepeats(false);
        help.start();
        javax.swing.Timer note = new javax.swing.Timer(1200, e -> checkNotificationsOnOpen());
        note.setRepeats(false);
        note.start();
        if (!store.loadWarning.isEmpty()) SwingUtilities.invokeLater(() -> Ui.error(frame, "Data file problem", store.loadWarning));
    }

    public void show() { frame.setVisible(true); }

    /** Updates window title and email column label from University settings. */
    public void applyUniversityBranding() {
        String uni = store.uniName();
        frame.setTitle(uni.isEmpty() ? "Students Tracker" : "Students Tracker — " + uni);
        LABELS[5] = store.uniEmailLabel();
    }

    void close() {
        saveViewState();
        Thread exitBackup = new Thread(() -> {
            try { store.runAutoBackup(true, false); } catch (RuntimeException ignored) { }
        }, "exit-backup");
        exitBackup.start();
        try { exitBackup.join(3000); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
        store.save();
        if (globalView != null) globalView.dispose();
        frame.dispose();
        System.exit(0);
    }

    // ------------------------------------------------------------ building the screen
    private void buildUi() {
        if (globalView != null) globalView.dispose();
        frame.getContentPane().removeAll();
        frame.getContentPane().setBackground(BG);
        quickButtons.clear(); glance.clear();
        tabs = new JTabbedPane();
        tabs.setFont(font(Font.BOLD, 14f));
        tabs.setBackground(BG);
        tabs.setOpaque(true);
        globalView = new GlobalView(this);
        dashboard = new Dashboard(this);
        tabs.addTab("Global", globalView);
        tabs.addTab("Dashboard", dashboard);
        tabs.addTab("Student list", buildListPage());
        Runnable tabColors = () -> {
            for (int i = 0; i < tabs.getTabCount(); i++) tabs.setForegroundAt(i, i == tabs.getSelectedIndex() ? PRIMARY_DARK : MUTED);
            if (globalView != null) globalView.setActive(tabs.getSelectedIndex() == 0);
        };
        tabs.addChangeListener(e -> tabColors.run());
        tabColors.run();
        frame.add(tabs);
        frame.revalidate();
        frame.repaint();
    }

    private JPanel buildListPage() {
        JPanel page = new JPanel(new BorderLayout());
        page.setBackground(BG);
        JPanel top = new ScrollTop();
        top.setBorder(BorderFactory.createEmptyBorder(Theme.px(12), 18, Theme.px(6), 18));

        JPanel heading = Ui.panel(new BorderLayout());
        JPanel titles = Ui.vbox();
        Ui.addAll(titles, Ui.title("Students Tracker", 22f));
        JPanel legend = Ui.panel(new FlowLayout(FlowLayout.LEFT, 0, 4));
        String[][] legendItems = {{"Reminder passed", "#a8323e"}, {"Email sent", "#397d4c"}, {"Due within 30 days", "#aa7a12"}, {"Later", "#617485"}};
        for (String[] li : legendItems) {
            legend.add(Ui.label("●", Font.BOLD, 12f, c(li[1])));
            legend.add(Ui.label(" " + li[0] + "     ", Font.PLAIN, 12f, c("#617485")));
        }
        titles.add(legend);
        legend.setAlignmentX(Component.LEFT_ALIGNMENT);
        heading.add(titles, BorderLayout.WEST);
        JPanel right = Ui.panel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        for (JButton b : sizeButtons()) right.add(b);
        right.add(Ui.button("? How to use", () -> Dialogs.help(this)));
        right.add(Ui.button(themeButtonText(), this::toggleTheme));
        heading.add(right, BorderLayout.EAST);
        Ui.addAll(top, heading);
        top.add(Ui.gap(8));

        // row 1
        JPanel row1 = Ui.panel(new Ui.WrapLayout(FlowLayout.LEFT, Theme.px(8), Theme.px(4)));
        editBtn = Ui.button("Edit", this::editSelected);
        removeBtn = Ui.button("Remove", this::removeSelected);
        bulkBtn = Ui.button("Bulk actions", () -> Dialogs.bulk(this, emailable()));
        nextBtn = Ui.button("Next renewal", () -> Dialogs.nextRenewal(this, emailable()));
        nextBtn.setToolTipText("Start the next visa renewal for the ticked or selected students: new visa date, progress reset");
        row1.add(Ui.group("Students", Ui.button("Import", this::importFile), Ui.button("Programme titles", () -> Dialogs.programmes(this, frame)), Ui.button("Add", Ui.Kind.PRIMARY, () -> editStudent(null)), editBtn, removeBtn, bulkBtn, nextBtn));
        row1.add(Ui.group("Export", Ui.button("Full list", () -> Dialogs.export(this, false)), Ui.button("Shown only", () -> Dialogs.export(this, true))));
        filterBox = Ui.combo(FILTERS, false);
        String savedFilter = store.get("last_view_filter", "Today");
        loading = true;
        filterBox.setSelectedItem(Arrays.asList(FILTERS).contains(savedFilter) ? savedFilter : "Today");
        countryBox = Ui.combo(new String[]{"All countries"}, false);
        loading = false;
        filterBox.addActionListener(e -> { if (!loading) { saveViewState(); refresh(); } });
        countryBox.addActionListener(e -> { if (!loading) refresh(); });
        row1.add(Ui.group("Current view", filterBox, Ui.label("Country"), countryBox));
        top.add(wrapLeft(row1));

        // row 2
        JPanel row2 = Ui.panel(new Ui.WrapLayout(FlowLayout.LEFT, Theme.px(8), Theme.px(4)));
        draftBtn = Ui.button("Draft email", this::draftEmail);
        notifyBtn = Ui.button("Enable daily notifications", this::toggleNotifications);
        row2.add(Ui.group("Email and reminders", draftBtn, Ui.button("Email templates", () -> Dialogs.templates(this)), Ui.button("Reminder timing", () -> Dialogs.timing(this)), notifyBtn));
        backupNotice = Ui.label(" ", Font.PLAIN, 11f, MUTED);
        row2.add(Ui.group("Data", Ui.button("Reports", () -> Dialogs.reports(this)), Ui.button("Back up", () -> Dialogs.backupNow(this)), Ui.button("Auto backup", () -> Dialogs.backupSettings(this)), Ui.button("Restore", () -> Dialogs.restoreList(this)), backupNotice));
        searchField = Ui.field("", 18);
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { if (!loading) scheduleSearchRefresh(); }
            public void removeUpdate(DocumentEvent e) { if (!loading) scheduleSearchRefresh(); }
            public void changedUpdate(DocumentEvent e) { if (!loading) scheduleSearchRefresh(); }
        });
        searchField.setToolTipText("Searches names, IDs, emails, countries, notes and history");
        row2.add(Ui.group("Find (names, notes, history)", searchField));
        top.add(Ui.gap(6));
        top.add(wrapLeft(row2));
        updateNotificationButton();

        // quick filters and at a glance, side by side
        JPanel quickGroup = Ui.group("Quick filters");
        for (String name : quickFilterNames()) {
            JButton b = Ui.button(name, Ui.Kind.QUICK, () -> setQuickFilter(name));
            quickButtons.put(name, b);
            quickGroup.add(b);
        }
        JButton editQuick = Ui.button("Edit…", () -> Dialogs.quickFilters(this));
        editQuick.setToolTipText("Choose which filters appear here");
        quickGroup.add(editQuick);
        JPanel glanceRow = Ui.panel(new GridLayout(1, 6, 14, 0));
        String[][] gl = {{"reminders", "Due"}, {"collected", "Collected"}, {"submitted", "Submitted"}, {"emgs_passport", "EMGS pass."}, {"emgs_hold", "On hold"}, {"done", "Done"}};
        for (String[] g : gl) {
            JPanel cell = Ui.vbox();
            JLabel v = Ui.label("0", Font.BOLD, 16f, c("#243746"));
            glance.put(g[0], v);
            Ui.addAll(cell, v, Ui.label(g[1], Font.PLAIN, 11f, c("#617485")));
            glanceRow.add(cell);
        }
        JPanel row3 = Ui.panel(new Ui.WrapLayout(FlowLayout.LEFT, Theme.px(8), Theme.px(4)));
        JPanel glanceBox = new JPanel(new BorderLayout()) {
            // fills the rest of the line next to the quick filters; when there isn't room it moves to its own line
            @Override public Dimension getPreferredSize() {
                Dimension d = super.getPreferredSize();
                Insets in = row3.getInsets();
                int rest = row3.getWidth() - in.left - in.right - Theme.px(8) * 3 - quickGroup.getPreferredSize().width;
                return new Dimension(Math.max(d.width, rest), d.height);
            }
        };
        JPanel glanceGroup = Ui.group("At a glance");
        glanceGroup.setLayout(new BorderLayout());
        glanceGroup.add(glanceRow);
        glanceBox.setOpaque(false);
        glanceBox.add(glanceGroup);
        row3.add(quickGroup);
        row3.add(glanceBox);
        top.add(Ui.gap(6));
        top.add(wrapLeft(row3));
        topPort = new Collapser(top);
        page.add(topPort, BorderLayout.NORTH);
        page.addComponentListener(new ComponentAdapter() {      // re-wrap the button rows when the window changes size
            @Override public void componentResized(ComponentEvent e) { SwingUtilities.invokeLater(() -> { top.revalidate(); top.repaint(); }); }
        });

        // table
        model = new StudentModel();
        table = new StudentTable(model);
        tableScroll = Ui.scroll(table);
        hookToolbarScrolling();
        JPanel hint = Ui.panel(new BorderLayout());
        hint.setBorder(BorderFactory.createEmptyBorder(0, 18, 4, 18));
        hint.add(Ui.label("Tick the boxes to pick students. Hold Ctrl or Shift to select several rows.", Font.PLAIN, 12f, c("#52606d")), BorderLayout.WEST);
        JPanel nav = Ui.panel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        showTopBtn = Ui.button("▲ Show toolbar", () -> topPort.setOffset(0));
        showTopBtn.setToolTipText("Bring back the buttons and filters (or scroll up to the top of the list)");
        showTopBtn.setVisible(false);
        nav.add(showTopBtn);
        nav.add(Ui.button("◄ Left", () -> scrollColumns(-1)));
        nav.add(Ui.button("Columns", () -> Dialogs.columns(this)));
        nav.add(Ui.button("Right ►", () -> scrollColumns(1)));
        hint.add(nav, BorderLayout.EAST);
        JPanel center = Ui.panel(new BorderLayout());
        center.setBorder(BorderFactory.createEmptyBorder(0, 18, 0, 18));
        center.add(hint.getComponentCount() > 0 ? tableScroll : tableScroll);
        JPanel centerWrap = Ui.panel(new BorderLayout());
        centerWrap.add(hint, BorderLayout.NORTH);
        centerWrap.add(center, BorderLayout.CENTER);
        page.add(centerWrap, BorderLayout.CENTER);
        restoreColumns();

        // status bar
        JPanel bar = Ui.panel(new BorderLayout());
        bar.setBorder(BorderFactory.createEmptyBorder(6, 18, 8, 18));
        JPanel left = Ui.panel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        status = Ui.label(" ", Font.PLAIN, 12f, c("#245b52"));
        saveNotice = Ui.label(" ", Font.BOLD, 12f, c("#287343"));
        left.add(status);
        left.add(saveNotice);
        JPanel buttons = Ui.panel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        undoBtn = Ui.button("Undo last change", this::undo);
        notesBtn = Ui.button("Notes", () -> withSelected(s -> Dialogs.notes(this, s)));
        detailsBtn = Ui.button("Student details", () -> withSelected(s -> Dialogs.details(this, s)));
        historyBtn = Ui.button("History", () -> withSelected(s -> Dialogs.history(this, s)));
        archiveBtn = Ui.button("Archive", this::toggleArchive);
        sentBtn = Ui.button("Mark sent", this::toggleSent);
        for (JButton b : new JButton[]{undoBtn, notesBtn, detailsBtn, historyBtn, archiveBtn, sentBtn}) buttons.add(b);
        bar.add(left, BorderLayout.WEST);
        bar.add(buttons, BorderLayout.EAST);
        page.add(bar, BorderLayout.SOUTH);
        undoBtn.setEnabled(lastUndo != null);
        updateButtons();
        return page;
    }

    private JComponent wrapLeft(JComponent c) {
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        return c;
    }

    String themeButtonText() { return Theme.dark ? "Light mode" : "Dark mode"; }

    // ------------------------------------------------------------ data → table
    public List<Student> baseSorted(List<Student> list) {
        List<Student> out = new ArrayList<>(list);
        out.sort(Comparator.comparing((Student s) -> Util.nz(s.visaExpiry).isBlank() ? "9999-99-99" : s.visaExpiry).thenComparing(s -> Util.lower(s.name)));
        boolean rev = sortReverse;
        switch (sortColumn) {
            case "study_status" -> out.sort(rankComparator(rev ? reversed(Util.STUDY_STATUSES) : Util.STUDY_STATUSES, true));
            case "documents" -> out.sort(rankComparator(rev ? reversed(Util.RENEWAL_STATUSES) : Util.RENEWAL_STATUSES, false));
            case "visa" -> {
                List<Student> dated = new ArrayList<>(), undated = new ArrayList<>();
                for (Student s : out) (Util.asDate(s.visaExpiry) != null ? dated : undated).add(s);
                Comparator<Student> cmp = Comparator.comparing(s -> Util.asDate(s.visaExpiry));
                dated.sort(rev ? cmp.reversed() : cmp);
                out = dated;
                out.addAll(undated);
            }
            case "student_id" -> {
                List<Student> numbered = new ArrayList<>(), missing = new ArrayList<>();
                for (Student s : out) (!Util.nz(s.studentId).isBlank() ? numbered : missing).add(s);
                Comparator<Student> cmp = (a, b) -> naturalCompare(a.studentId, b.studentId);
                numbered.sort(rev ? cmp.reversed() : cmp);
                out = numbered;
                out.addAll(missing);
            }
            case "passport_expiry", "expected_completion" -> {
                java.util.function.Function<Student, LocalDate> date = s -> Util.asDate(sortColumn.equals("passport_expiry") ? s.passportExpiry : s.expectedCompletion);
                List<Student> dated = new ArrayList<>(), undated = new ArrayList<>();
                for (Student s : out) (date.apply(s) != null ? dated : undated).add(s);
                Comparator<Student> cmp = Comparator.comparing(date);
                dated.sort(rev ? cmp.reversed() : cmp);
                out = dated;
                out.addAll(undated);
            }
            case "home_address", "country", "email", "personal_email", "gender", "intake_semester", "intake_admission", "programme", "mode", "passport", "phone" -> {
                List<Student> filled = new ArrayList<>(), blank = new ArrayList<>();
                for (Student s : out) (!sortText(s).isBlank() ? filled : blank).add(s);
                Comparator<Student> cmp = (a, b) -> naturalCompare(sortText(a), sortText(b));
                filled.sort(rev ? cmp.reversed() : cmp);
                out = filled;
                out.addAll(blank);
            }
            case "name" -> {
                List<Student> named = new ArrayList<>(), missing = new ArrayList<>();
                for (Student s : out) (!Util.nz(s.name).isBlank() ? named : missing).add(s);
                Comparator<Student> cmp = Comparator.comparing(s -> Util.lower(s.name));
                named.sort(rev ? cmp.reversed() : cmp);
                out = named;
                out.addAll(missing);
            }
            default -> { }
        }
        return out;
    }

    /** Text used to sort the plain text columns. The address sorts by state, then city, then street. */
    private String sortText(Student s) {
        return switch (sortColumn) {
            case "home_address" -> (Util.lower(s.state) + " " + Util.lower(s.city) + " " + Util.lower(s.address1) + " " + Util.lower(s.address2)).isBlank() ? Util.lower(s.fullAddress()) : Util.lower(s.state) + " " + Util.lower(s.city) + " " + Util.lower(s.address1) + " " + Util.lower(s.address2);
            case "country" -> Util.lower(s.country); case "email" -> Util.lower(s.email); case "personal_email" -> Util.lower(s.personalEmail);
            case "gender" -> s.gender; case "intake_semester" -> s.intakeSemester; case "intake_admission" -> s.intakeAdmission;
            case "programme" -> Util.lower(s.programme); case "mode" -> Util.lower(s.mode); case "passport" -> s.passportNumber; case "phone" -> s.phone;
            default -> "";
        };
    }

    private static String[] reversed(String[] a) { String[] r = a.clone(); Collections.reverse(Arrays.asList(r)); return r; }

    private Comparator<Student> rankComparator(String[] order, boolean study) {
        Map<String, Integer> ranks = new HashMap<>();
        for (int i = 0; i < order.length; i++) ranks.put(order[i], i);
        return Comparator.comparing((Student s) -> !ranks.containsKey(study ? s.studyStatus : s.renewalStatus))
            .thenComparing(s -> ranks.getOrDefault(study ? s.studyStatus : s.renewalStatus, order.length));
    }

    static int naturalCompare(String a, String b) {
        List<Object[]> x = tokens(a), y = tokens(b);
        for (int i = 0; i < Math.min(x.size(), y.size()); i++) {
            int t = Integer.compare((int) x.get(i)[0], (int) y.get(i)[0]);
            if (t != 0) return t;
            int v = x.get(i)[0].equals(1) ? Long.compare((long) x.get(i)[1], (long) y.get(i)[1]) : ((String) x.get(i)[1]).compareTo((String) y.get(i)[1]);
            if (v != 0) return v;
        }
        return Integer.compare(x.size(), y.size());
    }

    private static List<Object[]> tokens(String s) {
        List<Object[]> out = new ArrayList<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)|(\\D+)").matcher(Util.nz(s).trim().toLowerCase(Locale.ROOT));
        while (m.find()) {
            if (m.group(1) != null) { try { out.add(new Object[]{1, Long.parseLong(m.group(1))}); } catch (NumberFormatException e) { out.add(new Object[]{0, m.group(1)}); } }
            else out.add(new Object[]{0, m.group(2)});
        }
        return out;
    }

    /** Which students the current filter, search and country choice show. */
    boolean matches(Student s, String mode, String query, String countryFilter, LocalDate today, int months) {
        return matches(s, mode, query, countryFilter, today, months, null);
    }

    boolean matches(Student s, String mode, String query, String countryFilter, LocalDate today, int months, Set<Integer> noteAndHistoryHits) {
        boolean archived = s.archived;
        LocalDate due = Util.reminderDate(s.visaExpiry, months);
        boolean emailDue = Util.emailDue(s, months, today);
        String monthLabel = "";
        LocalDate exp = Util.asDate(s.visaExpiry);
        if (exp != null) monthLabel = Util.MONTHS[exp.getMonthValue() - 1] + " renewals";
        if (!query.isEmpty()) {
            boolean hit = false;
            for (String v : new String[]{s.studentId, s.name, s.email, s.personalEmail, s.phone, s.phone2, s.studyStatus, s.fullAddress(), s.country, s.notes, s.passportNumber, s.programme, s.mode, s.gender, s.intakeSemester, s.intakeAdmission, s.expectedCompletion, Util.dmy(s.expectedCompletion), s.visaExpiry, Util.dmy(s.visaExpiry), s.passportExpiry, Util.dmy(s.passportExpiry)})
                if (Util.lower(v).contains(query)) { hit = true; break; }
            if (!hit && noteAndHistoryHits != null) hit = noteAndHistoryHits.contains(s.id);
            else if (!hit) {
                for (Store.Note n : store.notesFor(s.id, false)) if (Util.lower(n.note()).contains(query)) { hit = true; break; }
                if (!hit) for (Store.History h : store.historyFor(s.id))
                    if (Util.lower(h.field()).contains(query) || Util.lower(h.oldValue()).contains(query) || Util.lower(h.newValue()).contains(query)) { hit = true; break; }
            }
            if (!hit) return false;
            return true;
        }
        if (countryFilter.equals("Not set")) { if (!Util.cleanCountry(s.country).isEmpty()) return false; }
        else if (!countryFilter.equals("All countries")) {
            String sc = Util.cleanCountry(s.country), fc = Util.cleanCountry(countryFilter);
            if (!sc.equalsIgnoreCase(fc)) {
                CountryGeo.Info sg = CountryGeo.lookup(sc), fg = CountryGeo.lookup(fc);
                if (sg == null || fg == null || !sg.code().equals(fg.code())) return false;
            }
        }
        if (mode.equals("Archived students") && !archived) return false;
        if (!mode.equals("Archived students") && !mode.equals("Study Completed") && !mode.equals("Quitted") && !mode.equals("All students") && archived) return false;
        boolean returnedWait = (Util.isSubmitted(s.renewalStatus) || "Done".equals(s.renewalStatus)) && !s.passportReturned;
        return switch (mode) {
            case "Active students" -> !archived;
            case "In Study", "Defer (NonMC)", "Deferred (UnReg)", "VIVA (PG)", "Extended VIVA (PG)", "Study Completed", "Quitted" -> s.studyStatus.equals(mode);
            case "Today" -> emailDue;
            case "Due today" -> emailDue || Util.readyToStart(s, months, today) || Util.visaSoon(s, today);
            case "Reminders due" -> emailDue;
            case "Upcoming reminders" -> !s.emailSent && !Util.finished(s) && !Util.complete(s) && due != null && due.isAfter(today);
            case "Not yet" -> s.renewalStatus.equals("Not yet");
            case "Submitted to EMGS" -> Util.isSubmitted(s.renewalStatus);
            case "EMGS request passport" -> "EMGS request passport".equals(s.renewalStatus);
            case "On hold (EMGS issue)" -> "On hold (EMGS issue)".equals(s.renewalStatus);
            case "Renewal done" -> "Done".equals(s.renewalStatus);
            case "Passport expiring (6 months)" -> Util.passportSoon(s, today);
            case "Visa expiring (30 days)" -> Util.visaSoon(s, today);
            case "Passport not returned", "Waiting for passport return" -> returnedWait;
            case "Missing documents" -> Util.hasMissingDocuments(s);
            case "Ready to submit" -> s.renewalStatus.equals("Collected");
            default -> !mode.endsWith("renewals") || (!Util.complete(s) && !Util.finished(s) && mode.equals(monthLabel)) || mode.equals("All students");
        };
    }

    private LocalDate lastDay = LocalDate.now();

    /** The dashboard and reminders follow this computer's clock: when the date changes, everything updates. */
    void refreshIfNewDay() {
        if (!LocalDate.now().equals(lastDay)) refresh();
    }

    private void scheduleSearchRefresh() {
        if (searchTimer == null) {
            searchTimer = new javax.swing.Timer(150, e -> { if (!loading) refresh(); });
            searchTimer.setRepeats(false);
        }
        searchTimer.restart();
    }

    public void refresh() {
        if (searchTimer != null && searchTimer.isRunning()) searchTimer.stop();
        lastDay = LocalDate.now();
        if (table == null) return;
        Set<Integer> selected = new HashSet<>();
        for (Student s : selectedStudents()) selected.add(s.id);
        LocalDate today = LocalDate.now();
        int months = store.reminderMonths();
        String mode = (String) filterBox.getSelectedItem();
        String query = searchField.getText().trim().toLowerCase(Locale.ROOT);
        String country = (String) countryBox.getSelectedItem();
        if (country == null) country = "All countries";
        List<Student> all = store.all();
        Set<Integer> noteAndHistoryHits = query.isEmpty() ? Set.of() : store.matchingNoteAndHistoryIds(query);
        List<Student> rows = new ArrayList<>();
        for (Student s : baseSorted(all)) if (matches(s, mode, query, country, today, months, noteAndHistoryHits)) rows.add(s);
        model.set(rows, today, months);
        ticked.retainAll(idsOf(rows));
        table.clearSelection();
        for (int i = 0; i < rows.size(); i++) if (selected.contains(rows.get(i).id)) table.addRowSelectionInterval(i, i);
        for (Map.Entry<String, JButton> e : quickButtons.entrySet()) {
            JButton old = e.getValue();
            Container parent = old.getParent();
            boolean active = e.getKey().equals(mode);
            if (parent != null) {
                int idx = Arrays.asList(parent.getComponents()).indexOf(old);
                JButton nb = Ui.button(e.getKey(), active ? Ui.Kind.QUICK_ACTIVE : Ui.Kind.QUICK, () -> setQuickFilter(e.getKey()));
                parent.remove(idx);
                parent.add(nb, idx);
                e.setValue(nb);
                parent.revalidate();
                parent.repaint();
            }
        }
        // counts
        int emailDue = 0, emailSent = 0, missing = 0, notYet = 0, collected = 0, submittedOnly = 0, emgsPassport = 0, emgsHold = 0, submittedAll = 0, done = 0;
        for (Student s : all) {
            if (s.archived) continue;
            if (Util.emailDue(s, months, today)) emailDue++;
            if (s.emailSent) emailSent++;
            if (Util.hasMissingDocuments(s)) missing++;
            switch (s.renewalStatus) {
                case "Not yet" -> notYet++;
                case "Collected" -> collected++;
                case "Submitted to EMGS" -> { submittedOnly++; submittedAll++; }
                case "EMGS request passport" -> { emgsPassport++; submittedAll++; }
                case "On hold (EMGS issue)", "EMGS issue" -> { emgsHold++; submittedAll++; }
                case "Done" -> done++;
                default -> { }
            }
        }
        Map<String, Integer> counts = new LinkedHashMap<>();
        counts.put("notyet", notYet); counts.put("reminders", emailDue); counts.put("missing", missing);
        counts.put("collected", collected); counts.put("submitted", submittedOnly);
        counts.put("emgs_passport", emgsPassport); counts.put("emgs_hold", emgsHold);
        counts.put("submitted_all", submittedAll); counts.put("done", done);
        for (Map.Entry<String, Integer> e : counts.entrySet()) { JLabel gl = glance.get(e.getKey()); if (gl != null) gl.setText(String.valueOf(e.getValue())); }
        if (globalView != null) globalView.update(all);
        dashboard.update(all, counts, emailDue);
        refreshCountryChoices(all);
        status.setText(emailDue + " visa reminder(s) due  ·  " + emailSent + " email(s) sent  ·  " + rows.size() + " student(s) shown");
        updateBackupNotice();
        updateTickUi();
        updateButtons();
    }

    private static Set<Integer> idsOf(List<Student> l) { Set<Integer> s = new HashSet<>(); for (Student x : l) s.add(x.id); return s; }

    private void refreshCountryChoices(List<Student> all) {
        List<String> choices = new ArrayList<>(List.of("All countries"));
        List<String> raw = new ArrayList<>();
        for (Student s : all) raw.add(s.country);
        for (Util.CountryCount c : Util.countryCounts(raw)) choices.add(c.label());
        String current = (String) countryBox.getSelectedItem();
        loading = true;
        countryBox.setModel(new DefaultComboBoxModel<>(choices.toArray(new String[0])));
        countryBox.setSelectedItem(current != null && choices.contains(current) ? current : "All countries");
        loading = false;
    }

    public List<String> knownCountries() {
        List<String> raw = new ArrayList<>(), out = new ArrayList<>();
        for (Student s : store.all()) raw.add(s.country);
        for (Util.CountryCount c : Util.countryCounts(raw)) if (!c.label().equals("Not set")) out.add(c.label());
        return out;
    }

    /** What Programme title offers: blank, the saved list, then any other titles students already have. */
    public List<String> programmeChoices() {
        LinkedHashSet<String> out = new LinkedHashSet<>(List.of(""));
        out.addAll(store.programmes());
        TreeSet<String> used = new TreeSet<>(String.CASE_INSENSITIVE_ORDER.thenComparing(Comparator.naturalOrder()));
        for (Student s : store.all()) used.add(s.programme);
        out.addAll(used);
        return new ArrayList<>(out);
    }

    public String canonicalCountry(String v) {
        String t = Util.cleanCountry(v);
        for (String k : knownCountries()) if (k.equalsIgnoreCase(t)) return k;
        return t;
    }

    // ------------------------------------------------------------ selection helpers
    public List<Student> shownStudents() { return new ArrayList<>(model.rows); }

    public List<Student> selectedStudents() {
        List<Student> out = new ArrayList<>();
        if (table == null) return out;
        for (int r : table.getSelectedRows()) if (r >= 0 && r < model.rows.size()) out.add(model.rows.get(table.convertRowIndexToModel(r)));
        return out;
    }

    private void withSelected(java.util.function.Consumer<Student> action) {
        List<Student> sel = selectedStudents();
        if (sel.isEmpty()) { Ui.info(frame, "Select a student", "Choose a student from the list first."); return; }
        action.accept(sel.get(0));
    }

    void updateButtons() {
        if (editBtn == null) return;
        List<Student> sel = selectedStudents();
        boolean one = sel.size() == 1;
        int many = !ticked.isEmpty() ? ticked.size() : sel.size();
        bulkBtn.setEnabled(many > 0);
        removeBtn.setEnabled(many > 0);
        nextBtn.setEnabled(many > 0);
        removeBtn.setText(many > 1 ? "Remove (" + many + ")" : "Remove");
        for (JButton b : new JButton[]{editBtn, detailsBtn, historyBtn, notesBtn, sentBtn, archiveBtn}) b.setEnabled(one);
        if (one) {
            sentBtn.setText(sel.get(0).emailSent ? "Undo sent" : "Mark sent");
            archiveBtn.setText(sel.get(0).archived ? "Restore" : "Archive");
        } else { sentBtn.setText("Mark sent"); archiveBtn.setText("Archive"); }
        updateEmailButton();
    }

    private void updateEmailButton() {
        int count = !ticked.isEmpty() ? ticked.size() : selectedStudents().size();
        draftBtn.setText(count > 1 ? "Draft email (" + count + ")" : "Draft email");
        draftBtn.setEnabled(count > 0);
    }

    void updateTickUi() {
        boolean all = !model.rows.isEmpty() && ticked.containsAll(idsOf(model.rows));
        model.headerTick = all ? "■ #" : "□ #";
        updateHeaders();
        updateButtons();
    }

    List<Student> emailable() {
        if (!ticked.isEmpty()) {
            List<Student> out = new ArrayList<>();
            for (Student s : model.rows) if (ticked.contains(s.id)) out.add(s);
            return out;
        }
        return selectedStudents();
    }

    void toggleTick(int modelRow) {
        int id = model.rows.get(modelRow).id;
        if (!ticked.remove(id)) ticked.add(id);
        model.fireTableRowsUpdated(modelRow, modelRow);
        updateTickUi();
    }

    void toggleAllTicks() {
        Set<Integer> shown = idsOf(model.rows);
        if (!shown.isEmpty() && ticked.containsAll(shown)) ticked.removeAll(shown); else ticked.addAll(shown);
        model.fireTableDataChanged();
        updateTickUi();
        refreshSelectionAfterReload();
    }

    private void refreshSelectionAfterReload() { updateButtons(); }

    // ------------------------------------------------------------ view state (columns, sorting)
    void updateHeaders() {
        if (table == null) return;
        TableColumnModel cm = table.getColumnModel();
        for (int i = 0; i < cm.getColumnCount(); i++) {
            TableColumn tc = cm.getColumn(i);
            tc.setHeaderValue(model.getColumnName(tc.getModelIndex()));
        }
        table.getTableHeader().repaint();
    }

    private void restoreColumns() {
        List<String> order = new ArrayList<>(Arrays.asList(KEYS).subList(1, KEYS.length));
        try {
            List<String> saved = new ArrayList<>();
            for (Object o : Json.asList(Json.parse(store.get("last_column_order", "[]")))) saved.add(Json.str(o));
            if (!saved.isEmpty() && new HashSet<>(order).containsAll(saved) && new HashSet<>(saved).size() == saved.size()) {
                final List<String> allowed = new ArrayList<>(order);
                saved.removeIf(k -> !allowed.contains(k));
                List<String> known = new ArrayList<>();
                for (Object o : Json.asList(Json.parse(store.get("last_known_columns", "[]")))) known.add(Json.str(o));
                if (known.isEmpty()) known = new ArrayList<>(Arrays.asList("name", "student_id", "country", "study_status", "email", "phone", "home_address", "visa", "reminder", "passport", "passport_returned", "documents", "complete"));
                for (String k : order) if (!known.contains(k) && !saved.contains(k)) {   // a new column goes right after the column it normally follows
                    int at = saved.size();
                    for (int i = order.indexOf(k) - 1; i >= 0; i--) if (saved.contains(order.get(i))) { at = saved.indexOf(order.get(i)) + 1; break; }
                    saved.add(at, k);
                }
                if (!saved.contains("name")) saved.add(0, "name");
                if (!saved.contains("visa")) saved.add("visa");
                order = saved;
            }
        } catch (RuntimeException ignored) { }
        Map<String, Integer> widths = new HashMap<>();
        try { for (Map.Entry<String, Object> e : Json.asMap(Json.parse(store.get("last_column_widths", "{}"))).entrySet()) widths.put(e.getKey(), Math.max(Theme.px(70), Math.min(900, (int) Math.round(Double.parseDouble(Json.str(e.getValue())) * Theme.zoom)))); }   // widths are saved at size 100%
        catch (RuntimeException ignored) { }
        applyColumns(order, widths, false);
    }

    List<String> visibleColumns() {
        List<String> out = new ArrayList<>();
        TableColumnModel cm = table.getColumnModel();
        for (int i = 1; i < cm.getColumnCount(); i++) out.add(KEYS[cm.getColumn(i).getModelIndex()]);
        return out;
    }

    void applyColumns(List<String> order, Map<String, Integer> widths, boolean keepCurrent) {
        Map<String, Integer> w = new HashMap<>(widths);
        if (keepCurrent && table.getColumnModel().getColumnCount() > 0) {
            TableColumnModel cm = table.getColumnModel();
            for (int i = 0; i < cm.getColumnCount(); i++) w.putIfAbsent(KEYS[cm.getColumn(i).getModelIndex()], cm.getColumn(i).getWidth());
        }
        table.setAutoCreateColumnsFromModel(false);
        TableColumnModel cm = new DefaultTableColumnModel();
        cm.addColumn(makeColumn(0, Theme.px(76)));
        for (String key : order) {
            int idx = Arrays.asList(KEYS).indexOf(key);
            if (idx > 0) cm.addColumn(makeColumn(idx, w.getOrDefault(key, Theme.px(WIDTHS[idx]))));
        }
        table.setColumnModel(cm);
        table.getTableHeader().setColumnModel(cm);
        updateHeaders();
    }

    private TableColumn makeColumn(int idx, int width) {
        TableColumn tc = new TableColumn(idx, width);
        tc.setMinWidth(idx == 0 ? Theme.px(76) : Theme.px(50));
        tc.setHeaderValue(model.getColumnName(idx));
        tc.setCellRenderer(table.renderer);
        if (idx == 0) { tc.setMaxWidth(Theme.px(90)); }
        String key = KEYS[idx];
        if (EDITABLE.contains(key)) {
            switch (key) {
                case "study_status" -> tc.setCellEditor(new PopupEditor(Util.STUDY_STATUSES, false));
                case "documents" -> tc.setCellEditor(new PopupEditor(Util.RENEWAL_STATUSES, false));
                case "mode" -> tc.setCellEditor(new PopupEditor(Util.MODES, true));   // pick one or type your own
                case "programme" -> tc.setCellEditor(new PopupEditor(this::programmeChoices));
                default -> tc.setCellEditor(new PopupEditor(new String[]{"No", "Yes"}, false));   // passport_returned, complete, online_payment
            }
        }
        return tc;
    }

    void saveViewState() {
        if (table == null) return;
        store.set("last_view_filter", filterBox.getSelectedItem());
        store.set("last_sort_column", sortColumn);
        store.set("last_sort_reverse", sortReverse ? "1" : "0");
        store.set("last_column_order", Json.stringify(new ArrayList<Object>(visibleColumns())));
        store.set("last_known_columns", Json.stringify(new ArrayList<Object>(Arrays.asList(KEYS).subList(1, KEYS.length))));
        Map<String, Object> widths = new LinkedHashMap<>();
        TableColumnModel cm = table.getColumnModel();
        for (int i = 1; i < cm.getColumnCount(); i++) widths.put(KEYS[cm.getColumn(i).getModelIndex()], Math.round(cm.getColumn(i).getWidth() / Theme.zoom));
        store.set("last_column_widths", Json.stringify(widths));
        store.save();
    }

    private void scrollColumns(int dir) {
        JScrollBar bar = tableScroll.getHorizontalScrollBar();
        bar.setValue(bar.getValue() + dir * tableScroll.getViewport().getWidth() * 3 / 4);
        saveViewState();
    }

    void sortBy(String column) {
        if (column.equals(sortColumn)) sortReverse = !sortReverse; else { sortColumn = column; sortReverse = false; }
        refresh();
        saveViewState();
    }

    String sortColumn() { return sortColumn; }
    boolean sortReverse() { return sortReverse; }

    static final List<String> DEFAULT_QUICK = List.of("In Study", "VIVA (PG)", "Today", "Submitted to EMGS", "Passport not returned", "Upcoming reminders");
    static final int MAX_QUICK = 8;

    /** The filters shown as Quick filter buttons, in the order the user chose (Edit… button). */
    List<String> quickFilterNames() {
        List<String> out = new ArrayList<>();
        try { for (Object o : Json.asList(Json.parse(store.get("quick_filters", "[]")))) { String n = Json.str(o); if (Arrays.asList(FILTERS).contains(n) && !out.contains(n)) out.add(n); } }
        catch (RuntimeException ignored) { }
        if (out.isEmpty()) out.addAll(DEFAULT_QUICK);
        return out.size() > MAX_QUICK ? out.subList(0, MAX_QUICK) : out;
    }

    void setQuickFilters(List<String> names) {
        saveViewState();
        store.set("quick_filters", Json.stringify(new ArrayList<Object>(names)));
        store.save();
        rebuild();
        showSaved("Quick filters updated");
    }

    void setQuickFilter(String name) {
        filterBox.setSelectedItem(name);
    }

    public void showList(String filter, String country, String search) {
        if (topPort != null) topPort.setOffset(0);
        loading = true;
        filterBox.setSelectedItem(filter);
        countryBox.setSelectedItem(country == null ? "All countries" : country);
        searchField.setText(search == null ? "" : search);
        loading = false;
        tabs.setSelectedIndex(2);
        saveViewState();
        refresh();
    }

    /** Jumps to Student list filtered to the student's country, selects them, and opens their details dialog. */
    public void showStudentInList(Student target) {
        if (target == null) return;
        String c = Util.cleanCountry(target.country);
        showList("All students", c.isEmpty() ? "All countries" : canonicalCountry(c), null);
        for (int i = 0; i < model.rows.size(); i++) {
            if (model.rows.get(i).id == target.id) {
                int viewRow = table.convertRowIndexToView(i);
                table.setRowSelectionInterval(viewRow, viewRow);
                table.scrollRectToVisible(table.getCellRect(viewRow, 0, true));
                break;
            }
        }
        SwingUtilities.invokeLater(() -> Dialogs.details(this, target));
    }

    // ------------------------------------------------------------ saving helpers
    public boolean saveStore() {
        if (store.save()) return true;
        showSaveError();
        return false;
    }

    public void showSaveError() {
        if (store.lastSaveError.isEmpty()) return;
        Ui.error(frame, "Couldn't save changes", "Your changes could not be written to:\n" + store.file + "\n\n" + store.lastSaveError);
    }

    public void showSaved(String message) {
        saveNotice.setText(message);
        if (saveNoticeTimer == null) {
            saveNoticeTimer = new javax.swing.Timer(2600, e -> saveNotice.setText(" "));
            saveNoticeTimer.setRepeats(false);
        }
        saveNoticeTimer.restart();
    }

    public void setUndo(List<Store.UndoItem> items) {
        lastUndo = new ArrayList<>(items);
        Set<Integer> keep = new HashSet<>();
        for (Store.UndoItem item : lastUndo) keep.add(item.id());
        store.pruneOrphanNotes(keep);
        if (undoBtn != null) undoBtn.setEnabled(true);
    }

    public void setUndo(Student before) { setUndo(List.of(new Store.UndoItem(before.id, before.copy()))); }

    public void clearUndo() {
        lastUndo = null;
        if (undoBtn != null) undoBtn.setEnabled(false);
    }

    private void undo() {
        if (lastUndo == null || lastUndo.isEmpty()) return;
        int n = lastUndo.size();
        if (!Ui.confirm(frame, "Undo last change?", n == 1 ? "Undo the most recent saved student change?" : "Undo the most recent action for " + n + " student records?")) return;
        for (int i = n - 1; i >= 0; i--) store.restore(lastUndo.get(i).id(), lastUndo.get(i).before());
        store.pruneOrphanNotes(Set.of());
        boolean saved = saveStore();
        lastUndo = null;
        undoBtn.setEnabled(false);
        refresh();
        if (saved) showSaved("Change undone");
    }

    /** A cell edited straight in the list (study status, passport returned, renewal progress). */
    void saveInlineEdit(Student s, String key, String value) {
        Student before = s.copy();
        String label, old, now = value;
        switch (key) {
            case "study_status" -> { label = "Study status"; old = before.studyStatus; if (Arrays.asList(Util.STUDY_STATUSES).contains(value)) s.studyStatus = value; }
            case "passport_returned" -> { label = "Passport returned"; old = before.passportReturned ? "Yes" : "No"; s.passportReturned = value.equals("Yes"); }
            case "online_payment" -> { label = "Online payment"; old = before.onlinePayment ? "Yes" : "No"; s.onlinePayment = value.equals("Yes"); }
            case "mode" -> { label = "Mode"; old = before.mode; s.mode = value.trim(); now = value.trim(); }
            case "programme" -> { label = "Programme"; old = before.programme; s.programme = value; }
            case "complete" -> {
                label = "Documents complete"; old = Util.missingDocuments(before).isEmpty() ? "Yes" : "No";
                boolean yes = value.equals("Yes");
                s.checklistPassportReceived = yes; s.photoReceived = yes; s.formsReceived = yes; s.lastResultReceived = yes; s.otherDocumentsReceived = yes;
                if (yes) s.customMissingDocuments = "";
            }
            default -> { label = "Renewal status"; old = before.renewalStatus; if (Arrays.asList(Util.RENEWAL_STATUSES).contains(value)) s.applyStatusFlags(value); }
        }
        store.record(s, label, old, now);
        boolean saved = saveStore();
        setUndo(before);
        SwingUtilities.invokeLater(() -> {
            refresh();
            if (saved) showSaved("Saved");
        });
    }

    // ------------------------------------------------------------ actions
    public void editStudent(Student s) { Dialogs.studentForm(this, s); }
    private void editSelected() { withSelected(this::editStudent); }

    /** Removes every ticked student (or the selected rows) after one confirmation; one undo brings them all back. */
    private void removeSelected() {
        List<Student> list = emailable();
        if (list.isEmpty()) { Ui.info(frame, "Select a student", "Tick one or more students (or select a row) first."); return; }
        String what;
        if (list.size() == 1) what = "Remove " + list.get(0).name + " from this list?";
        else {
            StringBuilder names = new StringBuilder();
            for (int i = 0; i < Math.min(8, list.size()); i++) names.append("\n  \u2022 ").append(list.get(i).name);
            if (list.size() > 8) names.append("\n  and ").append(list.size() - 8).append(" more");
            what = "Remove " + list.size() + " students from this list?" + names;
        }
        if (!Ui.confirm(frame, list.size() == 1 ? "Remove student" : "Remove " + list.size() + " students", what + "\n\nYou can undo this right after.")) return;
        List<Store.UndoItem> undo = new ArrayList<>();
        for (Student s : list) { undo.add(new Store.UndoItem(s.id, s.copy())); store.remove(s.id); ticked.remove(s.id); }
        setUndo(undo);
        boolean saved = saveStore();
        refresh();
        if (saved) showSaved(Util.plural(list.size(), "student") + " removed \u00b7 undo is available");
    }

    private void toggleArchive() {
        withSelected(s -> {
            if (!s.archived && !Ui.confirm(frame, "Confirm archive", "Archive " + s.name + "?\n\nStudent ID: " + (s.studentId.isEmpty() ? "not provided" : s.studentId) + "\nVisa expiry: " + (s.visaExpiry.isEmpty() ? "not provided" : s.visaExpiry) + "\nPassport number: " + (s.passportNumber.isEmpty() ? "not provided" : s.passportNumber) + "\n\nYou can restore this record from Archived students.")) return;
            Student before = s.copy();
            boolean was = s.archived;
            s.archived = !was;
            store.record(s, "Archive status", was ? "Archived" : "Active", was ? "Active" : "Archived");
            setUndo(before);
            boolean saved = saveStore();
            refresh();
            if (saved) showSaved("Archive status changed · undo is available");
        });
    }

    private void toggleSent() {
        withSelected(s -> {
            Student before = s.copy();
            if (s.emailSent) {
                s.emailSent = false; s.emailSentDate = "";
                store.record(s, "Email status", "Sent", "Not sent");
            } else markSent(s);
            setUndo(before);
            boolean saved = saveStore();
            refresh();
            if (saved) showSaved("Email status changed · undo is available");
        });
    }

    public void markSent(Student s) {
        LocalDate on = LocalDate.now();
        s.emailSent = true;
        s.emailSentDate = on.toString();
        store.record(s, "Email status", "Not sent", "Sent on " + on);
    }

    private void draftEmail() {
        List<Student> sel = emailable();
        if (sel.isEmpty()) { Ui.info(frame, "Select a student", "Tick one or more students first (or select a row)."); return; }
        Dialogs.batchEmail(this, sel);
    }

    public void clearTicks() { ticked.clear(); }

    private void importFile() {
        FileDialog fd = new FileDialog(frame, "Choose a student list", FileDialog.LOAD);
        fd.setFilenameFilter((d, n) -> n.toLowerCase(Locale.ROOT).matches(".*\\.(csv|xlsx|docx)"));
        fd.setFile("*.csv;*.xlsx;*.docx");
        fd.setVisible(true);
        if (fd.getFile() == null) return;
        Path path = Paths.get(fd.getDirectory(), fd.getFile());
        try {
            List<List<String>> rows = Dialogs.readTable(path);
            if (Importer.isProgrammeList(rows)) { Dialogs.addProgrammeTitles(this, frame, rows); return; }
            int headerAt = Importer.findHeaderRow(rows);   // skips title lines / blank rows above the headings
            if (headerAt > 0) rows = new ArrayList<>(rows.subList(headerAt, rows.size()));
            if (rows.size() == 1) throw new IllegalArgumentException("This file only has the heading row and no students yet.\n\nFill in one row per student under the headings, save the file, then import it again.");
            if (rows.size() < 2) throw new IllegalArgumentException("I couldn't find a table with a header row and student data.");
            Dialogs.columnMapping(this, rows, path.getFileName().toString());
        } catch (Exception e) {
            Ui.error(frame, "Couldn't import file", e.getMessage() + "\n\nUse a header row with columns such as Name, Email, Phone/Ext, Visa Expiry and Passport Number.");
        }
    }

    // ------------------------------------------------------------ dashboard helpers
    public void showDueToday() { Dialogs.dueToday(this); }
    public void showCountries(String selected) { Dialogs.countries(this, selected); }

    // ------------------------------------------------------------ theme
    void toggleTheme() {
        saveViewState();
        boolean toDark = !Theme.dark;
        store.set("theme", toDark ? "dark" : "light");
        store.save();
        Theme.apply(toDark);
        rebuild();
    }

    // ------------------------------------------------------------ size of text and buttons
    /** The saved size, or the automatic one that fits this screen. */
    float zoomSetting() {
        String z = store.get("ui_zoom", "auto");
        if (!z.equals("auto")) try {
            float parsed = Float.parseFloat(z);
            if (Float.isFinite(parsed)) return Math.max(Theme.ZOOM_MIN, Math.min(Theme.ZOOM_MAX, parsed));
        } catch (NumberFormatException ignored) { }
        return Theme.autoZoom();
    }

    /** delta > 0 bigger, delta < 0 smaller, 0 = back to automatic. */
    void changeZoom(float delta) {
        float z = delta == 0 ? Theme.autoZoom() : Math.max(Theme.ZOOM_MIN, Math.min(Theme.ZOOM_MAX, Math.round((Theme.zoom + delta) * 20) / 20f));
        if (delta != 0 && Math.abs(z - Theme.zoom) < 0.001f) return;
        saveViewState();
        store.set("ui_zoom", delta == 0 ? "auto" : String.valueOf(z));
        store.save();
        Theme.zoom = z;
        rebuild();
        showSaved("Size " + Math.round(z * 100) + "%" + (delta == 0 ? " (automatic)" : "") + "  ·  Ctrl + / Ctrl - to change, Ctrl 0 for automatic");
    }

    /** Smaller / bigger buttons shown at the top right of both tabs. */
    JButton[] sizeButtons() {
        JButton minus = Ui.button("A−", () -> changeZoom(-0.05f)), plus = Ui.button("A+", () -> changeZoom(0.05f));
        minus.setToolTipText("Make text and buttons smaller (Ctrl -)");
        plus.setToolTipText("Make text and buttons bigger (Ctrl +). Ctrl 0 = automatic size for this screen");
        return new JButton[]{minus, plus};
    }

    /** Builds the whole window again (after a theme or size change), keeping the tab, search and country. */
    void rebuild() {
        int tab = tabs.getSelectedIndex();
        String search = searchField.getText();
        Object country = countryBox.getSelectedItem();
        Theme.install();
        buildUi();
        loading = true;
        searchField.setText(search);
        refresh();
        loading = true;
        if (country != null) countryBox.setSelectedItem(country);
        loading = false;
        refresh();
        tabs.setSelectedIndex(tab);
    }

    // ------------------------------------------------------------ backups & notifications
    private void autoBackup() {
        new Thread(() -> {
            try { store.runAutoBackup(false, false); }
            finally { SwingUtilities.invokeLater(this::updateBackupNotice); }
        }, "auto-backup").start();
    }

    public void updateBackupNotice() {
        if (backupNotice == null) return;
        String stamp = store.get("last_backup_at", "");
        if (stamp.isEmpty()) { backupNotice.setText("Backup needed · never"); backupNotice.setForeground(c("#a8323e")); return; }
        try {
            LocalDate d = java.time.OffsetDateTime.parse(stamp).toLocalDate();
            long age = java.time.temporal.ChronoUnit.DAYS.between(d, LocalDate.now());
            if (age >= 30) { backupNotice.setText("Backup needed · " + age + " days old"); backupNotice.setForeground(c("#a8323e")); }
            else { backupNotice.setText("Last backup · " + Util.fmt(d)); backupNotice.setForeground(c("#397d4c")); }
        } catch (RuntimeException e) { backupNotice.setText("Backup needed · date unknown"); backupNotice.setForeground(c("#a8323e")); }
    }

    void updateNotificationButton() {
        if (notifyBtn == null) return;
        JButton btn = notifyBtn;
        new Thread(() -> {
            boolean on = Notifier.enabled();
            SwingUtilities.invokeLater(() -> { btn.setText(on ? "Turn off daily notifications" : "Enable daily notifications"); btn.getParent().revalidate(); });
        }, "task-check").start();
    }

    private void toggleNotifications() {
        if (!Notifier.windows()) { Ui.info(frame, "Windows only", "Daily notifications use Windows Task Scheduler, so they only work on Windows."); return; }
        JButton btn = notifyBtn;
        if (btn != null) btn.setEnabled(false);
        new Thread(() -> {
            boolean currentlyOn = Notifier.enabled();
            SwingUtilities.invokeLater(() -> {
                if (currentlyOn) {
                    if (!Ui.confirm(frame, "Turn off daily notifications?", "Windows will stop checking for reminders while the app is closed. You can turn them back on later.")) {
                        if (btn != null) btn.setEnabled(true);
                        return;
                    }
                    new Thread(() -> {
                        String err = Notifier.delete();
                        SwingUtilities.invokeLater(() -> {
                            if (!err.isEmpty()) Ui.error(frame, "Couldn't turn off notifications", err);
                            if (btn != null) btn.setEnabled(true);
                            updateNotificationButton();
                        });
                    }, "toggle-notify-off").start();
                } else {
                    new Thread(() -> {
                        String cmd = Notifier.taskCommand();
                        String err = Notifier.createTask();
                        SwingUtilities.invokeLater(() -> {
                            if (!err.isEmpty()) Ui.error(frame, "Couldn't enable notifications", err);
                            else {
                                store.set("notification_task_command", cmd);
                                store.unset("last_notification_date");
                                saveStore();
                                Ui.info(frame, "Daily notifications enabled", "Windows will check for visa reminders every day at 9:00 AM while you're signed in.");
                            }
                            if (btn != null) btn.setEnabled(true);
                            updateNotificationButton();
                        });
                    }, "toggle-notify-on").start();
                }
            });
        }, "toggle-notify").start();
    }

    /** Saves the dashboard as a PDF into a dedicated PDFs folder (auto-numbering copies on the same day), then opens it. */
    void exportDashboardPdf() {
        Path pdfDir = DataDialogs.pdfsDir();
        String base = "Students Tracker dashboard " + LocalDate.now();
        String defaultName = base + ".pdf";
        int copy = 1;
        while (Files.exists(pdfDir.resolve(defaultName))) {
            defaultName = base + " (" + copy++ + ").pdf";
        }
        Path p = DataDialogs.saveFile(frame, "Save the dashboard as a PDF", pdfDir, defaultName);
        if (p == null) return;
        String name = p.getFileName().toString();
        if (!name.toLowerCase(Locale.ROOT).endsWith(".pdf")) p = p.resolveSibling(name + ".pdf");
        final Path out = p;
        showSaved("Creating dashboard PDF…");
        new Thread(() -> {
            try {
                PdfExport.export(store, out);
                SwingUtilities.invokeLater(() -> {
                    showSaved("Dashboard PDF saved");
                    try { Desktop.getDesktop().open(out.toFile()); }
                    catch (Exception e) { Ui.info(frame, "PDF saved", "Your dashboard was saved to:\n" + out); }
                });
            } catch (java.io.IOException | RuntimeException e) {
                SwingUtilities.invokeLater(() -> Ui.error(frame, "Couldn't save the PDF", "The PDF wasn't saved to:\n" + out + "\n\n" + e.getMessage() + "\n\nIf the file is open in another program, close it and try again."));
            }
        }, "pdf-export").start();
    }

    private void checkNotificationsOnOpen() {
        LocalDate today = LocalDate.now();
        int months = store.reminderMonths();
        String todayStr = today.toString();
        String savedTaskCmd = store.get("notification_task_command", "");
        boolean alreadyNotifiedToday = todayStr.equals(store.get("last_notification_date", ""));
        int visaDue = 0, soon = 0, ready = 0;
        for (Student s : store.active()) {
            if (Util.emailDue(s, months, today)) visaDue++;
            if (Util.visaSoon(s, today)) soon++;
            if (Util.readyToStart(s, months, today)) ready++;
        }
        String toastMsg = Notifier.dueSummary(visaDue, soon, ready);
        new Thread(() -> {
            if (!Notifier.enabled()) return;
            String expectedCmd = Notifier.taskCommand();
            boolean synced = false;
            if (Notifier.windows() && !savedTaskCmd.equals(expectedCmd)) {
                String syncErr = Notifier.createTask();
                if (syncErr.isEmpty()) synced = true;
                else SwingUtilities.invokeLater(() -> showSaved("Daily reminder task couldn't be updated: " + syncErr));
            }
            boolean markNotified = false;
            if (!alreadyNotifiedToday) {
                markNotified = toastMsg.isEmpty() || Notifier.toast("Students Tracker", toastMsg);
            }
            final boolean finalSynced = synced;
            final boolean finalMark = markNotified;
            if (finalSynced || finalMark) {
                SwingUtilities.invokeLater(() -> {
                    if (finalSynced) store.set("notification_task_command", expectedCmd);
                    if (finalMark) store.set("last_notification_date", todayStr);
                    store.save();
                });
            }
        }, "notify").start();
        if (visaDue + soon + ready > 0) {
            Toolkit.getDefaultToolkit().beep();
            // Show the "Due today" list every time the app opens (not on top of the how-to window).
            if (!helpOnStart()) SwingUtilities.invokeLater(() -> Dialogs.dueToday(this));
        }
    }

    /** The how-to guide opens on the very first run only, or every start if the user ticks the box. */
    boolean helpOnStart() { return !store.get("help_seen", "0").equals("1") || store.get("show_help_on_start", "0").equals("1"); }

    // ------------------------------------------------------------ toolbar that scrolls away
    /** Scrolling down the list first slides the buttons and filters up out of view, then scrolls the students.
     *  Scrolling back up to the top of the list brings them back. */
    private void hookToolbarScrolling() {
        JScrollBar v = tableScroll.getVerticalScrollBar();
        MouseWheelListener[] normal = tableScroll.getMouseWheelListeners();
        for (MouseWheelListener l : normal) tableScroll.removeMouseWheelListener(l);
        tableScroll.addMouseWheelListener(e -> {
            int dy = (int) Math.round(e.getPreciseWheelRotation() * 40);
            if (!e.isShiftDown() && dy != 0) {
                if (dy > 0 && topPort.offset < topPort.max()) { topPort.setOffset(topPort.offset + dy); e.consume(); return; }
                if (dy < 0 && v.getValue() == 0 && topPort.offset > 0) { topPort.setOffset(topPort.offset + dy); e.consume(); return; }
            }
            for (MouseWheelListener l : normal) l.mouseWheelMoved(e);
        });
        // dragging the scroll bar or moving with the keyboard also tucks the toolbar away
        v.addAdjustmentListener(e -> { if (v.getValue() > 0 && topPort.offset < topPort.max()) SwingUtilities.invokeLater(() -> topPort.setOffset(topPort.max())); });
        // scrolling over the toolbar itself moves it too
        topPort.addMouseWheelListener(e -> topPort.setOffset(topPort.offset + (int) Math.round(e.getPreciseWheelRotation() * 40)));
    }

    /** A column of toolbar rows that always takes the full width of the window. */
    static final class ScrollTop extends JPanel implements Scrollable {
        ScrollTop() { setLayout(new BoxLayout(this, BoxLayout.Y_AXIS)); setOpaque(false); }
        public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return 16; }
        public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return 64; }
        public boolean getScrollableTracksViewportWidth() { return true; }
        public boolean getScrollableTracksViewportHeight() { return false; }
    }

    /** Shows the toolbar with its top part hidden by "offset" pixels (0 = all of it, max = none of it). */
    final class Collapser extends JViewport {
        int offset;
        Collapser(JComponent view) { setView(view); setOpaque(true); setBackground(BG); }
        int max() { return getView().getPreferredSize().height; }
        @Override public Dimension getPreferredSize() { Dimension d = getView().getPreferredSize(); return new Dimension(d.width, Math.max(0, d.height - offset)); }
        @Override public void doLayout() { super.doLayout(); setViewPosition(new Point(0, Math.min(offset, max()))); }
        void setOffset(int o) {
            o = Math.max(0, Math.min(max(), o));
            if (o == offset) return;
            offset = o;
            if (showTopBtn != null) showTopBtn.setVisible(offset > 0);
            revalidate();
            repaint();
            Container p = getParent();
            if (p != null) { p.revalidate(); p.repaint(); }
        }
    }

    // ------------------------------------------------------------ table classes
    final class StudentModel extends AbstractTableModel {
        List<Student> rows = new ArrayList<>();
        LocalDate today = LocalDate.now();
        int months = 3;
        String headerTick = "□ #";

        void set(List<Student> r, LocalDate t, int m) { rows = r; today = t; months = m; fireTableDataChanged(); }
        @Override public int getRowCount() { return rows.size(); }
        @Override public int getColumnCount() { return KEYS.length; }
        @Override public String getColumnName(int c) {
            if (c == 0) return headerTick;
            String k = KEYS[c];
            String arrow = k.equals(sortColumn) ? (sortReverse ? " ↓" : " ↑") : "";
            return LABELS[c] + arrow;
        }
        @Override public boolean isCellEditable(int r, int c) { return EDITABLE.contains(KEYS[c]); }
        @Override public Object getValueAt(int r, int c) { return text(rows.get(r), KEYS[c], r); }
        @Override public void setValueAt(Object v, int r, int c) {
            String cur = String.valueOf(text(rows.get(r), KEYS[c], r));
            if (!String.valueOf(v).equals(cur)) saveInlineEdit(rows.get(r), KEYS[c], String.valueOf(v));
        }

        String text(Student s, String key, int row) {
            LocalDate due = Util.reminderDate(s.visaExpiry, months);
            switch (key) {
                case "tick": return (ticked.contains(s.id) ? "■ " : "□ ") + (row + 1);
                case "name": return (!Util.finished(s) && !Util.complete(s) && !s.emailSent && due != null && !due.isAfter(today)) ? "▲ " + s.name : s.name;
                case "student_id": return s.studentId;
                case "country": return s.country;
                case "study_status": return s.studyStatus;
                case "email": return s.email;
                case "phone": return s.phone;
                case "home_address": return s.fullAddress();
                case "personal_email": return s.personalEmail;
                case "gender": return s.gender;
                case "intake_semester": return s.intakeSemester;
                case "intake_admission": return s.intakeAdmission;
                case "expected_completion": return Util.dmy(s.expectedCompletion);
                case "programme": return s.programme;
                case "mode": return s.mode;
                case "visa": return Util.visaSoon(s, today) ? "▲ " + Util.dmy(s.visaExpiry) : Util.dmy(s.visaExpiry);
                case "reminder": return due != null ? Util.fmtDMY(due) : "Add visa date";
                case "passport": return s.passportNumber;
                case "passport_expiry": return Util.passportSoon(s, today) ? "▲ " + Util.dmy(s.passportExpiry) : Util.dmy(s.passportExpiry);
                case "passport_returned": return s.passportReturned ? "Yes" : "No";
                case "documents": return s.renewalStatus.isEmpty() ? "Not yet" : s.renewalStatus;
                case "complete": return Util.missingDocuments(s).isEmpty() ? "Yes" : "No";
                case "online_payment": return s.onlinePayment ? "Yes" : "No";
                default: return "";
            }
        }

        String tag(Student s) {
            LocalDate due = Util.reminderDate(s.visaExpiry, months);
            if (Util.finished(s)) return "sent";   // Study Completed / Quitted: green, no reminders
            if (Util.complete(s)) return "sent";   // Complete = Yes: renewal finished, green, no reminders
            if (s.emailSent) return "sent";
            if (due != null && !due.isAfter(today)) return "overdue";
            if (due != null && !due.isAfter(today.plusDays(30))) return "soon";
            return "normal";
        }
    }

    /** A combo box editor that opens its list as soon as you click the cell. */
    static final class PopupEditor extends DefaultCellEditor {
        private final boolean editable;
        private java.util.function.Supplier<List<String>> choices;   // set when the list can change while the app is open
        PopupEditor(String[] values, boolean editable) {
            super(new JComboBox<>(values));
            this.editable = editable;
            ((JComboBox<?>) editorComponent).setEditable(editable);
            setClickCountToStart(1);
        }
        PopupEditor(java.util.function.Supplier<List<String>> choices) {
            super(new Ui.WideCombo(new String[0]));
            this.editable = false;
            this.choices = choices;
            setClickCountToStart(1);
        }
        @Override public Component getTableCellEditorComponent(JTable t, Object value, boolean sel, int r, int c) {
            @SuppressWarnings("unchecked") JComboBox<String> box = (JComboBox<String>) editorComponent;
            if (choices != null) box.setModel(new DefaultComboBoxModel<>(choices.get().toArray(new String[0])));
            box.setSelectedItem(String.valueOf(value).replace(" ▼", ""));
            if (!editable) SwingUtilities.invokeLater(() -> { if (box.isShowing()) box.showPopup(); });   // typeable combos (Mode) let you click and write
            return box;
        }
    }

    final class StudentTable extends JTable {
        final TableCellRenderer renderer = new Renderer();
        int hoverRow = -1, hoverCol = -1;

        StudentTable(StudentModel m) {
            super(m);
            Ui.table(this);
            setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
            setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
            putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
            setFont(font(Font.PLAIN, 13f));
            getTableHeader().setPreferredSize(new Dimension(100, Theme.px(34)));
            getSelectionModel().addListSelectionListener(e -> { if (!e.getValueIsAdjusting()) updateButtons(); });
            getTableHeader().addMouseListener(new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent e) {
                    int col = getTableHeader().columnAtPoint(e.getPoint());
                    if (col < 0) return;
                    int idx = getColumnModel().getColumn(col).getModelIndex();
                    if (idx == 0) toggleAllTicks();
                    else if (SORTABLE.containsKey(KEYS[idx])) sortBy(KEYS[idx]);
                }
                @Override public void mouseReleased(MouseEvent e) { SwingUtilities.invokeLater(App.this::saveViewState); }
            });
            addMouseMotionListener(new MouseMotionAdapter() {
                @Override public void mouseMoved(MouseEvent e) {
                    int r = rowAtPoint(e.getPoint()), c = columnAtPoint(e.getPoint());
                    boolean edit = r >= 0 && c >= 0 && EDITABLE.contains(KEYS[getColumnModel().getColumn(c).getModelIndex()]);
                    int nr = edit ? r : -1, nc = edit ? c : -1;
                    if (nr != hoverRow || nc != hoverCol) { hoverRow = nr; hoverCol = nc; repaint(); }
                    setCursor(edit ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : Cursor.getDefaultCursor());
                }
            });
            addMouseListener(new MouseAdapter() {
                @Override public void mouseExited(MouseEvent e) { hoverRow = hoverCol = -1; repaint(); }
                @Override public void mouseClicked(MouseEvent e) {
                    int r = rowAtPoint(e.getPoint()), c = columnAtPoint(e.getPoint());
                    if (r < 0 || c < 0) return;
                    String key = KEYS[getColumnModel().getColumn(c).getModelIndex()];
                    if (e.getClickCount() == 2 && !EDITABLE.contains(key) && !key.equals("tick")) Dialogs.details(App.this, model.rows.get(r));
                }
            });
        }

        @Override public void changeSelection(int row, int col, boolean toggle, boolean extend) {
            if (col >= 0 && getColumnModel().getColumn(col).getModelIndex() == 0) { if (row >= 0) toggleTick(row); return; }
            super.changeSelection(row, col, toggle, extend);
        }

        @Override public JToolTip createToolTip() {
            JToolTip tip = super.createToolTip();
            tip.putClientProperty("html.disable", Boolean.TRUE);
            return tip;
        }

        @Override public String getToolTipText(MouseEvent e) {
            int r = rowAtPoint(e.getPoint()), c = columnAtPoint(e.getPoint());
            if (r < 0 || c < 0) return null;
            String v = String.valueOf(getValueAt(r, c));
            return v.length() > 28 ? v : null;
        }

        final class Renderer extends DefaultTableCellRenderer {
            Renderer() { putClientProperty("html.disable", Boolean.TRUE); }
            @Override public Component getTableCellRendererComponent(JTable t, Object value, boolean sel, boolean focus, int r, int c) {
                int idx = getColumnModel().getColumn(c).getModelIndex();
                String key = KEYS[idx];
                Student s = model.rows.get(r);
                String text = String.valueOf(value);
                if (EDITABLE.contains(key) && r == hoverRow && c == hoverCol) text += " ▼";
                super.getTableCellRendererComponent(t, text, sel, false, r, c);
                setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
                setFont(font(key.equals("name") ? Font.BOLD : Font.PLAIN, 13f));
                Color bg, fg;
                switch (model.tag(s)) {
                    case "sent" -> { bg = c("#d8f0dc"); fg = c("#174d25"); }
                    case "overdue" -> { bg = c("#f8d7da"); fg = c("#5c171d"); }
                    case "soon" -> { bg = c("#fff1b8"); fg = c("#594500"); }
                    default -> { bg = CARD; fg = TEXT; }
                }
                if (key.equals("visa") && Util.visaSoon(s, model.today)) { fg = c("#a8323e"); setFont(font(Font.BOLD, 13f)); }
                if (key.equals("complete") && String.valueOf(value).startsWith("Yes")) { bg = c("#d8f0dc"); fg = c("#174d25"); setFont(font(Font.BOLD, 13f)); }
                if (sel) { bg = c("#cfe2e8"); fg = TEXT; if (!Theme.dark) bg = bg.darker(); }
                setBackground(bg);
                setForeground(fg);
                setOpaque(true);
                return this;
            }
        }
    }
}
