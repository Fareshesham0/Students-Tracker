package test;

import rr.*;
import java.io.IOException;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;

/** Zero-dependency unit tests for Student Renewal Reminders. */
public final class AppTest {
    private static int passed = 0;

    private static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("FAILED: " + name);
        passed++;
    }

    private static void eq(Object actual, Object expected, String name) {
        if (!Objects.equals(actual, expected))
            throw new AssertionError("FAILED: " + name + " (expected=" + expected + ", actual=" + actual + ")");
        passed++;
    }

    public static void main(String[] args) throws Exception {
        testDates();
        testStatuses();
        testMailFormatting();
        testImporterHomeAddressAndDedup();
        testStoreReliabilityAndIndexing();
        testXlsxFormatAndSafety();
        testCompletionPhoneAndProgrammes();
        testBackupButton();
        System.out.println("All " + passed + " tests passed.");
    }

    private static void testDates() {
        eq(Util.parseDate("2026-12-11"), "2026-12-11", "ISO date");
        eq(Util.parseDate("15/03/2027"), "2027-03-15", "dd/MM/yyyy date");
        eq(Util.parseDate("15/03/27"), "2027-03-15", "dd/MM/yy 2-digit year");
        eq(Util.parseDate("15-03-27"), "2027-03-15", "dd-MM-yy 2-digit year");
        eq(Util.parseDate("sept 1, 2026"), "2026-09-01", "case-insensitive Sept");
        eq(Util.parseDate("45931"), "2025-10-01", "Excel serial date");
        eq(Util.parseDate("Pending approval"), "Pending approval", "free-text preserved");
        eq(Util.dmy("2027-03-15"), "15/03/2027", "dmy formats stored ISO date");
        eq(Util.dmy("Pending approval"), "Pending approval", "dmy keeps free text");
    }

    private static void testStatuses() {
        check(Util.isSubmitted("Submitted to EMGS"), "isSubmitted Submitted to EMGS");
        check(Util.isSubmitted("EMGS request passport"), "isSubmitted EMGS request passport");
        check(Util.isSubmitted("EMGS issue"), "isSubmitted EMGS issue");
        check(!Util.isSubmitted("Waiting for documents"), "isSubmitted Waiting");
        check(!Util.isSubmitted("Done"), "isSubmitted Done");

        Student s = new Student();
        s.studyStatus = "In Study";
        s.renewalStatus = "Waiting for documents";
        check(Util.hasMissingDocuments(s), "missing docs while waiting");
        s.renewalStatus = "EMGS request passport";
        check(!Util.hasMissingDocuments(s), "no missing docs on EMGS request passport");
        s.renewalStatus = "EMGS issue";
        check(!Util.hasMissingDocuments(s), "no missing docs on EMGS issue");
        s.renewalStatus = "Done";
        check(!Util.hasMissingDocuments(s), "no missing docs on Done");
        check(Arrays.asList(App.FILTERS).contains("Renewal done"), "App.FILTERS includes Renewal done");
    }

    private static void testMailFormatting() {
        Student s = new Student();
        s.name = "Aisha";
        s.email = "aisha@unikl.edu.my";
        s.visaExpiry = "2027-03-15";
        s.passportExpiry = "2029-08-20";
        Mail.Template t = new Mail.Template(
            "Test",
            "Visa {visa_expiry}",
            "Hi {name}, visa={visa_expiry}, remind={reminder_date}, passport={passport_expiry}"
        );
        String[] out = Mail.build(s, false, t, 3);
        eq(out[0], "Visa 15/03/2027", "subject uses dd/MM/yyyy");
        eq(out[1], "Hi Aisha, visa=15/03/2027, remind=15/12/2026, passport=20/08/2029", "body uses dd/MM/yyyy");

        s.visaExpiry = "Waiting renewal";
        String[] freeOut = Mail.build(s, false, t, 3);
        eq(freeOut[0], "Visa Waiting renewal", "subject preserves free text expiry");
    }

    private static void testImporterHomeAddressAndDedup() {
        Student existing = new Student();
        existing.id = 1;
        existing.name = "Ali";
        existing.studentId = "S001";
        existing.address1 = "No 10";
        existing.city = "Kuala Lumpur";
        existing.visaExpiry = "2027-01-01";

        Student incomingSame = new Student();
        incomingSame.name = "Ali";
        incomingSame.studentId = "S001";
        incomingSame.address1 = "No 10, Kuala Lumpur"; // imported via home_address
        Map<String, String[]> noDiff = Importer.changes(incomingSame, existing);
        check(!noDiff.containsKey("home_address"), "home_address matches fullAddress without false diff");

        Importer.set(existing, "home_address", "New Single Line Address");
        eq(existing.fullAddress(), "New Single Line Address", "setting home_address replaces fullAddress");

        List<String> headers = List.of("Student Name", "Student ID", "Application status", "Visa Expiry");
        Map<String, Integer> detected = Importer.detectColumns(headers);
        eq(detected.get("renewal_status"), 2, "detects Application status header");

        List<List<String>> rows = List.of(
            headers,
            List.of("Omar", "S100", "Not yet", "2027-06-01"),
            List.of("Omar Duplicate", "S100", "Not yet", "2027-07-01")
        );
        List<Importer.Item> preview = Importer.preview(rows, detected, true, List.of());
        eq(preview.get(0).status, "New", "first Student ID row is New");
        eq(preview.get(1).status, "Duplicate", "second row with same Student ID is Duplicate");
    }

    private static void testStoreReliabilityAndIndexing() throws IOException {
        Path tmpDir = Files.createTempDirectory("rr_test_store");
        try {
            Store st = new Store(tmpDir);
            Student a = new Student();
            a.name = "Zara";
            a.studentId = "S200";
            st.add(a);
            st.addNote(a.id, "Called guardian about passport");
            st.record(a, "Country", "", "Indonesia");
            check(st.save(), "initial store save succeeds");
            eq(st.lastSaveError, "", "lastSaveError cleared on save");

            Set<Integer> hits = st.matchingNoteAndHistoryIds("guardian");
            check(hits.contains(a.id), "matchingNoteAndHistoryIds finds note hit");
            Set<Integer> histHits = st.matchingNoteAndHistoryIds("indonesia");
            check(histHits.contains(a.id), "matchingNoteAndHistoryIds finds history hit");

            // Corrupt backup should not overwrite in-memory students
            Path badBackup = tmpDir.resolve("bad_backup.json");
            Files.writeString(badBackup, "{ \"students\": [ { \"id\": \"not-a-number\" } ] }");
            boolean threw = false;
            try {
                st.restoreFrom(badBackup);
            } catch (IOException expected) {
                threw = true;
            }
            check(threw, "corrupt backup throws IOException");
            eq(st.all().size(), 1, "existing student preserved after corrupt restore");

            // Removing student + pruning orphan notes
            int removedId = a.id;
            st.remove(removedId);
            check(!st.notesFor(removedId, false).isEmpty(), "notes retained while undo may exist");
            st.pruneOrphanNotes(Set.of());
            check(st.notesFor(removedId, false).isEmpty(), "orphan notes pruned after undo cleared");
            check(!st.historyFor(removedId).isEmpty(), "history kept for monthly reporting");
        } finally {
            deleteTree(tmpDir);
        }
    }

    private static void testXlsxFormatAndSafety() throws Exception {
        Path tmpDir = Files.createTempDirectory("rr_test_xlsx");
        try {
            Path xlsx = tmpDir.resolve("out.xlsx");
            List<List<Object>> rows = List.of(List.of("Ali", "2027-03-15"));
            Xlsx.writeWorkbook(xlsx, List.of(new Xlsx.Sheet("Students", List.of("Name", "Visa Expiry"), rows, Set.of(1))));
            List<List<String>> readBack = Xlsx.readXlsx(xlsx);
            eq(readBack.size(), 2, "xlsx header + 1 data row");
            eq(readBack.get(1).get(0), "Ali", "xlsx cell 0");
            eq(Long.parseLong(readBack.get(1).get(1).trim()), LocalDate.of(2027, 3, 15).toEpochDay() + 25569, "xlsx Excel date serial");

            try (var zf = new java.util.zip.ZipFile(xlsx.toFile())) {
                var stylesEntry = zf.getEntry("xl/styles.xml");
                String stylesXml = new String(zf.getInputStream(stylesEntry).readAllBytes());
                check(stylesXml.contains("formatCode=\"dd/mm/yyyy\""), "xlsx date style uses dd/mm/yyyy");
            }

            // Invalid xlsx zip (missing xl/workbook.xml) should throw IOException, not NPE
            Path badZip = tmpDir.resolve("bad.xlsx");
            try (var zos = new java.util.zip.ZipOutputStream(Files.newOutputStream(badZip))) {
                zos.putNextEntry(new java.util.zip.ZipEntry("dummy.txt"));
                zos.write("hello".getBytes());
                zos.closeEntry();
            }
            boolean threwIo = false;
            try {
                Xlsx.readXlsx(badZip);
            } catch (IOException expected) {
                threwIo = true;
            }
            check(threwIo, "invalid xlsx throws IOException");

            eq(Util.safeCell("=CMD()"), "'=CMD()", "safeCell prefixes formula");
            eq(Util.safeCell("+60123"), "'+60123", "safeCell prefixes leading plus");
            eq(Util.safeCell("-12.5"), "-12.5", "safeCell keeps negative number");
            eq(Util.safeCell("@SUM(A1)"), "'@SUM(A1)", "safeCell prefixes at-sign");
            eq(Util.csvEscape("=1+1"), "'=1+1", "csvEscape uses safeCell");
        } finally {
            deleteTree(tmpDir);
        }
    }

    private static void testCompletionPhoneAndProgrammes() throws Exception {
        List<String> headers = List.of("STUDENT NAME", "STUDENT ID", "INTAKE ADMISSION", "EXPECTED DATE TO COMPLETE", "PROGRAMME TITLE", "HP NUMBER", "HOME COUNTRY PHONE");
        Map<String, Integer> map = Importer.detectColumns(headers);
        eq(map.get("expected_completion"), 3, "expected completion column detected");
        eq(map.get("phone"), 5, "local phone column detected");
        eq(map.get("phone2"), 6, "home country phone column detected");
        Student s = Importer.normalizeRow(List.of("Ali", "S1", "01/09/2024", "30/06/2028", "Diploma in Multimedia", "0123", "'+967 777"), map);
        eq(s.expectedCompletion, "2028-06-30", "completion date normalised");
        eq(s.phone2, "+967 777", "home country phone keeps its plus sign");
        eq(Importer.normalizeRow(List.of("Ali", "S1", "", "June 2028", "", "", ""), map).expectedCompletion, "June 2028", "completion text kept");
        Student back = Student.fromMap(s.toMap());
        eq(back.expectedCompletion + back.phone2, "2028-06-30+967 777", "new fields survive save and load");
        eq(s.copy().expectedCompletion + s.copy().phone2, "2028-06-30+967 777", "new fields survive undo copy");
        eq(Student.fromMap(new HashMap<>()).expectedCompletion, "", "older data files load without the new fields");
        Student old = back.copy();
        old.phone2 = ""; old.expectedCompletion = "";
        eq(Importer.changes(s, old).keySet().toString(), "[phone2, expected_completion]", "import sees new details as changes");

        List<List<String>> file = List.of(List.of("NO", "PROGRAMME TITLE", "LEVEL", "NOTE"), List.of("1", "Diploma in Animation", "Diploma", ""),
            List.of("2", "Master in  Computer Science", "Master", ""), List.of("3", "master in computer science", "Master", "ODL"), List.of("4", " ", "", ""));
        check(Importer.isProgrammeList(file), "programme file recognised");
        check(!Importer.isProgrammeList(List.of(headers, List.of("Ali"))), "student file is not a programme file");
        eq(Importer.programmeTitles(file).toString(), "[Diploma in Animation, Master in Computer Science]", "titles tidied, repeats dropped");
        eq(Importer.programmeTitles(List.of(List.of("A", "B"))), null, "file without the heading gives null");
        Path tmpDir = Files.createTempDirectory("rr_test_prog");
        try {
            Store st = new Store(tmpDir);
            eq(st.addProgrammes(Importer.programmeTitles(file)), 2, "two titles added");
            eq(st.addProgrammes(List.of("DIPLOMA IN ANIMATION", "Diploma in Multimedia")), 1, "existing title not added twice");
            check(st.save(), "programme list saved");
            eq(new Store(tmpDir).programmes().size(), 3, "programme list reloads");
        } finally { deleteTree(tmpDir); }
    }

    private static void testBackupButton() throws Exception {
        Path tmpDir = Files.createTempDirectory("rr_test_backup");
        try {
            System.setProperty("jpackage.app-path", tmpDir.resolve("my app").resolve("Students Tracker.exe").toString());
            Path chosen = tmpDir.resolve("my app").resolve("Backups"), daily = tmpDir.resolve("daily");
            Store st = new Store(tmpDir.resolve("data"));
            st.set("auto_backup_dir", daily.toString());
            st.set("auto_backup_keep", "1");
            Student s = new Student();
            s.name = "Zara"; s.phone2 = "+967 1";
            st.add(s);
            Path p = st.backupNow();
            eq(p.getParent(), chosen, "Back up saves in Backups inside the app folder");
            check(!st.get("last_backup_at", "").isEmpty(), "last backup time updated");
            Files.writeString(chosen.resolve("renewal_backup_before_restore_20261203_122909.json"), "{}");
            Files.createDirectories(daily);
            Files.copy(p, daily.resolve("renewal_auto_01122026.json"));
            Files.copy(p, daily.resolve("renewal_backup_20261201_100000.json"));
            Path auto = st.runAutoBackup(true, true);
            eq(auto.getParent(), daily, "daily backups stay in their own folder");
            check(Files.exists(p) && Files.exists(daily.resolve("renewal_backup_20261201_100000.json")) && !Files.exists(daily.resolve("renewal_auto_01122026.json")), "daily clean-up keeps Back up copies");
            List<Store.BackupInfo> list = st.listAutoBackups();
            eq(list.size(), 3, "Restore lists backups from both folders");
            eq(list.get(0).path(), p, "newest backup first");
            eq(list.get(0).count(), 1, "backup holds the student");
            st.remove(s.id);
            st.restoreFrom(p);
            eq(st.all().get(0).phone2, "+967 1", "Back up copy restores");
        } finally { System.clearProperty("jpackage.app-path"); deleteTree(tmpDir); }
    }

    private static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) return;
        try (var s = Files.walk(dir)) {
            for (Path p : s.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
        }
    }
}
