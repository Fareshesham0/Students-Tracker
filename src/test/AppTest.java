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

    private static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) return;
        try (var s = Files.walk(dir)) {
            for (Path p : s.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
        }
    }
}
