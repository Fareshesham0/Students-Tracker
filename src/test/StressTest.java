package test;

import rr.*;
import java.io.IOException;
import java.net.URI;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;

/** Stress and edge-case test suite for Student Renewal Reminders (uses isolated temp dirs only). */
public final class StressTest {
    private static int checks = 0;
    private static final List<String> findings = new ArrayList<>();

    private static void check(boolean cond, String msg) {
        if (!cond) findings.add("FAIL: " + msg);
        checks++;
    }

    public static void main(String[] args) throws Exception {
        long t0 = System.currentTimeMillis();
        testLargeDatasetAndPdf();
        testXlsxAndCsvStress();
        testImporterEdgeCases();
        testMailUriStress();
        testConcurrentStoreAndBackup();
        testDateAndFuzzEdgeCases();
        long elapsed = System.currentTimeMillis() - t0;

        System.out.println("Checks run: " + checks + " in " + elapsed + " ms");
        if (findings.isEmpty()) {
            System.out.println("ALL STRESS CHECKS PASSED");
        } else {
            System.out.println("FINDINGS (" + findings.size() + "):");
            for (String f : findings) System.out.println(" - " + f);
            System.exit(1);
        }
    }

    private static void testLargeDatasetAndPdf() throws Exception {
        Path dir = Files.createTempDirectory("rr_stress_large");
        try {
            Store st = new Store(dir);
            String[] countries = {"Indonesia", "indonesia ", "Yemen", "Egypt", "Nigeria", "Bangladesh", "Pakistan", ""};
            String[] statuses = Util.RENEWAL_STATUSES;
            String[] study = Util.STUDY_STATUSES;
            LocalDate base = LocalDate.of(2026, 12, 14);

            long tAdd = System.currentTimeMillis();
            for (int i = 0; i < 2500; i++) {
                Student s = new Student();
                s.name = "Student " + i + " Bin Ahmad";
                s.studentId = "UNIKL-" + (10000 + i);
                s.country = countries[i % countries.length];
                s.email = "s" + i + "@s.unikl.edu.my";
                s.personalEmail = "p" + i + "@gmail.com";
                s.phone = "+6012" + String.format("%07d", i);
                s.visaExpiry = (i % 15 == 0) ? "Pending EMGS" : base.plusDays((i % 400) - 30).toString();
                s.passportExpiry = base.plusDays((i % 700) - 20).toString();
                s.passportNumber = "A" + (1000000 + i);
                s.studyStatus = study[i % study.length];
                s.applyStatusFlags(statuses[i % statuses.length]);
                s.address1 = "Block " + (i % 20);
                s.city = "Kuala Lumpur";
                s.state = "WP";
                s.postcode = "50250";
                st.add(s);
                st.addNote(s.id, (i % 10 == 0 ? "[!] Urgent: " : "") + "Follow up call #" + i);
                st.record(s, "Country", "", s.country);
            }
            long addMs = System.currentTimeMillis() - tAdd;

            long tSave = System.currentTimeMillis();
            boolean saved = st.save();
            long saveMs = System.currentTimeMillis() - tSave;
            check(saved, "2500-student store save succeeds");

            long tLoad = System.currentTimeMillis();
            Store reloaded = new Store(dir);
            long loadMs = System.currentTimeMillis() - tLoad;
            check(reloaded.loadWarning.isEmpty(), "2500-student store reload has no warning: " + reloaded.loadWarning);
            check(reloaded.all().size() == 2500, "2500-student store reload count matches");

            long tSearch = System.currentTimeMillis();
            Set<Integer> hits = reloaded.matchingNoteAndHistoryIds("urgent");
            long searchMs = System.currentTimeMillis() - tSearch;
            check(hits.size() == 250, "note/history search finds 250 urgent hits (got " + hits.size() + ")");

            long tPdf = System.currentTimeMillis();
            Path pdf = dir.resolve("dashboard_2500.pdf");
            PdfExport.export(reloaded, pdf);
            long pdfMs = System.currentTimeMillis() - tPdf;
            check(Files.exists(pdf) && Files.size(pdf) > 10_000, "2500-student PDF generated");

            System.out.printf("Large dataset (2500 students): add=%dms save=%dms load=%dms search=%dms pdf=%dms (%.1f KB)%n",
                addMs, saveMs, loadMs, searchMs, pdfMs, Files.size(pdf) / 1024.0);
        } finally {
            deleteTree(dir);
        }
    }

    private static void testXlsxAndCsvStress() throws Exception {
        Path dir = Files.createTempDirectory("rr_stress_xlsx");
        try {
            List<String> headers = List.of("Name", "ID", "Visa Expiry", "Notes", "Email");
            List<List<Object>> rows = new ArrayList<>();
            for (int i = 0; i < 2000; i++) {
                String tricky = "Line1 & <tag> \"quoted\"\nLine2 \u0000\u0007 emoji: \u2705";
                rows.add(List.of("Name & Co <" + i + ">", "ID-" + i, "2027-05-" + String.format("%02d", (i % 28) + 1), tricky, "u" + i + "@test.com"));
            }
            Path xlsx = dir.resolve("stress_2000.xlsx");
            long tWrite = System.currentTimeMillis();
            Xlsx.writeWorkbook(xlsx, List.of(new Xlsx.Sheet("Students:2026/27*", headers, rows, Set.of(2))));
            long writeMs = System.currentTimeMillis() - tWrite;

            long tRead = System.currentTimeMillis();
            List<List<String>> back = Xlsx.readXlsx(xlsx);
            long readMs = System.currentTimeMillis() - tRead;
            check(back.size() == 2001, "XLSX 2000-row round-trip row count (got " + back.size() + ")");
            check(back.get(1).get(0).equals("Name & Co <0>"), "XLSX XML special chars preserved");
            check(back.get(1).get(3).contains("Line1 & <tag> \"quoted\""), "XLSX notes special chars preserved & control chars stripped");

            // CSV stress: quoted commas, escaped quotes, CRLF, BOM
            String csv = "\uFEFFName,Notes\r\n\"Ali, \"\"Jr\"\"\",\"Line1\nLine2\"\r\nSara,Normal\r\n";
            List<List<String>> parsed = Util.parseCsv(csv);
            check(parsed.size() == 3, "CSV parses 3 rows");
            check(parsed.get(1).get(0).equals("Ali, \"Jr\""), "CSV unescapes quotes and commas");
            check(parsed.get(1).get(1).equals("Line1\nLine2"), "CSV preserves embedded newline");

            System.out.printf("XLSX 2000 rows: write=%dms read=%dms (%.1f KB)%n", writeMs, readMs, Files.size(xlsx) / 1024.0);
        } finally {
            deleteTree(dir);
        }
    }

