package rr;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.List;
import static rr.Theme.*;

/** Dialogs about the whole list: help, reports, backups, export, import, columns, countries. */
public class DataDialogs {
    // ------------------------------------------------------------ file choosers
    static Path openFile(App app, String title) {
        FileDialog fd = new FileDialog(app.frame, title, FileDialog.LOAD);
        fd.setVisible(true);
        return fd.getFile() == null ? null : Paths.get(fd.getDirectory(), fd.getFile());
    }

    static Path saveFile(Component parent, String title, String defaultName) {
        return saveFile(parent, title, null, defaultName);
    }

    static Path saveFile(Component parent, String title, Path initialDir, String defaultName) {
        Window w = Ui.windowOf(parent);
        FileDialog fd = w instanceof Frame f ? new FileDialog(f, title, FileDialog.SAVE) : new FileDialog((Dialog) w, title, FileDialog.SAVE);
        if (initialDir != null) fd.setDirectory(initialDir.toAbsolutePath().toString());
        fd.setFile(defaultName);
        fd.setVisible(true);
        if (fd.getFile() == null) return null;
        return Paths.get(fd.getDirectory(), fd.getFile());
    }

    static Path studentsListDir() { return appSubfolder("Students Lists", "Students Tracker Lists"); }
    static Path pdfsDir() { return appSubfolder("PDFs", "Students Tracker PDFs"); }

    /** A folder next to the app, or one in Documents when the app's own folder can't be written to. */
    private static Path appSubfolder(String name, String documentsName) {
        Path dir = Util.appFolder().resolve(name);
        try { Files.createDirectories(dir); return dir; }
        catch (Exception ex) {
            Path fallback = Paths.get(System.getProperty("user.home"), "Documents", documentsName);
            try { Files.createDirectories(fallback); } catch (Exception ignored) { }
            return fallback;
        }
    }

    static String nextAvailableName(Path dir, String base, String ext) {
        String name = base + ext;
        int copy = 1;
        while (Files.exists(dir.resolve(name))) {
            name = base + " (" + copy++ + ")" + ext;
        }
        return name;
    }

    static Path chooseFolder(Component parent, String title, Path start) {
        JFileChooser fc = new JFileChooser(start == null ? null : start.toFile());
        fc.setDialogTitle(title);
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        return fc.showOpenDialog(parent) == JFileChooser.APPROVE_OPTION ? fc.getSelectedFile().toPath() : null;
    }

