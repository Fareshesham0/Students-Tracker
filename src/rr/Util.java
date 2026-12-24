package rr;

import java.time.*;
import java.time.format.*;
import java.util.*;
import java.util.regex.*;

/** Shared constants and small helpers (dates, countries, missing documents). */
public final class Util {
    private Util() {}

    public static final String[] MONTHS = {"January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"};
    public static final String[] STUDY_STATUSES = {"In Study", "Defer (NonMC)", "Deferred (UnReg)", "VIVA (PG)", "Extended VIVA (PG)", "Study Completed", "Quitted"};
    public static final String[] GENDERS = {"", "Female", "Male"};
    public static final String[] MODES = {"", "By Research", "By Course work", "Other"};

    /** An Excel date number such as 45931 becomes "01/07/2026". Any other text is returned unchanged. */
    public static String excelDateText(String v) {
        if (v == null) return "";
        // intake dates saved before dates were shown as dd/mm/yyyy ("1 Oct 2025") get the same style, so a new import doesn't see a change
        if (v.trim().matches("\\d{1,2} [A-Za-z]{3,9} \\d{4}")) { LocalDate t = asDate(parseDate(v.trim())); return t == null ? v : String.format("%02d/%02d/%04d", t.getDayOfMonth(), t.getMonthValue(), t.getYear()); }
        if (!v.trim().matches("\\d{5}(\\.\\d+)?")) return v;
        LocalDate d = asDate(parseDate(v.trim()));
        return d == null ? v : String.format("%02d/%02d/%04d", d.getDayOfMonth(), d.getMonthValue(), d.getYear());
    }