    private static void testImporterEdgeCases() {
        Student existing = new Student();
        existing.id = 1;
        existing.name = "Farah";
        existing.studentId = " S999 ";
        existing.visaExpiry = "2027-01-10";
        existing.studyStatus = "In Study";

        List<String> headers = List.of("STUDENT NAME", "STUDENT ID", "Visa Expiry Date", "HOME ADDRESS");
        Map<String, Integer> map = Importer.detectColumns(headers);

        // Case/whitespace Student ID duplicate + ragged short row + empty row
        List<List<String>> rows = List.of(
            headers,
            List.of("Farah", "s999", "2027-06-15", "123 Jalan Ampang"),
            List.of("New Student", "S1000"), // ragged row (missing later columns)
            List.of("New Student", " s1000 ", "15/03/27", "Addr"), // duplicate Student ID in same batch
            List.of("", "", "", "") // blank row
        );
        List<Importer.Item> preview = Importer.preview(rows, map, true, List.of(existing));
        check(preview.size() == 3, "Blank row skipped, 3 rows previewed (got " + preview.size() + ")");
        check("Update".equals(preview.get(0).status) && preview.get(0).nextRenewal, "Later visa date triggers nextRenewal");
        check("New".equals(preview.get(1).status), "Ragged row with name is New");
        check("Duplicate".equals(preview.get(2).status), "Same-batch Student ID with spaces/case is Duplicate");
    }

    private static void testMailUriStress() {
        List<Student> list = new ArrayList<>();
        for (int i = 0; i < 300; i++) {
            Student s = new Student();
            s.name = "Student #" + i + " & Friends";
            s.email = "student+" + i + "@unikl.edu.my";
            s.visaExpiry = "2027-04-01";
            list.add(s);
        }
        Mail.Template t = Mail.defaults().get(0);
        List<String> bcc = Mail.sharedDrafts(list, "bcc", List.of("admin+visa@unikl.edu.my"), t, 3);
        check(bcc.size() > 1, "300 recipients split into multiple mailto chunks (" + bcc.size() + ")");
        for (String u : bcc) {
            check(u.length() <= 1900, "mailto URI stays within safe length (" + u.length() + ")");
            try {
                URI.create(u);
                checks++;
            } catch (Exception e) {
                findings.add("FAIL: invalid mailto URI generated: " + e.getMessage());
            }
        }
    }

    private static void testConcurrentStoreAndBackup() throws Exception {
        Path dir = Files.createTempDirectory("rr_stress_conc");
        try {
            Store st = new Store(dir);
            ExecutorService pool = Executors.newFixedThreadPool(6);
            List<Future<?>> futures = new ArrayList<>();
            for (int w = 0; w < 6; w++) {
                final int worker = w;
                futures.add(pool.submit(() -> {
                    for (int i = 0; i < 50; i++) {
                        Student s = new Student();
                        s.name = "W" + worker + "_" + i;
                        s.studentId = "W" + worker + "-" + i;
                        st.add(s);
                        st.addNote(s.id, "note " + i);
                        st.record(s, "Status", "Not yet", "Waiting");
                        st.matchingNoteAndHistoryIds("note");
                        if (i % 10 == 0) st.save();
                        if (i % 25 == 0) st.runAutoBackup(true, true);
                    }
                }));
            }
            for (Future<?> f : futures) f.get(30, TimeUnit.SECONDS);
            pool.shutdown();
            check(st.save(), "final save after concurrent stress succeeds");
            Store checkReload = new Store(dir);
            check(checkReload.all().size() == 300, "all 300 concurrent students persisted cleanly (got " + checkReload.all().size() + ")");
            check(checkReload.loadWarning.isEmpty(), "no loadWarning after concurrent writes");
        } finally {
            deleteTree(dir);
        }
    }

    private static void testDateAndFuzzEdgeCases() {
        check("2024-02-29".equals(Util.parseDate("29/02/2024")), "leap year valid");
        check("29/02/2025".equals(Util.parseDate("29/02/2025")), "non-leap Feb 29 rejected as date, kept as text");
        check("2026-12-11".equals(Util.parseDate("2026-12-11T08:30:00Z")), "ISO timestamp stripped to date");
        check("0".equals(Util.parseDate("0")), "serial 0 not treated as 1899 date");
        check("80000".equals(Util.parseDate("80000")), "serial 80000 out of range kept as text");
        check("".equals(Util.parseDate("   ")), "blank date becomes empty");
    }

    private static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) return;
        try (var s = Files.walk(dir)) {
            for (Path p : s.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
        }
    }
}
