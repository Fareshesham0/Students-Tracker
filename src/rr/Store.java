package rr;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Keeps all students, history, notes and settings in one JSON file in the user's AppData folder. */
public final class Store {
    public record UndoItem(int id, Student before) {}
    public record Note(int studentId, String createdAt, String note) {}
    public record History(int studentId, String studentName, String studentNumber, String changedAt, String field, String oldValue, String newValue) {}

    public final Path dir;
    public final Path file;
    private final List<Student> students = new ArrayList<>();
    private final List<History> history = new ArrayList<>();
    private final List<Note> notes = new ArrayList<>();
    private final Map<String, String> settings = new LinkedHashMap<>();
    private final Object backupLock = new Object();
    private int nextId = 1;
    public String loadWarning = "";
    public boolean loadFailed = false;

    public static Path defaultDir() {
        String override = System.getProperty("rr.data");
        if (override != null && !override.isBlank()) return Paths.get(override);
        String appData = System.getenv("APPDATA");
        if (appData != null && !appData.isBlank()) return Paths.get(appData, "StudentRenewalReminders");
        return Paths.get(System.getProperty("user.home"), ".student-renewal-reminders");
    }

    public Store(Path dir) {
        this.dir = dir;
        this.file = dir.resolve("renewal_data.json");
        try { Files.createDirectories(dir); } catch (IOException ignored) { }
        load();
    }

    // ---------- loading and saving ----------
    private void load() {
        if (!Files.exists(file)) return;
        try {
            readFrom(Files.readString(file, StandardCharsets.UTF_8));
        } catch (Exception | StackOverflowError e) {
            loadFailed = true;
            String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            String copyNote = "";
            try {
                Path copy = dir.resolve("renewal_data_unreadable_" + stamp() + ".json");
                Files.copy(file, copy);
                copyNote = " A copy was kept at " + copy.getFileName() + ".";
            } catch (IOException ignored) { }
            loadWarning = "The data file could not be read (" + msg + "). Saving is paused to protect your data." + copyNote;
        }
    }

    private record ParsedData(List<Student> students, List<History> history, List<Note> notes, Map<String, String> settings, int nextId) {}

    private static ParsedData parseData(String text) {
        Map<String, Object> root = Json.asMap(Json.parse(text));
        List<Student> newStudents = new ArrayList<>();
        List<History> newHistory = new ArrayList<>();
        List<Note> newNotes = new ArrayList<>();
        Map<String, String> newSettings = new LinkedHashMap<>();
        for (Object o : Json.asList(root.get("students"))) newStudents.add(Student.fromMap(Json.asMap(o)));
        for (Object o : Json.asList(root.get("history"))) {
            try {
                Map<String, Object> m = Json.asMap(o);
                int sid = Math.toIntExact(Long.parseLong(Json.str(m.getOrDefault("student", "0"))));
                newHistory.add(new History(sid, Json.str(m.get("name")), Json.str(m.get("number")), Json.str(m.get("at")), Json.str(m.get("field")), Json.str(m.get("old")), Json.str(m.get("new"))));
            } catch (Exception ignored) { }
        }
        for (Object o : Json.asList(root.get("notes"))) {
            try {
                Map<String, Object> m = Json.asMap(o);
                int sid = Math.toIntExact(Long.parseLong(Json.str(m.getOrDefault("student", "0"))));
                newNotes.add(new Note(sid, Json.str(m.get("at")), Json.str(m.get("note"))));
            } catch (Exception ignored) { }
        }
        for (Map.Entry<String, Object> e : Json.asMap(root.get("settings")).entrySet()) newSettings.put(e.getKey(), Json.str(e.getValue()));
        int max = 0;
        for (Student s : newStudents) max = Math.max(max, s.id);
        int parsedNextId = 1;
        try { parsedNextId = Math.toIntExact(Long.parseLong(Json.str(root.getOrDefault("next_id", "1")))); } catch (Exception ignored) { }
        int newNextId = Math.max(max + 1, parsedNextId);
        return new ParsedData(newStudents, newHistory, newNotes, newSettings, newNextId);
    }

    private synchronized void applyData(ParsedData data) {
        students.clear(); students.addAll(data.students());
        history.clear(); history.addAll(data.history());
        notes.clear(); notes.addAll(data.notes());
        settings.clear(); settings.putAll(data.settings());
        nextId = data.nextId();
    }