    /** Matches a typed or old study status to the current list ("" when unknown). */
    public static String migrateStudyStatus(String v) {
        String n = v == null ? "" : v.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        if (n.isEmpty()) return "";
        for (String s : STUDY_STATUSES) if (s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "").equals(n)) return s;
        return switch (n) {
            case "studying", "study", "active", "instudy" -> "In Study";
            case "defer", "deferred", "ondeferment", "defernonmc", "nonmc" -> "Defer (NonMC)";
            case "deferunreg", "unreg", "deferredunreg" -> "Deferred (UnReg)";
            case "viva", "vivapg" -> "VIVA (PG)";
            case "extendedviva", "extendedvivapg" -> "Extended VIVA (PG)";
            case "completed", "complete", "graduated", "finished", "studycomplete" -> "Study Completed";
            case "quit", "withdrawn", "left", "droppedout", "discontinued" -> "Quitted";
            default -> "";
        };
    }
    public static final String[] RENEWAL_STATUSES = {"Not yet", "Collected", "Submitted to EMGS", "EMGS request passport", "On hold (EMGS issue)", "Done"};
    public static final int PASSPORT_WARNING_DAYS = 183;
    public static final Locale EN = Locale.ENGLISH;
    private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("dd MMM yyyy", EN);
    private static final DateTimeFormatter LONG = DateTimeFormatter.ofPattern("EEEE, dd MMMM yyyy", EN);
    private static final DateTimeFormatter DMY = DateTimeFormatter.ofPattern("dd/MM/uuuu", EN);

    public static String fmt(LocalDate d) { return d == null ? "" : d.format(SHORT); }
    public static String fmtLong(LocalDate d) { return d.format(LONG); }
    /** A date as dd/MM/yyyy. */
    public static String fmtDMY(LocalDate d) { return d == null ? "" : d.format(DMY); }
    /** A stored date (yyyy-MM-dd) shown as dd/MM/yyyy for the list; any non-date text is returned unchanged. */
    public static String dmy(String stored) { LocalDate d = asDate(stored); return d == null ? nz(stored) : d.format(DMY); }
    public static String plural(int n, String word) { return n + " " + word + (n == 1 ? "" : "s"); }
    public static String lower(String s) { return s == null ? "" : s.toLowerCase(Locale.ROOT); }
    public static String norm(String s) { return s == null ? "" : s.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT); }
    public static String nz(String s) { return s == null ? "" : s; }

    /** The folder the app sits in (next to Students Tracker.exe), however it was opened. */
    public static java.nio.file.Path appFolder() {
        String exe = System.getProperty("jpackage.app-path", "");   // set by the Students Tracker.exe launcher
        java.nio.file.Path parent = exe.isBlank() ? null : java.nio.file.Paths.get(exe).toAbsolutePath().getParent();
        return parent != null ? parent : java.nio.file.Paths.get("").toAbsolutePath();
    }

    /** Tidies spaces and drops blanks and repeats (ignoring capitals), keeping the order. */
    public static List<String> distinctTitles(Collection<String> values) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String v : values) { String t = nz(v).replaceAll("\\s+", " ").trim(); if (!t.isEmpty()) out.putIfAbsent(lower(t), t); }
        return new ArrayList<>(out.values());
    }

    public static LocalDate asDate(String v) {
        try { return v == null || v.isBlank() ? null : LocalDate.parse(v.trim()); } catch (DateTimeException e) { return null; }
    }

    private static final String[] DATE_FORMATS = {"uuuu-M-d", "uuuu/M/d", "d/M/uuuu", "M/d/uuuu", "d-M-uuuu", "M-d-uuuu", "d MMM uuuu", "MMM d, uuuu", "MMMM d, uuuu", "d MMMM uuuu", "d/M/uu", "M/d/uu", "d-M-uu", "M-d-uu"};

    /** Turns many date spellings (and Excel serial numbers) into yyyy-MM-dd. Unknown text is returned unchanged. */
    public static String parseDate(String value) {
        if (value == null || value.isBlank()) return "";
        String s = value.trim();
        if (s.matches("\\d+(\\.\\d+)?")) {
            try {
                double serial = Double.parseDouble(s);
                if (serial > 20000 && serial < 80000) return LocalDate.of(1899, 12, 30).plusDays((long) serial).toString();
            } catch (NumberFormatException ignored) { }
        }
        if (s.length() > 10 && s.matches("\\d{4}[-/]\\d{1,2}[-/]\\d{1,2}[T ]\\d{1,2}:\\d{2}.*")) s = s.replaceFirst("[T ]\\d{1,2}:\\d{2}.*", "");
        else if (s.matches("\\d{1,2}[-/]\\d{1,2}[-/]\\d{2,4} \\d{1,2}:\\d{2}.*")) s = s.replaceFirst(" \\d{1,2}:\\d{2}.*", "");
        for (String f : DATE_FORMATS) {
            try {
                DateTimeFormatter df = new DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(f).toFormatter(EN).withResolverStyle(ResolverStyle.STRICT);
                return LocalDate.parse(s.replaceAll("(?i)\\bSept\\b", "Sep"), df).toString();
            } catch (DateTimeException ignored) { }
        }
        return s;
    }

    public static LocalDate reminderDate(String visa, int monthsBefore) {
        LocalDate d = asDate(visa);
        if (d == null) return null;
        return d.minusMonths(Math.max(0, Math.min(24, monthsBefore)));
    }

    public static List<String> splitItems(String text) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for (String p : nz(text).split("[,\\n;]")) if (!p.trim().isEmpty()) out.add(p.trim());
        return new ArrayList<>(out);
    }

    public static List<String> missingDocuments(Student s) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        if (!s.checklistPassportReceived) out.add("Passport");
        if (!s.photoReceived) out.add("Visa copy");
        if (!s.formsReceived) out.add("Attendance slip");
        if (!s.lastResultReceived) out.add("Last result");
        if (!s.otherDocumentsReceived) out.add("Other required documents");
        out.addAll(splitItems(s.customMissingDocuments));
        return new ArrayList<>(out);
    }

    /** Students still to chase for documents: not "Not yet", and not already submitted or done. */
    /** Students who finished their studies or left: they no longer need visa reminders. */
    public static boolean finished(Student s) { return "Study Completed".equals(s.studyStatus) || "Quitted".equals(s.studyStatus); }

    /** The Complete column says Yes (every document received): the renewal is finished and the student leaves the reminder lists.
     *  The Application status (even "Done") is only a label and never does this. */
    public static boolean complete(Student s) { return missingDocuments(s).isEmpty(); }

    /** True for any post-submission EMGS stage. */
    public static boolean isSubmitted(String status) {
        return "Submitted to EMGS".equals(status) || "EMGS request passport".equals(status)
            || "On hold (EMGS issue)".equals(status) || "EMGS issue".equals(status);
    }

    public static boolean hasMissingDocuments(Student s) {
        return !finished(s) && !"Not yet".equals(s.renewalStatus) && !isSubmitted(s.renewalStatus) && !"Done".equals(s.renewalStatus) && !missingDocuments(s).isEmpty();
    }

    public static boolean emailDue(Student s, int months, LocalDate today) {
        LocalDate due = reminderDate(s.visaExpiry, months);
        return !s.emailSent && !s.archived && !finished(s) && !complete(s) && due != null && !due.isAfter(today);
    }

    /** Visa has already expired or expires within 30 days and the renewal is not finished. */
    public static boolean visaSoon(Student s, LocalDate today) {
        LocalDate e = asDate(s.visaExpiry);
        return e != null && !s.archived && !finished(s) && !complete(s) && !e.isAfter(today.plusDays(30));
    }

    /** A "Not yet" student whose visa reminder date has arrived, so their renewal can start. */
    public static boolean readyToStart(Student s, int months, LocalDate today) {
        LocalDate due = reminderDate(s.visaExpiry, months);
        return !s.archived && !finished(s) && !complete(s) && "Not yet".equals(s.renewalStatus) && due != null && !due.isAfter(today);
    }

    public static boolean passportSoon(Student s, LocalDate today) {
        LocalDate p = asDate(s.passportExpiry);
        return p != null && !finished(s) && !p.isAfter(today.plusDays(PASSPORT_WARNING_DAYS));
    }

    // ---- countries ----
    public record CountryCount(String label, int count) {}

    public static String cleanCountry(String v) { return nz(v).replaceAll("\\s+", " ").trim(); }

    private static String titleCase(String s) {
        StringBuilder sb = new StringBuilder();
        boolean up = true;
        for (char c : s.toCharArray()) {
            sb.append(up ? Character.toUpperCase(c) : Character.toLowerCase(c));
            up = !Character.isLetter(c);
        }
        return sb.toString();
    }

    /** Groups countries ignoring case and extra spaces: biggest first, "Not set" last. */
    public static List<CountryCount> countryCounts(Collection<String> values) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        Map<String, Map<String, Integer>> spellings = new HashMap<>();
        for (String v : values) {
            String text = cleanCountry(v);
            String key = text.toLowerCase(Locale.ROOT);
            counts.merge(key, 1, Integer::sum);
            if (!text.isEmpty()) spellings.computeIfAbsent(key, k -> new LinkedHashMap<>()).merge(text, 1, Integer::sum);
        }
        List<CountryCount> out = new ArrayList<>();
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            String label;
            if (!e.getKey().isEmpty()) {
                label = Collections.max(spellings.get(e.getKey()).entrySet(), Map.Entry.comparingByValue()).getKey();
                if (label.equals(label.toLowerCase(Locale.ROOT))) label = titleCase(label);
            } else label = "Not set";
            out.add(new CountryCount(label, e.getValue()));
        }
        out.sort(Comparator.comparing((CountryCount c) -> c.label().equals("Not set")).thenComparing(c -> -c.count()).thenComparing(c -> c.label().toLowerCase(Locale.ROOT)));
        return out;
    }

    /** Prevents spreadsheet apps from running text cells starting with =, +, -, @, tab, or carriage return as formulas. */
    public static String safeCell(String s) {
        if (s == null || s.isEmpty()) return "";
        char c0 = s.charAt(0);
        if (c0 == '\t' || c0 == '\r' || c0 == '\n') return "'" + s;
        String trimmed = s.stripLeading();
        if (trimmed.isEmpty()) return s;
        char c = trimmed.charAt(0);
        if (c == '=' || c == '+' || c == '-' || c == '@') {
            if (c0 == '-' && s.matches("-\\d+(\\.\\d+)?")) return s;
            return "'" + s;
        }
        return s;
    }

    public static String csvEscape(String s) {
        s = safeCell(s);
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) return "\"" + s.replace("\"", "\"\"") + "\"";
        return s;
    }

    private static char detectCsvDelimiter(String text) {
        int commas = 0, semis = 0, tabs = 0;
        boolean q = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '"') q = !q;
            else if (!q) {
                if (c == '\n' || c == '\r') {
                    if (commas + semis + tabs > 0) break;
                } else if (c == ',') commas++;
                else if (c == ';') semis++;
                else if (c == '\t') tabs++;
            }
        }
        if (semis > commas && semis >= tabs) return ';';
        if (tabs > commas && tabs > semis) return '\t';
        return ',';
    }

    public static List<List<String>> parseCsv(String text) {
        if (text.startsWith("\uFEFF")) text = text.substring(1);
        char delim = detectCsvDelimiter(text);
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') { cell.append('"'); i++; } else quoted = false;
                } else cell.append(c);
            } else if (c == '"') quoted = true;
            else if (c == delim) { row.add(cell.toString()); cell.setLength(0); }
            else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                row.add(cell.toString()); cell.setLength(0);
                if (!(row.size() == 1 && row.get(0).isEmpty())) rows.add(row);
                row = new ArrayList<>();
            } else cell.append(c);
        }
        if (cell.length() > 0 || !row.isEmpty()) { row.add(cell.toString()); rows.add(row); }
        return rows;
    }

    /** Formats a share percentage cleanly: shows 1 decimal place (e.g. "0.4%") when non-zero &lt; 1%, or "&lt;0.1%" if tiny. */
    public static String fmtPct(int count, int total) {
        if (count <= 0 || total <= 0) return "0%";
        double pct = 100.0 * count / total;
        if (pct < 0.1) return "<0.1%";
        if (pct < 1.0) return String.format(Locale.ROOT, "%.1f%%", pct);
        return Math.round(pct) + "%";
    }
}