    static void openInBrowser(Component parent, Path p) {
        try {
            if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE))
                throw new IOException("Opening a web browser automatically isn't supported on this system.");
            Desktop.getDesktop().browse(p.toUri());
        } catch (Exception e) {
            Ui.error(parent, "Couldn't open browser", "The printable report was saved, but couldn't be opened automatically.\n\nOpen this file in your browser:\n" + p + "\n\n(" + e.getMessage() + ")");
        }
    }

    // ------------------------------------------------------------ help
    static final String[][] HELP_STEPS = {
        {"1.  Import your students", "Click Import on the Student list tab and choose your Excel, CSV or Word file. Match the columns, check the preview, then import. You can import again later to update details such as email or country. Not sure how your file should look? Save a blank Excel template with the button below. To choose programme titles from a list, import an Excel file with a PROGRAMME TITLE column under Programme titles."},
        {"2.  Check the dashboard", "The Dashboard shows who needs an email today, missing documents, passports expiring soon, visa expiries by month and students by country. Click any card or bar to see those students."},
        {"3.  Send visa emails", "On the Student list, tick the boxes next to the students and click Draft email. Choose a message, check who it goes to, and open the drafts in your email app. Tick 'mark as sent' to remember who has been emailed. Edit your messages under Email templates."},
        {"4.  Track each renewal", "Click a student's Application status cell to move it along the steps, and set the Complete and Online payment cells to Yes or No. When a renewal is Done the student stays in the list (nothing is archived automatically). When the next visa is issued, tick the student and click Next renewal: enter the new visa date and tracking starts again. Use Archive only for students you want to put away."},
        {"5.  Send a report", "Click Reports to make an Excel report or a printable page (save it as PDF) for any month."},
        {"6.  Keep your data safe", "The app saves a backup once a day. Click Auto backup to choose a folder on another drive or a USB stick, so a copy survives if this computer fails."},
    };

    public static void help(App app) {
        JDialog d = Ui.dialog(app.frame, "How to use Students Tracker", 700, 650);
        JPanel content = new JPanel(new BorderLayout(0, 8));
        content.setOpaque(false);
        JPanel head = Ui.vbox();
        Ui.addAll(head, Ui.title("Welcome to Students Tracker", 20f), Ui.gap(2),
            Ui.wrap("Keep track of international students' visas and know when to send each email. Here is how to get started:", 640, 13f, MUTED));
        content.add(head, BorderLayout.NORTH);
        StringBuilder html = new StringBuilder("<html><body style='font-family:" + fontName + ";font-size:13pt;color:" + hex(TEXT) + ";margin:6px'>");
        for (String[] s : HELP_STEPS) html.append("<p style='margin:10px 0 2px 0;color:").append(hex(PRIMARY_DARK)).append("'><b>").append(Ui.esc(s[0])).append("</b></p><p style='margin:0 0 6px 0'>").append(Ui.esc(s[1])).append("</p>");
        JEditorPane pane = new JEditorPane("text/html", html.append("</body></html>").toString());
        pane.setEditable(false);
        pane.setBackground(CARD);
        pane.setCaretPosition(0);
        content.add(Ui.scroll(pane), BorderLayout.CENTER);
        JCheckBox dontShow = Ui.check("Don't show this guide again when the app starts", !app.store.get("show_help_on_start", "0").equals("1"));
        content.add(dontShow, BorderLayout.SOUTH);
        Runnable persist = () -> {
            app.store.set("help_seen", "1");
            app.store.set("show_help_on_start", dontShow.isSelected() ? "0" : "1");
            app.store.save();
        };
        dontShow.addActionListener(e -> persist.run());
        Runnable close = () -> { persist.run(); d.dispose(); };
        d.addWindowListener(new WindowAdapter() {
            public void windowClosing(WindowEvent e) { close.run(); }
            public void windowClosed(WindowEvent e) { persist.run(); }
        });
        d.setDefaultCloseOperation(JDialog.DO_NOTHING_ON_CLOSE);
        JPanel south = Ui.dialogBody(d, content, Ui.button("Got it", Ui.Kind.PRIMARY, close));
        south.setLayout(new BorderLayout());
        south.removeAll();
        south.add(Ui.button("Save a blank Excel template…", () -> saveTemplate(d)), BorderLayout.WEST);
        south.add(Ui.button("Got it", Ui.Kind.PRIMARY, close), BorderLayout.EAST);
        d.setVisible(true);
    }

    static String hex(Color c) { return String.format("#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue()); }

    static void saveTemplate(Component parent) {
        Path p = saveFile(parent, "Save a blank import template", "student_import_template.xlsx");
        if (p == null) return;
        List<String> headers = List.of("STUDENT ID", "STUDENT NAME", "CITIZENSHIP STS", "passport number", "GENDER", "INTAKE SEMESTER", "INTAKE ADMISSION", "EXPECTED DATE TO COMPLETE", "PROGRAMME TITLE", "MODE", "STUDENT STATUS", "ADDRESS01", "ADDRESS02", "CITY", "STATE", "POSTCODE", "HP NUMBER", "HOME COUNTRY PHONE", "EMAIL ADD", "EMAIL1 ADD", "Passport Expiry Dat", "Visa Expiry Date");
        List<List<Object>> guide = new ArrayList<>();
        String[][] g = {{"STUDENT NAME", "Required. One student per row."}, {"Visa Expiry", "A date such as 2027-03-15 or 15/03/2027 drives the reminders. Any other text is kept as written."},
            {"Passport Expiry", "A date (warned about within about 6 months) or any text."}, {"Country", "The student's country, for example Indonesia. Use the same spelling each time."},
            {"Student Status", "In Study, Defer (NonMC), Deferred (UnReg), VIVA (PG), Extended VIVA (PG), Study Completed or Quitted."}, {"Expected Date To Complete", "A date such as 30/06/2028, or any text."}, {"Phone", "HP NUMBER is the local number. HOME COUNTRY PHONE is the number from the student's own country."}, {"Gender", "Female or Male."}, {"Mode", "By Research or By Course work, or type your own."}, {"Address", "Address 1, Address 2, City, State and Postcode go in their own columns. The app joins them into one Home address."}, {"Email", "EMAIL ADD is the UniKL (student) email. EMAIL1 ADD is the personal email."}, {"Tip", "Extra columns in your own file are fine. You choose which column is which when you import."}};
        for (String[] r : g) guide.add(new ArrayList<>(List.of(r[0], r[1])));
        try {
            Xlsx.writeWorkbook(p, List.of(new Xlsx.Sheet("Students", headers, new ArrayList<>(), Set.of(7, 20, 21)), new Xlsx.Sheet("How to fill", List.of("Column", "What to put there"), guide)));
            Ui.info(parent, "Template saved", "A blank template was saved to:\n" + p);
        } catch (IOException e) { Ui.error(parent, "Couldn't save the template", e.getMessage()); }
    }

    // ------------------------------------------------------------ reports
    record Report(String title, LocalDate generated, List<Student> active, List<Student> expiring, List<Student> pending, List<Student> passports,
                  List<Student> emailsToSend, List<String[]> completed, int emailsSent, List<Util.CountryCount> countries, List<Object[]> byMonth,
                  List<Object[]> statuses, int missingCount) {}

    static Report reportData(App app, int year, int month) {
        LocalDate today = LocalDate.now();
        int months = app.store.reminderMonths();
        List<Student> active = app.store.active();
        Comparator<Student> byVisa = Comparator.comparing((Student s) -> s.visaExpiry.isEmpty() ? "9999" : s.visaExpiry).thenComparing(s -> Util.lower(s.name));
        List<Student> expiring = new ArrayList<>(), pending = new ArrayList<>(), passports = new ArrayList<>(), toSend = new ArrayList<>();
        for (Student s : active) {
            LocalDate v = Util.asDate(s.visaExpiry);
            if (!Util.complete(s) && v != null && v.getYear() == year && v.getMonthValue() == month) expiring.add(s);
            if (!Util.complete(s)) pending.add(s);
            if (Util.passportSoon(s, today)) passports.add(s);
            if (Util.emailDue(s, months, today)) toSend.add(s);
        }
        expiring.sort(byVisa); pending.sort(byVisa);
        passports.sort(Comparator.comparing((Student s) -> s.passportExpiry));
        String prefix = String.format("%04d-%02d", year, month);
        LinkedHashMap<String, String[]> done = new LinkedHashMap<>();
        Set<String> sent = new HashSet<>();
        for (Store.History h : app.store.allHistory()) {
            if (h.field().equals("Documents complete") && h.newValue().equals("Yes") && h.changedAt().startsWith(prefix)) done.putIfAbsent(h.studentName() + "|" + h.studentNumber(), new String[]{h.studentName(), h.studentNumber()});
            if (h.field().equals("Email status") && h.newValue().startsWith("Sent on " + prefix)) sent.add(h.studentName());
        }
        List<String[]> completed = new ArrayList<>(done.values());
        completed.sort(Comparator.comparing(a -> Util.lower(a[0])));
        List<Object[]> byMonth = new ArrayList<>();
        int y = year, m = month;
        for (int i = 0; i < 12; i++) {
            int count = 0;
            for (Student s : active) { LocalDate v = Util.asDate(s.visaExpiry); if (!Util.complete(s) && v != null && v.getYear() == y && v.getMonthValue() == m) count++; }
            byMonth.add(new Object[]{Util.MONTHS[m - 1] + " " + y, count});
            if (++m > 12) { m = 1; y++; }
        }
        List<Object[]> statuses = new ArrayList<>();
        for (String st : Util.RENEWAL_STATUSES) { int n = 0; for (Student s : active) if (s.renewalStatus.equals(st)) n++; statuses.add(new Object[]{st, n}); }
        List<String> rawCountries = new ArrayList<>();
        int missing = 0;
        for (Student s : active) { rawCountries.add(s.country); if (Util.hasMissingDocuments(s)) missing++; }
        return new Report(Util.MONTHS[month - 1] + " " + year, today, active, expiring, pending, passports, toSend, completed, sent.size(), Util.countryCounts(rawCountries), byMonth, statuses, missing);
    }

    static List<String[]> summaryRows(Report r) {
        List<String[]> rows = new ArrayList<>();
        int countries = 0;
        for (Util.CountryCount c : r.countries()) if (!c.label().equals("Not set")) countries++;
        String[][] base = {{"Report month", r.title()}, {"Generated on", r.generated().toString()}, {"Active students", "" + r.active().size()}, {"Countries represented", "" + countries},
            {"Visas expiring in " + r.title(), "" + r.expiring().size()}, {"Renewals marked Complete in " + r.title(), "" + r.completed().size()}, {"Students emailed in " + r.title(), "" + r.emailsSent()},
            {"Visa emails still to send", "" + r.emailsToSend().size()}, {"Students with missing documents", "" + r.missingCount()}, {"Passports expiring within 6 months", "" + r.passports().size()}};
        rows.addAll(Arrays.asList(base));
        for (Object[] s : r.statuses()) rows.add(new String[]{"Application status: " + s[0], "" + s[1]});
        return rows;
    }

    static final List<String> REPORT_HEADERS = List.of("Name", "Student ID", "Country", "Email", "Visa Expiry", "Renewal Status", "Email", "Passport Returned", "Missing Documents");

    static List<Object> reportRow(Student r) {
        List<String> miss = Util.missingDocuments(r);
        return new ArrayList<>(List.of(r.name, r.studentId, r.country, r.email, r.visaExpiry, r.renewalStatus, r.emailSent ? "Sent" : "Not sent", r.passportReturned ? "Yes" : "No", miss.isEmpty() ? "Complete" : String.join(", ", miss)));
    }

    /** Country rows with one column per renewal status, plus a total. */
    static List<List<Object>> countryProgress(Report r) {
        LinkedHashMap<String, int[]> map = new LinkedHashMap<>();
        int k = Util.RENEWAL_STATUSES.length;
        for (Util.CountryCount c : r.countries()) map.put(c.label(), new int[k]);
        for (Student s : r.active()) {
            String label = Util.cleanCountry(s.country).isEmpty() ? "Not set" : Util.cleanCountry(s.country);
            String canon = map.keySet().stream().filter(x -> x.equalsIgnoreCase(label)).findFirst().orElse(label);
            int[] a = map.computeIfAbsent(canon, z -> new int[k]);
            int idx = Arrays.asList(Util.RENEWAL_STATUSES).indexOf(s.renewalStatus);
            a[idx < 0 ? 1 : idx]++;
        }
        List<List<Object>> rows = new ArrayList<>();
        for (Map.Entry<String, int[]> e : map.entrySet()) {
            List<Object> row = new ArrayList<>(); row.add(e.getKey()); int t = 0;
            for (int v : e.getValue()) { row.add(v); t += v; }
            row.add(t); rows.add(row);
        }
        return rows;
    }

    static List<String> countryProgressHeaders() {
        List<String> h = new ArrayList<>(); h.add("Country"); h.addAll(Arrays.asList(Util.RENEWAL_STATUSES)); h.add("Total"); return h;
    }

    static List<Student> notYetStudents(Report r) {
        List<Student> l = new ArrayList<>();
        for (Student s : r.active()) if ("Not yet".equals(s.renewalStatus)) l.add(s);
        l.sort(Comparator.comparing((Student s) -> s.visaExpiry.isEmpty() ? "9999" : s.visaExpiry).thenComparing(s -> Util.lower(s.name)));
        return l;
    }

    static boolean exportReportExcel(Component parent, App app, int year, int month) {
        Report r = reportData(app, year, month);
        Path listDir = studentsListDir();
        String defaultName = nextAvailableName(listDir, String.format("renewal_report_%d-%02d", year, month), ".xlsx");
        Path p = saveFile(parent, "Save the report", listDir, defaultName);
        if (p == null) return false;
        List<Xlsx.Sheet> sheets = new ArrayList<>();
        List<List<Object>> sum = new ArrayList<>();
        for (String[] row : summaryRows(r)) sum.add(new ArrayList<>(List.of(row[0], row[1])));
        sheets.add(new Xlsx.Sheet("Summary", List.of("Item", "Value"), sum));
        List<List<Object>> exp = new ArrayList<>(), pend = new ArrayList<>(), comp = new ArrayList<>(), pass = new ArrayList<>(), cty = new ArrayList<>(), mon = new ArrayList<>();
        for (Student s : r.expiring()) exp.add(reportRow(s));
        for (Student s : r.pending()) pend.add(reportRow(s));
        for (String[] c : r.completed()) comp.add(new ArrayList<>(List.of(c[0], c[1])));
        for (Student s : r.passports()) pass.add(new ArrayList<>(List.of(s.name, s.studentId, s.country, s.passportExpiry, s.visaExpiry)));
        for (Util.CountryCount c : r.countries()) cty.add(new ArrayList<>(List.of(c.label(), c.count())));
        for (Object[] o : r.byMonth()) mon.add(new ArrayList<>(Arrays.asList(o)));
        sheets.add(new Xlsx.Sheet("Expiring " + Util.MONTHS[month - 1].substring(0, 3) + " " + year, REPORT_HEADERS, exp, Set.of(4)));
        sheets.add(new Xlsx.Sheet("Pending renewals", REPORT_HEADERS, pend, Set.of(4)));
        sheets.add(new Xlsx.Sheet("Completed this month", List.of("Name", "Student ID"), comp));
        sheets.add(new Xlsx.Sheet("Passports expiring", List.of("Name", "Student ID", "Country", "Passport Expiry", "Visa Expiry"), pass, Set.of(3, 4)));
        sheets.add(new Xlsx.Sheet("By country", List.of("Country", "Students"), cty));
        sheets.add(new Xlsx.Sheet("Country by progress", countryProgressHeaders(), countryProgress(r)));
        List<List<Object>> ny = new ArrayList<>();
        for (Student s : notYetStudents(r)) ny.add(reportRow(s));
        sheets.add(new Xlsx.Sheet("Not yet (upcoming)", REPORT_HEADERS, ny, Set.of(4)));
        sheets.add(new Xlsx.Sheet("By month", List.of("Month", "Visas expiring"), mon));
        try { Xlsx.writeWorkbook(p, sheets); }
        catch (IOException e) { Ui.error(parent, "Can't save in that folder", "The app wasn't allowed to save here:\n" + p + "\n\n" + e.getMessage()); return false; }
        Ui.info(parent, "Report saved", "Your report was saved to:\n" + p);
        return true;
    }

    static void openReportPage(App app, int year, int month) {
        Report r = reportData(app, year, month);
        StringBuilder sb = new StringBuilder();
        sb.append("<!DOCTYPE html><html><head><meta charset='utf-8'><title>Renewal report ").append(Ui.esc(r.title())).append("</title><style>body{font-family:Segoe UI,Arial,sans-serif;color:#243746;padding:28px;max-width:1100px;margin:auto}h1{font-size:22px;margin-bottom:2px}h2{font-size:15px;color:#3f7a8c;border-bottom:2px solid #3f7a8c;padding-bottom:4px;margin-top:28px}table{width:100%;border-collapse:collapse;font-size:12px;margin-top:8px}th{background:#e7eef2;text-align:left;padding:7px 10px}td{padding:6px 10px;border-bottom:1px solid #eef2f5}.hint{color:#617485;font-size:12px}@media print{button,.hint{display:none}h2{break-after:avoid}tr{break-inside:avoid}}</style></head><body>");
        sb.append("<button onclick='window.print()' style='float:right;padding:8px 18px;background:#3f7a8c;color:#fff;border:none;border-radius:4px;cursor:pointer'>Print / Save as PDF</button>");
        sb.append("<h1>Student visa renewal report: ").append(Ui.esc(r.title())).append("</h1><p class='hint'>Generated ").append(Util.fmtLong(r.generated())).append(". To make a PDF, click the button and choose &quot;Save as PDF&quot; as the printer.</p><h2>Summary</h2><table><tbody>");
        for (String[] row : summaryRows(r)) sb.append("<tr><td>").append(Ui.esc(row[0])).append("</td><td><b>").append(Ui.esc(row[1])).append("</b></td></tr>");
        sb.append("</tbody></table>");
        List<List<Object>> a = new ArrayList<>(), b = new ArrayList<>(), c = new ArrayList<>(), d = new ArrayList<>(), e = new ArrayList<>(), f = new ArrayList<>();
        for (Student s : r.expiring()) a.add(reportRow(s));
        for (Student s : r.pending()) b.add(reportRow(s));
        for (String[] x : r.completed()) c.add(new ArrayList<>(List.of(x[0], x[1])));
        for (Student s : r.passports()) d.add(new ArrayList<>(List.of(s.name, s.studentId, s.country, s.passportExpiry, s.visaExpiry)));
        for (Util.CountryCount x : r.countries()) e.add(new ArrayList<>(List.of(x.label(), x.count())));
        for (Object[] x : r.byMonth()) f.add(new ArrayList<>(Arrays.asList(x)));
        htmlTable(sb, "Visas expiring in " + r.title(), REPORT_HEADERS, a);
        htmlTable(sb, "Pending renewals", REPORT_HEADERS, b);
        htmlTable(sb, "Renewals completed in " + r.title(), List.of("Name", "Student ID"), c);
        htmlTable(sb, "Passports expiring within 6 months", List.of("Name", "Student ID", "Country", "Passport Expiry", "Visa Expiry"), d);
        htmlTable(sb, "Students by country", List.of("Country", "Students"), e);
        htmlTable(sb, "Renewal progress by country", countryProgressHeaders(), countryProgress(r));
        List<List<Object>> nyRows = new ArrayList<>();
        for (Student s : notYetStudents(r)) nyRows.add(reportRow(s));
        htmlTable(sb, "Not yet (renewal not started)", REPORT_HEADERS, nyRows);
        htmlTable(sb, "Visas expiring over the next 12 months", List.of("Month", "Students"), f);
        sb.append("</body></html>");
        try {
            Path p = Paths.get(System.getProperty("java.io.tmpdir"), String.format("renewal_report_%d-%02d.html", year, month));
            Files.writeString(p, sb.toString(), StandardCharsets.UTF_8);
            openInBrowser(app.frame, p);
        } catch (IOException ex) { Ui.error(app.frame, "Couldn't open the report", ex.getMessage()); }
    }

    private static void htmlTable(StringBuilder sb, String title, List<String> headers, List<List<Object>> rows) {
        sb.append("<h2>").append(Ui.esc(title)).append(" (").append(rows.size()).append(")</h2><table><thead><tr>");
        for (String h : headers) sb.append("<th>").append(Ui.esc(h)).append("</th>");
        sb.append("</tr></thead><tbody>");
        if (rows.isEmpty()) sb.append("<tr><td colspan='").append(headers.size()).append("'><em>None.</em></td></tr>");
        for (List<Object> row : rows) { sb.append("<tr>"); for (Object o : row) sb.append("<td>").append(Ui.esc(String.valueOf(o))).append("</td>"); sb.append("</tr>"); }
        sb.append("</tbody></table>");
    }

    public static void reports(App app) {
        JDialog d = Ui.dialog(app.frame, "Reports", 540, 340);
        LocalDate today = LocalDate.now();
        JComboBox<String> month = Ui.combo(Util.MONTHS, false);
        month.setSelectedIndex(today.getMonthValue() - 1);
        JSpinner year = new JSpinner(new SpinnerNumberModel(today.getYear(), 2020, 2100, 1));
        ((JSpinner.DefaultEditor) year.getEditor()).getTextField().setColumns(5);
        year.setEditor(new JSpinner.NumberEditor(year, "#"));
        JPanel c = Ui.vbox();
        JPanel row = Ui.panel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        row.add(Ui.label("Month")); row.add(month); row.add(Ui.hgap(8)); row.add(Ui.label("Year")); row.add(year);
        Runnable[] actions = new Runnable[2];
        actions[0] = () -> { if (exportReportExcel(d, app, (Integer) year.getValue(), month.getSelectedIndex() + 1)) d.dispose(); };
        actions[1] = () -> openReportPage(app, (Integer) year.getValue(), month.getSelectedIndex() + 1);
        JPanel btns = Ui.panel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        btns.add(Ui.button("Save as Excel…", Ui.Kind.PRIMARY, actions[0]));
        btns.add(Ui.button("Open printable page (PDF)", actions[1]));
        Ui.addAll(c, Ui.title("Monthly report", 20f), Ui.gap(4),
            Ui.wrap("A summary you can send to your manager: who is expiring, what is still pending, who finished, and numbers by country and month.", 480, 13f, MUTED), Ui.gap(14), row, Ui.gap(18), btns, Ui.gap(12),
            Ui.wrap("The printable page opens in your web browser. Click Print, then choose Save as PDF.", 480, 12f, MUTED));
        Ui.dialogBody(d, c, Ui.button("Close", d::dispose));
        d.setVisible(true);
    }

    // ------------------------------------------------------------ backups
    public static void backupNow(App app) {
        try {
            Path p = app.store.backupNow();
            app.updateBackupNotice();
            Ui.info(app.frame, "Backup complete", "Your student list and email settings were backed up to:\n" + p + "\n\nYou can bring it back with Restore.");
            return;
        } catch (IOException | RuntimeException e) {
            Ui.error(app.frame, "Backup couldn't be saved", "The app's backup folder can't be used right now:\n" + app.store.manualBackupFolder() + "\n\nChoose another place for this backup.\n\n" + e.getMessage());
        }
        Path p = saveFile(app.frame, "Back up student data", app.store.dir, "renewal_backup_" + Store.stamp() + ".json");
        if (p == null) return;
        if (p.toAbsolutePath().equals(app.store.file.toAbsolutePath())) { Ui.error(app.frame, "Choose a different file", "A backup needs a different filename from the live student list."); return; }
        try {
            app.store.backupTo(p);
            app.updateBackupNotice();
            Ui.info(app.frame, "Backup complete", "Your student list and email settings were backed up to:\n" + p);
        } catch (IOException e) { Ui.error(app.frame, "Backup couldn't be saved", "Choose a folder you can write to.\n\n" + e.getMessage()); }
    }

    public static void backupSettings(App app) {
        Store st = app.store;
        JDialog d = Ui.dialog(app.frame, "Automatic backup", 640, 520);
        JCheckBox enabled = Ui.check("Back up automatically every day", st.autoBackupEnabled());
        JTextField folder = Ui.field(st.backupFolder().toString(), 26);
        JSpinner keep = new JSpinner(new SpinnerNumberModel(st.backupKeep(), 1, 365, 1));
        JPanel folderRow = Ui.panel(new BorderLayout(8, 0));
        folderRow.add(Ui.label("Save backups in"), BorderLayout.WEST);
        folderRow.add(folder, BorderLayout.CENTER);
        folderRow.add(Ui.button("Browse…", () -> { Path c = chooseFolder(d, "Choose a backup folder", null); if (c != null) folder.setText(c.toString()); }), BorderLayout.EAST);
        JTextField folder2 = Ui.field(st.get("auto_backup_dir2", ""), 26);
        JPanel folder2Row = Ui.panel(new BorderLayout(8, 0));
        folder2Row.add(Ui.label("Also copy to"), BorderLayout.WEST);
        folder2Row.add(folder2, BorderLayout.CENTER);
        folder2Row.add(Ui.button("Browse…", () -> { Path c2 = chooseFolder(d, "Choose a second backup folder (USB, OneDrive...)", null); if (c2 != null) folder2.setText(c2.toString()); }), BorderLayout.EAST);
        JPanel keepRow = Ui.panel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        keepRow.add(Ui.label("Keep the last")); keepRow.add(keep); keepRow.add(Ui.label("days of backups (older ones are deleted)"));
        String last = st.get("last_auto_backup_at", ""), err = st.get("auto_backup_error", "");
        JPanel c = Ui.vbox();
        Ui.addAll(c, Ui.title("Automatic backup", 20f), Ui.gap(4), Ui.wrap("A copy of your student list is saved once a day when the app opens, and again when you close it.", 520, 13f, MUTED), Ui.gap(12), enabled, Ui.gap(8), folderRow, Ui.gap(6), folder2Row, Ui.gap(8), keepRow, Ui.gap(10),
            Ui.wrap("Tip: \"Also copy to\" is optional. Use a USB stick or a OneDrive / Google Drive folder, so a backup survives if this computer fails.", 520, 12f, MUTED), Ui.gap(12),
            Ui.wrap(last.isEmpty() ? "No automatic backup yet." : "Last automatic backup: " + last.replace('T', ' ').substring(0, Math.min(16, last.length())), 520, 13f, MUTED));
        if (!err.isEmpty()) Ui.addAll(c, Ui.gap(2), Ui.wrap("Last problem: " + err, 520, 12f, c("#a8323e")));
        java.util.function.Supplier<Boolean> save = () -> {
            String f1 = folder.getText().trim(), f2 = folder2.getText().trim();
            if (Store.isUncPath(f1) || Store.isUncPath(f2)) {
                Ui.error(d, "Network share not allowed", "Please choose a local folder or synced drive path (not a \\\\server network path).");
                return false;
            }
            st.set("auto_backup_enabled", enabled.isSelected() ? "1" : "0");
            st.set("auto_backup_dir", f1);
            st.set("auto_backup_dir2", f2);
            st.set("auto_backup_keep", keep.getValue());
            return app.saveStore();
        };
        Ui.dialogBody(d, c, Ui.button("Back up now", () -> {
            save.get();
            Path p = st.runAutoBackup(false, true);
            if (p != null) { app.updateBackupNotice(); Ui.info(d, "Backup complete", "Saved to:\n" + p); d.dispose(); }
            else Ui.error(d, "Backup couldn't be saved", st.get("auto_backup_error", "").isEmpty() ? "Choose a folder you can write to." : st.get("auto_backup_error", ""));
        }), Ui.button("Save settings", Ui.Kind.PRIMARY, () -> { save.get(); d.dispose(); }), Ui.button("Close", d::dispose));
        d.setVisible(true);
    }

    public static void restoreList(App app) {
        List<Store.BackupInfo> backups = app.store.listAutoBackups();
        JDialog d = Ui.dialog(app.frame, "Restore from a backup", 680, 500);
        DefaultTableModel m = new DefaultTableModel(new String[]{"Backup from", "Students", "Size"}, 0) { public boolean isCellEditable(int r, int c) { return false; } };
        for (Store.BackupInfo b : backups) m.addRow(new Object[]{b.label(), b.count() == null ? "?" : b.count(), Math.max(1, Math.round(b.size() / 1024.0)) + " KB"});
        JTable t = new JTable(m);
        Ui.table(t);
        t.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        JPanel c = new JPanel(new BorderLayout(0, 8));
        c.setOpaque(false);
        JPanel head = Ui.vbox();
        Ui.addAll(head, Ui.title("Restore from a backup", 20f), Ui.gap(2), Ui.wrap("Pick one of your backups, or browse for a backup file. Your current list is saved as a safety copy first.", 620, 13f, MUTED));
        c.add(head, BorderLayout.NORTH);
        c.add(Ui.scroll(t), BorderLayout.CENTER);
        if (backups.isEmpty()) c.add(Ui.wrap("No backups found yet. One is created every day while the app is open (see Auto backup), or click Back up.", 620, 12f, MUTED), BorderLayout.SOUTH);
        Ui.dialogBody(d, c,
            Ui.button("Browse for a file…", () -> { Path p = openFile(app, "Choose a renewal app backup"); if (p != null && restoreFrom(app, p)) d.dispose(); }),
            Ui.button("Restore selected", Ui.Kind.PRIMARY, () -> {
                int r = t.getSelectedRow();
                if (r < 0) { Ui.info(d, "Choose a backup", "Click a backup in the list first."); return; }
                if (restoreFrom(app, backups.get(r).path())) d.dispose();
            }), Ui.button("Close", d::dispose));
        d.setVisible(true);
    }

    static boolean restoreFrom(App app, Path p) {
        if (p.toAbsolutePath().equals(app.store.file.toAbsolutePath())) { Ui.info(app.frame, "Already using this file", "Choose a separate backup file to restore."); return false; }
        if (!Ui.confirm(app.frame, "Replace current student list?", "Restoring replaces the current student list and settings with the backup.\n\nA safety copy of the current list will be saved first in:\n" + app.store.dir)) return false;
        try {
            Path safety = app.store.restoreFrom(p);
            app.clearUndo();
            app.refresh();
            Ui.info(app.frame, "Restore complete", "The backup is now loaded. Your previous data is kept here:\n" + safety);
            return true;
        } catch (IOException e) { Ui.error(app.frame, "Restore couldn't be completed", "The current data was left in place.\n\n" + e.getMessage()); return false; }
    }

    // ------------------------------------------------------------ programme titles
    /** Reads a .csv, .xlsx or .docx table. */
    static List<List<String>> readTable(Path path) throws Exception {
        String lower = path.getFileName().toString().toLowerCase(Locale.ROOT);
        if (lower.endsWith(".csv")) {
            if (Files.size(path) > 50L * 1024 * 1024) throw new IOException("The file is too large to import safely (over 50 MB).");
            String csvText;
            try { csvText = Files.readString(path, StandardCharsets.UTF_8); }
            catch (java.nio.charset.MalformedInputException mie) { csvText = Files.readString(path, java.nio.charset.Charset.forName("windows-1252")); }
            return Util.parseCsv(csvText);
        }
        return lower.endsWith(".xlsx") ? Xlsx.readXlsx(path) : Xlsx.readDocx(path);
    }

    /** Adds the titles in the file to the programme list and says what happened. Returns false when it has none. */
    static boolean addProgrammeTitles(App app, Component parent, List<List<String>> rows) {
        List<String> titles = Importer.programmeTitles(rows);
        if (titles == null || titles.isEmpty()) {
            Ui.error(parent, "No programme titles found", "The file needs a column with the heading PROGRAMME TITLE and one title per row.");
            return false;
        }
        int added = app.store.addProgrammes(titles);
        if (!app.saveStore()) return false;
        Ui.info(parent, "Programme titles", "Added " + Util.plural(added, "programme title") + "." + (added < titles.size() ? "\n" + (titles.size() - added) + " already in the list." : "") + "\n\nYou can now choose them when you add or edit a student.");
        return true;
    }

    /** The list of titles offered under Programme title. Changing it never changes a student. */
    public static void programmes(App app, Component parent) {
        JDialog d = Ui.dialog(Ui.windowOf(parent), "Programme titles", 640, 560);
        DefaultListModel<String> m = new DefaultListModel<>();
        JList<String> list = new JList<>(m);
        DefaultListCellRenderer lr = new DefaultListCellRenderer();
        lr.putClientProperty("html.disable", Boolean.TRUE);
        list.setCellRenderer(lr);
        list.setBackground(CARD); list.setForeground(TEXT);
        JLabel count = Ui.muted(" ");
        Runnable fill = () -> { m.clear(); for (String p : app.store.programmes()) m.addElement(p); count.setText(Util.plural(m.size(), "programme title")); };
        fill.run();
        JPanel head = Ui.vbox();
        Ui.addAll(head, Ui.title("Programme titles", 17f), Ui.muted("These are the titles you can choose for a student."), Ui.muted("Import a file that has a PROGRAMME TITLE column, or add them one by one."), count);
        JPanel c = new JPanel(new BorderLayout(0, 8));
        c.setOpaque(false);
        c.add(head, BorderLayout.NORTH);
        c.add(Ui.scroll(list), BorderLayout.CENTER);
        Ui.dialogBody(d, c, Ui.button("Import from file…", Ui.Kind.PRIMARY, () -> {
            FileDialog fd = new FileDialog(d, "Choose a file with programme titles", FileDialog.LOAD);
            fd.setFile("*.xlsx;*.csv;*.docx");
            fd.setVisible(true);
            if (fd.getFile() == null) return;
            try { addProgrammeTitles(app, d, readTable(Paths.get(fd.getDirectory(), fd.getFile()))); fill.run(); }
            catch (Exception e) { Ui.error(d, "Couldn't read the file", String.valueOf(e.getMessage())); }
        }), Ui.button("Add…", () -> {
            String t = JOptionPane.showInputDialog(d, "Programme title:", "Add a programme title", JOptionPane.PLAIN_MESSAGE);
            if (t == null || t.isBlank()) return;
            app.store.addProgrammes(List.of(t));
            app.saveStore();
            fill.run();
        }), Ui.button("Remove selected", () -> {
            List<String> gone = list.getSelectedValuesList();
            if (gone.isEmpty()) { Ui.info(d, "Select a title", "Choose one or more titles in the list first."); return; }
            if (!Ui.confirm(d, "Remove programme titles", "Remove " + Util.plural(gone.size(), "title") + " from this list?\n\nStudents who already have the title keep it.")) return;
            List<String> left = app.store.programmes();
            left.removeAll(gone);
            app.store.setProgrammes(left);
            app.saveStore();
            fill.run();
        }), Ui.button("Close", d::dispose));
        d.setVisible(true);
    }

    // ------------------------------------------------------------ export
    static final List<String> EXPORT_HEADERS = List.of("Name", "Student ID", "Study Status", "Email", "Phone / Extension", "Home Address", "Visa Expiry", "Visa Reminder Date", "Passport Number", "Email Status", "Email Sent Date", "Renewal Status", "Passport Returned", "Documents Received", "Passport Received", "Application Submitted", "Renewal Complete", "Notes", "Checklist Passport Received", "Visa Copy Received", "Attendance Slip Received", "Last Result Received", "Other Required Documents Received", "Additional Missing Documents", "Archived", "Country", "Passport Expiry", "Personal Email", "Gender", "Intake Semester", "Intake Admission", "Expected Date to Complete", "Programme Title", "Mode", "Address 1", "Address 2", "City", "State", "Postcode", "Online Payment", "Home Country Phone");

    public static void export(App app, boolean currentView) {
        List<Student> list = currentView ? new ArrayList<>(app.shownStudents()) : app.store.all();
        if (currentView && list.isEmpty()) {
            Ui.info(app.frame, "Nothing to export", "There are no students in the current view.");
            return;
        }
        Path listDir = studentsListDir();
        String base = (currentView ? "student_list_view_" : "student_list_all_") + LocalDate.now();
        String defaultName = nextAvailableName(listDir, base, ".xlsx");
        Path p = saveFile(app.frame, currentView ? "Export students currently shown" : "Export all student records", listDir, defaultName);
        if (p == null) return;
        int months = app.store.reminderMonths();
        List<List<Object>> rows = new ArrayList<>();
        for (Student s : list) {
            LocalDate due = Util.reminderDate(s.visaExpiry, months);
            rows.add(new ArrayList<>(Arrays.asList(s.name, s.studentId, s.studyStatus, s.email, s.phone, s.fullAddress(), s.visaExpiry, due == null ? "" : due.toString(), s.passportNumber,
                s.emailSent ? "Sent" : "Not sent", s.emailSentDate, s.renewalStatus, yn(s.passportReturned), yn(s.documentsReceived), yn(s.passportReceived), yn(s.applicationSubmitted), yn(s.renewalComplete),
                s.notes, yn(s.checklistPassportReceived), yn(s.photoReceived), yn(s.formsReceived), yn(s.lastResultReceived), yn(s.otherDocumentsReceived), s.customMissingDocuments, yn(s.archived), s.country, s.passportExpiry, s.personalEmail, s.gender, s.intakeSemester, s.intakeAdmission, s.expectedCompletion, s.programme, s.mode, s.address1, s.address2, s.city, s.state, s.postcode, yn(s.onlinePayment), s.phone2)));
        }
        try {
            String lower = p.getFileName().toString().toLowerCase(Locale.ROOT);
            String kind;
            if (lower.endsWith(".csv")) {
                StringBuilder sb = new StringBuilder("﻿");
                sb.append(String.join(",", EXPORT_HEADERS.stream().map(Util::csvEscape).toList())).append("\r\n");
                for (List<Object> r : rows) sb.append(String.join(",", r.stream().map(o -> Util.csvEscape(String.valueOf(o == null ? "" : o))).toList())).append("\r\n");
                Files.writeString(p, sb.toString(), StandardCharsets.UTF_8);
                kind = "CSV";
            } else {
                if (!lower.endsWith(".xlsx")) p = p.resolveSibling(p.getFileName() + ".xlsx");
                Xlsx.writeWorkbook(p, List.of(new Xlsx.Sheet("Students", EXPORT_HEADERS, rows, Set.of(6, 7, 10, 26, 31))));
                kind = "Excel workbook";
            }
            Ui.info(app.frame, "Export complete", "Your student list was saved as a " + kind + ":\n" + p);
        } catch (IOException e) {
            if (JOptionPane.showConfirmDialog(app.frame, "The app wasn't allowed to save here:\n" + p + "\n\nChoose another folder you have permission to write to.\n\n" + e.getMessage(), "Can't save in that folder", JOptionPane.OK_CANCEL_OPTION, JOptionPane.ERROR_MESSAGE) == JOptionPane.OK_OPTION) export(app, currentView);
        }
    }

    private static String yn(boolean b) { return b ? "Yes" : "No"; }

    // ------------------------------------------------------------ quick filters
    /** Pick which filters appear as Quick filter buttons. New ticks go to the end of the row. */
    public static void quickFilters(App app) {
        JDialog d = Ui.dialog(app.frame, "Quick filters", 380, 640);
        List<String> chosen = new ArrayList<>(app.quickFilterNames());
        Map<String, JCheckBox> boxes = new LinkedHashMap<>();
        JLabel count = Ui.muted(" ");
        Runnable upd = () -> count.setText(chosen.size() + " of " + App.MAX_QUICK + " chosen");
        JPanel list = Ui.vbox();
        for (String f : App.FILTERS) {
            JCheckBox cb = Ui.check(f, chosen.contains(f));
            cb.addActionListener(e -> {
                if (cb.isSelected()) {
                    if (chosen.size() >= App.MAX_QUICK) { cb.setSelected(false); Ui.info(d, "Up to " + App.MAX_QUICK, "You can have up to " + App.MAX_QUICK + " quick filters. Untick one first."); return; }
                    chosen.add(f);
                } else chosen.remove(f);
                upd.run();
            });
            boxes.put(f, cb);
            Ui.addAll(list, cb);
        }
        upd.run();
        JPanel c = new JPanel(new BorderLayout(0, 8));
        c.setOpaque(false);
        JPanel head = Ui.vbox();
        Ui.addAll(head, Ui.title("Choose your quick filters", 17f), Ui.muted("They appear as buttons on the Student list, in the order you tick them."), count);
        c.add(head, BorderLayout.NORTH);
        JScrollPane sp = Ui.scroll(list);
        sp.getViewport().setBackground(BG);
        c.add(sp, BorderLayout.CENTER);
        Ui.dialogBody(d, c, Ui.button("Cancel", d::dispose),
            Ui.button("Reset to default", () -> { chosen.clear(); chosen.addAll(App.DEFAULT_QUICK); boxes.forEach((k, b) -> b.setSelected(chosen.contains(k))); upd.run(); }),
            Ui.button("Save", Ui.Kind.PRIMARY, () -> {
                if (chosen.isEmpty()) { Ui.info(d, "Pick at least one", "Tick at least one filter, or click Reset to default."); return; }
                d.dispose();
                app.setQuickFilters(new ArrayList<>(chosen));
            }));
        d.setVisible(true);
    }

    // ------------------------------------------------------------ columns
    public static void columns(App app) {
        JDialog d = Ui.dialog(app.frame, "Choose columns", 340, 560);
        List<String> current = app.visibleColumns();
        Map<String, JCheckBox> boxes = new LinkedHashMap<>();
        JPanel list = Ui.vbox();
        for (int i = 1; i < App.KEYS.length; i++) {
            String key = App.KEYS[i];
            JCheckBox cb = Ui.check(App.LABELS[i], current.contains(key));
            if (key.equals("name") || key.equals("visa")) { cb.setSelected(true); cb.setEnabled(false); }
            boxes.put(key, cb);
            Ui.addAll(list, cb);
        }
        JPanel c = new JPanel(new BorderLayout(0, 8));
        c.setOpaque(false);
        JPanel head = Ui.vbox();
        Ui.addAll(head, Ui.title("Choose columns to show", 17f), Ui.muted("Student and Visa expiry are always shown."));
        c.add(head, BorderLayout.NORTH);
        JScrollPane sp = Ui.scroll(list);
        sp.getViewport().setBackground(BG);
        c.add(sp, BorderLayout.CENTER);
        Ui.dialogBody(d, c, Ui.button("Cancel", d::dispose), Ui.button("Show all", () -> boxes.values().forEach(b -> b.setSelected(true))),
            Ui.button("Apply", Ui.Kind.PRIMARY, () -> {
                List<String> order = new ArrayList<>();
                for (String k : current) if (boxes.get(k).isSelected()) order.add(k);
                for (String k : boxes.keySet()) if (boxes.get(k).isSelected() && !order.contains(k)) order.add(k);
                app.applyColumns(order, new HashMap<>(), true);
                app.saveViewState();
                d.dispose();
            }));
        d.setVisible(true);
    }

    // ------------------------------------------------------------ import
    public static void columnMapping(App app, List<List<String>> rows, String filename) {
        List<String> headers = new ArrayList<>();
        rows = new ArrayList<>(rows.subList(Math.min(Importer.findHeaderRow(rows), Math.max(0, rows.size() - 1)), rows.size()));
        final List<List<String>> fileRows = rows;
        for (String h : rows.get(0)) headers.add(Util.nz(h).trim());
        Map<String, Integer> detected = Importer.detectColumns(headers);
        String none = "— not in this file —";
        List<String> options = new ArrayList<>(List.of(none));
        for (int i = 0; i < headers.size(); i++) options.add((i + 1) + ". " + (headers.get(i).isEmpty() ? "(blank heading)" : headers.get(i)));
        List<String> sample = rows.size() > 1 ? rows.get(1) : new ArrayList<>();
        JDialog d = Ui.dialog(app.frame, "Match your columns", 800, 720);
        Map<String, JComboBox<String>> combos = new LinkedHashMap<>();
        JPanel grid = Ui.panel(new GridBagLayout());
        int r = 0;
        for (String[] f : Importer.FIELD_CHOICES) {
            JComboBox<String> box = Ui.combo(options.toArray(new String[0]), false);
            box.setSelectedIndex(detected.containsKey(f[0]) ? detected.get(f[0]) + 1 : 0);
            combos.put(f[0], box);
            JLabel example = Ui.muted(" ");
            Runnable show = () -> { int i = box.getSelectedIndex() - 1; String v = i >= 0 && i < sample.size() && sample.get(i) != null ? sample.get(i).trim() : ""; example.setText(v.isEmpty() ? " " : "e.g. " + (v.length() > 26 ? v.substring(0, 26) : v)); };
            box.addActionListener(e -> show.run());
            show.run();
            GridBagConstraints g = new GridBagConstraints();
            g.gridy = r++; g.insets = new Insets(4, 0, 4, 10); g.anchor = GridBagConstraints.WEST;
            g.gridx = 0; grid.add(Ui.label(f[1]), g);
            g.gridx = 1; grid.add(box, g);
            g.gridx = 2; grid.add(example, g);
        }
        JCheckBox update = Ui.check("Update students who are already in the list (matched by Student ID, or by name)", true);
        JPanel c = Ui.vbox();
        Ui.addAll(c, Ui.title("Match your columns", 20f), Ui.gap(2),
            Ui.wrap(filename + ": tell the app which column holds each detail. Columns were matched automatically where possible, so you only need to fix the ones that are wrong or missing.", 730, 13f, MUTED), Ui.gap(10), grid, Ui.gap(10), update,
            Ui.wrap("Updates only change details such as email, phone, country and dates, and only when your file has a value. If a student's visa expiry moves to a later date, their next renewal starts automatically: Application status goes back to Not yet, and Complete, email sent and the document checklist are cleared. A student whose Student ID is already in the list is never added twice.", 700, 12f, MUTED));
        JScrollPane mapScroll = new JScrollPane(c);
        mapScroll.setBorder(null); mapScroll.getViewport().setBackground(BG); mapScroll.getVerticalScrollBar().setUnitIncrement(16);
        mapScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        JPanel south = Ui.dialogBody(d, mapScroll, Ui.button("Cancel", d::dispose), Ui.button("Continue", Ui.Kind.PRIMARY, () -> {
            Map<String, Integer> mapping = new LinkedHashMap<>();
            for (Map.Entry<String, JComboBox<String>> e : combos.entrySet()) if (e.getValue().getSelectedIndex() > 0) mapping.put(e.getKey(), e.getValue().getSelectedIndex() - 1);
            if (!mapping.containsKey("name")) { Ui.error(d, "Student name needed", "Choose the column that holds each student's name."); return; }
            Set<String> shown = new HashSet<>();
            for (String[] f : Importer.FIELD_CHOICES) shown.add(f[0]);
            for (Map.Entry<String, Integer> e : detected.entrySet()) if (!shown.contains(e.getKey())) mapping.put(e.getKey(), e.getValue());
            try {
                List<Importer.Item> preview = Importer.preview(fileRows, mapping, update.isSelected(), app.store.all());
                d.dispose();
                importPreview(app, filename, preview);
            } catch (IllegalArgumentException ex) { Ui.error(d, "Couldn't import file", ex.getMessage()); }
        }));
        south.add(Ui.button("Save a blank Excel template…", () -> saveTemplate(d)), 0);
        d.setVisible(true);
    }

    static void importPreview(App app, String filename, List<Importer.Item> preview) {
        JDialog d = Ui.dialog(app.frame, "Review student import", 1040, 680);
        int nNew = 0, nUpdate = 0, nDup = 0, nInc = 0, nInvalid = 0, namedIncomplete = 0;
        for (Importer.Item it : preview) {
            switch (it.status) { case "New" -> nNew++; case "Update" -> nUpdate++; case "Duplicate" -> nDup++; case "Incomplete" -> { nInc++; if (!it.student.name.isEmpty()) namedIncomplete++; } default -> { } }
            if (!it.invalid.isEmpty()) nInvalid++;
        }
        DefaultTableModel m = new DefaultTableModel(new String[]{"Review", "Student", "Student ID", "Country", "Missing / will change", "Visa expiry", "Passport number"}, 0) { public boolean isCellEditable(int r, int c) { return false; } };
        for (Importer.Item it : preview) {
            String note;
            if (it.status.equals("Update")) { List<String> l = new ArrayList<>(); for (String f : it.changes.keySet()) l.add(Importer.PROFILE_LABELS.get(f).toLowerCase(Locale.ROOT)); note = "Updates: " + String.join(", ", l) + (it.nextRenewal ? "  (new visa date: next renewal starts)" : ""); }
            else { List<String> l = new ArrayList<>(it.missing); l.addAll(it.invalid); note = l.isEmpty() ? "—" : String.join(", ", l); }
            m.addRow(new Object[]{it.status, it.student.name.isEmpty() ? "(name missing)" : it.student.name, it.student.studentId, it.student.country, note, it.student.visaExpiry, it.student.passportNumber});
        }
        JTable t = new JTable(m);
        Ui.table(t);
        int[] w = {90, 190, 95, 110, 260, 110, 130};
        for (int i = 0; i < w.length; i++) t.getColumnModel().getColumn(i).setPreferredWidth(w[i]);
        t.setDefaultRenderer(Object.class, new javax.swing.table.DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable tb, Object v, boolean s, boolean f, int r, int c0) {
                super.getTableCellRendererComponent(tb, v, s, false, r, c0);
                String st = preview.get(r).status;
                setForeground(switch (st) { case "Duplicate" -> c("#7c2525"); case "Incomplete" -> c("#7a5700"); case "Invalid date" -> c("#8b3a00"); case "Update" -> PRIMARY_DARK; default -> TEXT; });
                setBackground(s ? c("#cfe2e8") : CARD);
                setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
                return this;
            }
        });
        String summary = nNew + " new  ·  " + (nUpdate > 0 ? nUpdate + " to update  ·  " : "") + nDup + " unchanged or duplicate  ·  " + nInc + " incomplete  ·  " + nInvalid + " invalid date(s)";
        JPanel c = new JPanel(new BorderLayout(0, 6));
        c.setOpaque(false);
        JPanel head = Ui.vbox();
        Ui.addAll(head, Ui.title("Review " + filename, 18f), Ui.gap(2), Ui.label(summary, Font.PLAIN, 13f, c("#52606d")));
        c.add(head, BorderLayout.NORTH);
        c.add(Ui.scroll(t), BorderLayout.CENTER);
        c.add(Ui.wrap("Unchanged rows, duplicates and rows with invalid dates are skipped. Named rows with missing info can be imported with the second button.", 980, 12f, c("#52606d")), BorderLayout.SOUTH);
        int dup = nDup;
        String label = nNew > 0 ? "Import " + nNew + " new" : "Import";
        if (nUpdate > 0) label += nNew > 0 ? " and update " + nUpdate + " existing" : " updates for " + nUpdate + " student(s)"; else if (nNew > 0) label = "Import " + nNew + " complete rows";
        java.util.function.Consumer<Boolean> doImport = include -> {
            List<Store.UndoItem> undo = new ArrayList<>();
            Importer.Result res = Importer.apply(app.store, preview, include, undo);
            if (res.added() == 0 && res.updated() == 0 && res.skipped() == 0) { Ui.info(d, "Nothing to import", "There are no new or changed rows to import."); return; }
            if (!undo.isEmpty()) app.setUndo(undo);
            d.dispose();
            app.refresh();
            if (!app.store.lastSaveError.isEmpty()) { app.showSaveError(); return; }
            if (!undo.isEmpty()) app.showSaved("Import complete · undo is available");
            String msg = "Added " + res.added() + " new student record(s)." + (res.updated() > 0 ? "\nUpdated " + res.updated() + " existing student(s)." : "") + (res.renewalsStarted() > 0 ? "\nStarted the next renewal for " + res.renewalsStarted() + " student(s) with a new visa date." : "") + "\nSkipped " + (dup + res.skipped()) + " unchanged or duplicate row(s).";
            Ui.info(app.frame, "Import complete", msg);
        };
        JButton main = Ui.button(label, Ui.Kind.PRIMARY, () -> doImport.accept(false));
        main.setEnabled(nNew > 0 || nUpdate > 0);
        if (namedIncomplete > 0) Ui.dialogBody(d, c, Ui.button("Cancel", d::dispose), main, Ui.button("Import named rows including " + namedIncomplete + " incomplete", () -> doImport.accept(true)));
        else Ui.dialogBody(d, c, Ui.button("Cancel", d::dispose), main);
        d.setVisible(true);
    }

    // ------------------------------------------------------------ due today and countries
    public static void dueToday(App app) {
        LocalDate today = LocalDate.now();
        int months = app.store.reminderMonths();
        List<Student> visa = new ArrayList<>(), soon = new ArrayList<>(), ready = new ArrayList<>();
        for (Student s : app.store.active()) {
            if (Util.emailDue(s, months, today)) visa.add(s);
            if (Util.visaSoon(s, today)) soon.add(s);
            if (Util.readyToStart(s, months, today)) ready.add(s);
        }
        soon.sort(Comparator.comparing((Student s) -> s.visaExpiry));
        if (visa.isEmpty() && soon.isEmpty() && ready.isEmpty()) { Ui.info(app.frame, "All caught up!", "Nothing is due today."); return; }
        JDialog d = Ui.dialog(app.frame, "Due today", 580, 600);
        JPanel c = Ui.vbox();
        Ui.addAll(c, Ui.title("Due today", 20f), Ui.label(Util.fmtLong(today), Font.PLAIN, 13f, MUTED), Ui.gap(10));
        dueSection(app, d, c, "Visa email reminders", AMBER, visa, "Reminders due");
        dueSection(app, d, c, "Visa expired or expiring within 30 days", RED, soon, "Visa expiring (30 days)");
        dueSection(app, d, c, "Ready to start (reminder date reached, still \"Not yet\")", PRIMARY, ready, "Not yet");
        JScrollPane sp = Ui.scroll(c);
        sp.setBorder(null);
        sp.getViewport().setBackground(BG);
        d.add(Ui.pad(sp, 14, 18, 0, 18), BorderLayout.CENTER);
        JPanel south = Ui.panel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        south.setBorder(BorderFactory.createEmptyBorder(8, 18, 14, 18));
        south.add(Ui.button("Close", d::dispose));
        d.add(south, BorderLayout.SOUTH);
        d.setVisible(true);
    }

    private static void dueSection(App app, JDialog d, JPanel c, String title, Color color, List<Student> list, String filter) {
        if (list.isEmpty()) return;
        JLabel head = Ui.label("  " + title + "  (" + list.size() + ")", Font.BOLD, 13f, Color.WHITE);
        head.setOpaque(true); head.setBackground(color); head.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        head.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        JPanel card = new JPanel(); card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS)); card.setBackground(CARD); card.setBorder(BorderFactory.createLineBorder(BORDER));
        for (Student s : list) {
            JPanel row = new JPanel(new BorderLayout()); row.setOpaque(false); row.setBorder(BorderFactory.createEmptyBorder(5, 12, 5, 12));
            row.add(Ui.label(s.name + (s.country.isEmpty() ? "" : "   " + s.country), Font.BOLD, 13f, TEXT), BorderLayout.WEST);
            row.add(Ui.label(Util.nz(s.visaExpiry), Font.PLAIN, 12f, MUTED), BorderLayout.EAST);
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
            card.add(row);
        }
        JPanel btn = Ui.panel(new FlowLayout(FlowLayout.RIGHT, 0, 4));
        btn.add(Ui.button("See in list", () -> { d.dispose(); app.showList(filter, null, null); }));
        btn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        Ui.addAll(c, head, card, btn, Ui.gap(6));
    }

    public static void countries(App app, String selected) {
        List<Student> active = app.store.active();
        List<String> raw = new ArrayList<>();
        for (Student s : active) raw.add(s.country);
        List<Util.CountryCount> groups = Util.countryCounts(raw);
        if (groups.isEmpty()) return;
        Map<String, List<String>> names = new LinkedHashMap<>();
        for (Student s : active) {
            String label = Util.cleanCountry(s.country).isEmpty() ? "Not set" : Util.cleanCountry(s.country);
            String canon = groups.stream().map(Util.CountryCount::label).filter(g -> g.equalsIgnoreCase(label)).findFirst().orElse(label);
            names.computeIfAbsent(canon, k -> new ArrayList<>()).add(s.name.isEmpty() ? "(no name)" : s.name);
        }
        names.values().forEach(l -> l.sort(String.CASE_INSENSITIVE_ORDER));
        JDialog d = Ui.dialog(app.frame, "Students by country", 540, 600);
        int totalStudents = 0, totalCountries = 0;
        for (Util.CountryCount g : groups) { totalStudents += g.count(); if (!g.label().equals("Not set")) totalCountries++; }
        JTextField search = Ui.field("", 20);
        JPanel body = new Dashboard.ScrollPanel();
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setBackground(BG);
        List<Object[]> sections = new ArrayList<>();
        for (int i = 0; i < groups.size(); i++) {
            Util.CountryCount g = groups.get(i);
            List<String> list = names.getOrDefault(g.label(), List.of());
            boolean open = g.label().equals(selected) || (selected == null && i == 0);
            Color accent = g.label().equals("Not set") ? NOT_SET : COUNTRY_COLORS[i % COUNTRY_COLORS.length];
            JPanel section = new JPanel(); section.setLayout(new BoxLayout(section, BoxLayout.Y_AXIS)); section.setOpaque(false);
            JPanel head = new JPanel(new BorderLayout(8, 0)); head.setBackground(CARD); head.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(BORDER), BorderFactory.createEmptyBorder(8, 0, 8, 12)));
            JPanel bar = new JPanel(); bar.setBackground(accent); bar.setPreferredSize(new Dimension(5, 1));
            JLabel arrow = Ui.label(open ? "▼" : "►", Font.PLAIN, 14f, MUTED);
            JPanel mid = Ui.panel(new FlowLayout(FlowLayout.LEFT, 6, 0)); mid.add(arrow); mid.add(Ui.label(g.label(), Font.BOLD, 14f, TEXT));
            JLabel pill = Ui.label(" " + Util.plural(g.count(), "student") + " ", Font.BOLD, 12f, g.label().equals("Not set") ? TEXT : Color.WHITE);
            pill.setOpaque(true); pill.setBackground(accent);
            head.add(bar, BorderLayout.WEST); head.add(mid, BorderLayout.CENTER); head.add(pill, BorderLayout.EAST);
            head.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
            JPanel listPanel = new JPanel(); listPanel.setLayout(new BoxLayout(listPanel, BoxLayout.Y_AXIS)); listPanel.setBackground(CARD); listPanel.setBorder(BorderFactory.createLineBorder(BORDER));
            for (String n : list) {
                JLabel l = Ui.label("●  " + n, Font.PLAIN, 13f, PRIMARY);
                l.setBorder(BorderFactory.createEmptyBorder(6, 22, 6, 12));
                l.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                l.setAlignmentX(Component.LEFT_ALIGNMENT);
                l.addMouseListener(new MouseAdapter() { public void mouseClicked(MouseEvent e) { d.dispose(); app.showList("All students", null, n); } });
                listPanel.add(l);
            }
            listPanel.setVisible(open);
            head.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            head.addMouseListener(new MouseAdapter() { public void mouseClicked(MouseEvent e) { listPanel.setVisible(!listPanel.isVisible()); arrow.setText(listPanel.isVisible() ? "▼" : "►"); body.revalidate(); } });
            section.add(head); section.add(listPanel); section.add(Ui.gap(6));
            sections.add(new Object[]{section, g.label(), list});
            body.add(section);
        }
        search.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            void go() {
                String q = search.getText().trim().toLowerCase(Locale.ROOT);
                for (Object[] s : sections) {
                    @SuppressWarnings("unchecked") List<String> l = (List<String>) s[2];
                    boolean show = q.isEmpty() || ((String) s[1]).toLowerCase(Locale.ROOT).contains(q) || l.stream().anyMatch(n -> n.toLowerCase(Locale.ROOT).contains(q));
                    ((JComponent) s[0]).setVisible(show);
                }
                body.revalidate(); body.repaint();
            }
            public void insertUpdate(javax.swing.event.DocumentEvent e) { go(); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { go(); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { go(); }
        });
        JPanel top = Ui.panel(new BorderLayout());
        JPanel searchRow = Ui.panel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        searchRow.add(Ui.label("Search:")); searchRow.add(search);
        JPanel t1 = Ui.panel(new BorderLayout());
        t1.add(Ui.title("Students by country", 19f), BorderLayout.WEST);
        t1.add(Ui.label(totalStudents + " students · " + totalCountries + " countries", Font.PLAIN, 13f, MUTED), BorderLayout.EAST);
        top.add(t1, BorderLayout.NORTH);
        top.add(Ui.pad(searchRow, 8, 0, 8, 0), BorderLayout.SOUTH);
        JPanel c = Ui.panel(new BorderLayout());
        c.add(top, BorderLayout.NORTH);
        JScrollPane sp = new JScrollPane(body);
        sp.setBorder(null); sp.getViewport().setBackground(BG); sp.getVerticalScrollBar().setUnitIncrement(18);
        sp.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        c.add(sp, BorderLayout.CENTER);
        Ui.dialogBody(d, c, Ui.button("See full list", () -> { d.dispose(); app.showList("All students", null, null); }), Ui.button("Close", d::dispose));
        d.setVisible(true);
    }
}