    private void readFrom(String text) {
        applyData(parseData(text));
    }

    private synchronized String toJson() {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("format", "student-renewal-reminders");
        root.put("version", 1);
        root.put("next_id", nextId);
        List<Object> list = new ArrayList<>();
        for (Student s : students) list.add(s.toMap());
        root.put("students", list);
        List<Object> hist = new ArrayList<>();
        for (History h : history) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("student", h.studentId()); m.put("name", h.studentName()); m.put("number", h.studentNumber());
            m.put("at", h.changedAt()); m.put("field", h.field()); m.put("old", h.oldValue()); m.put("new", h.newValue());
            hist.add(m);
        }
        root.put("history", hist);
        List<Object> nl = new ArrayList<>();
        for (Note n : notes) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("student", n.studentId()); m.put("at", n.createdAt()); m.put("note", n.note());
            nl.add(m);
        }
        root.put("notes", nl);
        root.put("settings", new LinkedHashMap<String, Object>(settings));
        return Json.stringify(root);
    }

    /** Writes the data file safely (temporary file first, then rename). Returns true on success. */
    public synchronized boolean save() {
        if (loadFailed) {
            lastSaveError = "Data file failed to load; saving is blocked so existing data is not overwritten.";
            return false;
        }
        try {
            Files.createDirectories(dir);
            Path tmp = dir.resolve("renewal_data.json.tmp");
            Files.writeString(tmp, toJson(), StandardCharsets.UTF_8);
            try { Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException e) { Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING); }
            lastSaveError = "";
            return true;
        } catch (IOException e) {
            lastSaveError = e.getMessage() == null ? e.toString() : e.getMessage();
            return false;
        }
    }

    public String lastSaveError = "";

    public static String stamp() { return LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")); }
    public static String now() { return LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")); }

    // ---------- students ----------
    public synchronized List<Student> all() { return new ArrayList<>(students); }

    public synchronized List<Student> active() {
        List<Student> out = new ArrayList<>();
        for (Student s : students) if (!s.archived) out.add(s);
        return out;
    }

    public synchronized Student find(int id) {
        for (Student s : students) if (s.id == id) return s;
        return null;
    }

    public synchronized Student add(Student s) {
        s.id = nextId++;
        students.add(s);
        return s;
    }

    /** Puts a saved copy back (used by Undo). A null snapshot means the student did not exist before. */
    public synchronized void restore(int id, Student snapshot) {
        if (snapshot == null) {
            students.removeIf(s -> s.id == id);
            notes.removeIf(n -> n.studentId() == id);
            history.removeIf(h -> h.studentId() == id);
            return;
        }
        for (int i = 0; i < students.size(); i++) if (students.get(i).id == id) { students.set(i, snapshot.copy()); return; }
        students.add(snapshot.copy());
    }

    public synchronized void remove(int id) { students.removeIf(s -> s.id == id); }

    // ---------- history and notes ----------
    public synchronized void record(Student s, String field, String oldValue, String newValue) {
        record(s.id, s.name, s.studentId, field, oldValue, newValue);
    }

    public synchronized void record(int id, String name, String number, String field, String oldValue, String newValue) {
        String o = oldValue == null ? "" : oldValue, n = newValue == null ? "" : newValue;
        if (o.equals(n)) return;
        history.add(new History(id, Util.nz(name), Util.nz(number), now(), field, o, n));
    }

    public synchronized List<History> historyFor(int id) {
        List<History> out = new ArrayList<>();
        for (int i = history.size() - 1; i >= 0; i--) if (history.get(i).studentId() == id) out.add(history.get(i));
        return out;
    }

    public synchronized List<History> allHistory() { return new ArrayList<>(history); }

    public synchronized void addNote(int id, String note) { notes.add(new Note(id, now(), note)); }

    /** Newest first. Notes that start with [!] are pinned to the top when pinnedFirst is true. */
    public synchronized List<Note> notesFor(int id, boolean pinnedFirst) {
        List<Note> pinned = new ArrayList<>(), rest = new ArrayList<>();
        for (int i = notes.size() - 1; i >= 0; i--) {
            Note n = notes.get(i);
            if (n.studentId() != id) continue;
            if (pinnedFirst && n.note().startsWith("[!]")) pinned.add(n); else rest.add(n);
        }
        pinned.addAll(rest);
        return pinned;
    }

    /** Returns student IDs that have a matching note or history entry for the given lowercase query. */
    public synchronized Set<Integer> matchingNoteAndHistoryIds(String query) {
        Set<Integer> ids = new HashSet<>();
        for (Note n : notes) if (Util.lower(n.note()).contains(query)) ids.add(n.studentId());
        for (History h : history) {
            if (Util.lower(h.field()).contains(query) || Util.lower(h.oldValue()).contains(query) || Util.lower(h.newValue()).contains(query))
                ids.add(h.studentId());
        }
        return ids;
    }

    /** Removes orphaned contact notes for permanently deleted students while keeping history for reports. */
    public synchronized void pruneOrphanNotes(Set<Integer> keepIds) {
        Set<Integer> alive = new HashSet<>(keepIds);
        for (Student s : students) alive.add(s.id);
        notes.removeIf(n -> !alive.contains(n.studentId()));
    }

    // ---------- settings ----------
    public synchronized String get(String key, String def) { return settings.getOrDefault(key, def); }
    public synchronized void set(String key, Object value) { settings.put(key, String.valueOf(value)); }
    public synchronized void unset(String key) { settings.remove(key); }
    public synchronized int getInt(String key, int def, int min, int max) {
        try { return Math.max(min, Math.min(max, Integer.parseInt(get(key, String.valueOf(def)).trim()))); } catch (NumberFormatException e) { return def; }
    }
    public synchronized int reminderMonths() { return getInt("visa_reminder_months", 3, 0, 24); }

    // ---------- programme titles to choose from ----------
    public synchronized List<String> programmes() {
        List<String> out = new ArrayList<>();
        try { for (Object o : Json.asList(Json.parse(get("programme_list", "[]")))) out.add(Json.str(o)); } catch (RuntimeException ignored) { }
        return Util.distinctTitles(out);
    }
    public synchronized void setProgrammes(List<String> titles) { set("programme_list", Json.stringify(new ArrayList<Object>(Util.distinctTitles(titles)))); }
    /** Adds titles that are not in the list yet. Returns how many were new. */
    public synchronized int addProgrammes(List<String> titles) {
        List<String> all = programmes();
        int before = all.size();
        all.addAll(titles);
        setProgrammes(all);
        return programmes().size() - before;
    }

    // ---------- white-label university branding ----------
    public synchronized String uniName() { return get("uni_name", "").trim(); }
    public synchronized String uniCity() { String c = get("uni_city", "Kuala Lumpur").trim(); return c.isEmpty() ? "Kuala Lumpur" : c; }
    public synchronized String uniEmailLabel() { String e = get("uni_email_label", "University email").trim(); return e.isEmpty() ? "University email" : e; }
    public synchronized double uniLat() {
        try { return Math.max(-85.0, Math.min(85.0, Double.parseDouble(get("uni_lat", "3.139").trim()))); } catch (NumberFormatException e) { return 3.139; }
    }
    public synchronized double uniLng() {
        try { return Math.max(-180.0, Math.min(180.0, Double.parseDouble(get("uni_lng", "101.687").trim()))); } catch (NumberFormatException e) { return 101.687; }
    }
    public synchronized String uniHubLabel() {
        String n = uniName(), c = uniCity();
        return n.isEmpty() ? c : n + " · " + c;
    }
    public synchronized Path uniLogoPath() {
        Path p = dir.resolve("university_logo.png");
        return Files.exists(p) ? p : null;
    }

    // ---------- backups ----------
    public synchronized boolean autoBackupEnabled() { return get("auto_backup_enabled", "1").equals("1"); }
    /** Rejects UNC network share paths like \\server\share for safety. */
    public static boolean isUncPath(String raw) {
        if (raw == null) return false;
        String t = raw.trim();
        return t.startsWith("\\\\") || t.startsWith("//");
    }

    public synchronized Path backupFolder() {
        String f = get("auto_backup_dir", "").trim();
        if (f.isBlank() || isUncPath(f)) return dir.resolve("backups");
        return Paths.get(f);
    }
    public synchronized int backupKeep() { return getInt("auto_backup_keep", 14, 1, 365); }

    private static final DateTimeFormatter BACKUP_DATE_FMT = DateTimeFormatter.ofPattern("ddMMyyyy");

    private static LocalDate parseBackupDate(String fileName) {
        if (fileName == null || !fileName.startsWith("renewal_auto_") || fileName.length() < 26) return null;
        String digits = fileName.substring(13, 21);
        if (!digits.matches("\\d{8}")) return null;
        // Prefer ddMMyyyy (e.g. 16122026); fall back to legacy yyyyMMdd (e.g. 20261216) for older backups.
        try {
            int last4 = Integer.parseInt(digits.substring(4, 8));
            if (last4 >= 1900 && last4 <= 2999) return LocalDate.parse(digits, BACKUP_DATE_FMT);
        } catch (Exception ignored) { }
        try {
            return LocalDate.parse(digits, DateTimeFormatter.BASIC_ISO_DATE);
        } catch (Exception ignored) { return null; }
    }

    private static void pruneAutoBackups(Path folder, int keep) throws IOException {
        List<Path> files = new ArrayList<>();
        try (var ds = Files.newDirectoryStream(folder, "renewal_auto_*.json")) {
            for (Path p : ds) {
                if (parseBackupDate(p.getFileName().toString()) != null) files.add(p);
            }
        }
        files.sort(Comparator.comparing((Path p) -> parseBackupDate(p.getFileName().toString()))
            .thenComparing(p -> p.getFileName().toString()));
        for (int i = 0; i < files.size() - keep; i++) {
            try { Files.deleteIfExists(files.get(i)); } catch (IOException ignored) { }
        }
    }

    /** One backup file per day (ddMMyyyy). Returns the file, or null if nothing was done. */
    public Path runAutoBackup(boolean overwrite, boolean force) {
        boolean enabled;
        Path folder;
        int keep;
        String second;
        synchronized (this) {
            if (loadFailed) return null;
            enabled = autoBackupEnabled();
            if (!enabled && !force) return null;
            folder = backupFolder();
            keep = backupKeep();
            second = get("auto_backup_dir2", "").trim();
            if (isUncPath(second)) second = "";
        }
        Path path = folder.resolve("renewal_auto_" + LocalDate.now().format(BACKUP_DATE_FMT) + ".json");
        synchronized (backupLock) {
            try {
                Files.createDirectories(folder);
                if (Files.exists(path) && !(overwrite || force)) return null;
                String json = toJson();
                Path tmp = folder.resolve(path.getFileName() + ".tmp");
                Files.writeString(tmp, json, StandardCharsets.UTF_8);
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
                try { pruneAutoBackups(folder, keep); } catch (IOException ignored) { }
                String secondError = "";
                if (!second.isEmpty()) {
                    try {
                        Path f2 = Paths.get(second);
                        Files.createDirectories(f2);
                        Files.copy(path, f2.resolve(path.getFileName()), StandardCopyOption.REPLACE_EXISTING);
                        try { pruneAutoBackups(f2, keep); } catch (IOException ignored) { }
                    } catch (IOException | RuntimeException e2) {
                        String m2 = e2.getMessage();
                        secondError = "Second folder: " + (m2 == null || m2.isBlank() ? e2.getClass().getSimpleName() : m2);
                    }
                }
                String stamp = OffsetDateTime.now().withNano(0).toString();
                synchronized (this) {
                    set("last_auto_backup_at", stamp); set("last_auto_backup_path", path.toString()); set("last_backup_at", stamp); set("auto_backup_error", secondError);
                    save();
                }
                return path;
            } catch (IOException e) {
                String msg = e.getMessage();
                synchronized (this) { set("auto_backup_error", msg == null || msg.isBlank() ? e.getClass().getSimpleName() : msg); save(); }
                return null;
            }
        }
    }

    public synchronized void backupTo(Path target) throws IOException {
        Files.writeString(target, toJson(), StandardCharsets.UTF_8);
        set("last_backup_at", OffsetDateTime.now().withNano(0).toString());
        save();
    }

    /** Where the Back up button saves: "Backups" in the app's own folder. Daily backups keep their own setting (backupFolder). */
    public Path manualBackupFolder() { return Util.appFolder().resolve("Backups"); }

    /** The Back up button: a time-stamped copy in the app folder. These copies are never deleted automatically. */
    public synchronized Path backupNow() throws IOException {
        Path folder = manualBackupFolder();
        Files.createDirectories(folder);
        Path target = folder.resolve("renewal_backup_" + stamp() + ".json");
        backupTo(target);
        return target;
    }

    private static final DateTimeFormatter MANUAL_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");
    /** When a Back up button copy was made, or null for any other file. */
    private static LocalDateTime manualBackupTime(String fileName) {
        if (!fileName.matches("renewal_backup_\\d{8}_\\d{6}\\.json")) return null;
        try { return LocalDateTime.parse(fileName.substring(15, 30), MANUAL_STAMP); } catch (DateTimeException e) { return null; }
    }
    private static LocalDateTime backupTime(Path p) {
        String n = p.getFileName().toString();
        LocalDateTime manual = manualBackupTime(n);
        if (manual != null) return manual;
        LocalDate d = parseBackupDate(n);
        return d == null ? LocalDateTime.MIN : d.atStartOfDay();
    }

    public record BackupInfo(Path path, String label, long size, Integer count) {}

    public synchronized List<BackupInfo> listAutoBackups() {
        List<BackupInfo> out = new ArrayList<>();
        List<Path> files = new ArrayList<>();
        for (Path folder : new LinkedHashSet<>(List.of(manualBackupFolder().toAbsolutePath().normalize(), backupFolder().toAbsolutePath().normalize()))) {
            if (!Files.isDirectory(folder)) continue;
            try (var ds = Files.newDirectoryStream(folder, "renewal_{auto,backup}_*.json")) { for (Path p : ds) files.add(p); } catch (IOException | DirectoryIteratorException ignored) { }
        }
        files.sort(Comparator.comparing(Store::backupTime).reversed());
        for (Path p : files) {
            LocalDateTime when = backupTime(p);
            if (when.equals(LocalDateTime.MIN)) continue;
            boolean manual = manualBackupTime(p.getFileName().toString()) != null;
            try {
                Integer count = null;
                try { count = Json.asList(Json.asMap(Json.parse(Files.readString(p))).get("students")).size(); } catch (Exception ignored) { }
                out.add(new BackupInfo(p, when.format(DateTimeFormatter.ofPattern(manual ? "EEEE, dd MMMM yyyy, HH:mm" : "EEEE, dd MMMM yyyy", Util.EN)), Files.size(p), count));
            } catch (Exception ignored) { }
        }
        return out;
    }

    private static final Set<String> SAFE_RESTORE_SETTINGS = Set.of(
        "visa_reminder_months", "email_templates", "uni_name", "uni_city",
        "uni_email_label", "uni_lat", "uni_lng", "font_size",
        "global_map_mode", "global_panels_hidden", "programme_list"
    );

    /** Replaces everything with the backup after saving a safety copy. Only safe allow-listed settings are restored (never folder paths). */
    public synchronized Path restoreFrom(Path backup) throws IOException {
        String text = Files.readString(backup, StandardCharsets.UTF_8);
        ParsedData parsed;
        try {
            Map<String, Object> root = Json.asMap(Json.parse(text));
            if (!(root.get("students") instanceof List)) throw new IOException("This file doesn't look like a valid renewal app backup.");
            parsed = parseData(text);
        } catch (RuntimeException | StackOverflowError e) {
            throw new IOException("This file doesn't look like a valid renewal app backup.", e);
        }
        String prevJson = toJson();
        ParsedData prevSnapshot = new ParsedData(
            new ArrayList<>(students), new ArrayList<>(history), new ArrayList<>(notes),
            new LinkedHashMap<>(settings), nextId);
        boolean prevLoadFailed = loadFailed;

        Path safety = dir.resolve("renewal_backup_before_restore_" + stamp() + ".json");
        Files.writeString(safety, prevJson, StandardCharsets.UTF_8);

        // Keep local machine settings (backup folders, theme, notification task) and only apply safe allow-listed settings from backup
        Map<String, String> mergedSettings = new LinkedHashMap<>(settings);
        for (Map.Entry<String, String> e : parsed.settings().entrySet()) {
            if (SAFE_RESTORE_SETTINGS.contains(e.getKey())) mergedSettings.put(e.getKey(), e.getValue());
        }
        ParsedData safeData = new ParsedData(parsed.students(), parsed.history(), parsed.notes(), mergedSettings, parsed.nextId());
        loadFailed = false;
        applyData(safeData);
        if (!save()) {
            applyData(prevSnapshot);
            loadFailed = prevLoadFailed;
            throw new IOException("Could not save restored data: " + lastSaveError);
        }
        return safety;
    }
}
