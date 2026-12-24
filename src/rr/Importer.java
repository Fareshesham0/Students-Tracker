package rr;

import java.util.*;

/** Matches spreadsheet columns to student details and works out what an import would change. */
public final class Importer {
    private Importer() {}

    public static final String[][] FIELD_CHOICES = {
        {"name", "Student name *"}, {"student_id", "Student ID"}, {"country", "Country"}, {"email", "Email"},
        {"personal_email", "Personal email"}, {"phone", "Phone / HP number (local)"}, {"phone2", "Phone number (home country)"}, {"visa_expiry", "Visa expiry date"}, {"passport_number", "Passport number"},
        {"passport_expiry", "Passport expiry date"}, {"study_status", "Student status"}, {"gender", "Gender"},
        {"intake_semester", "Intake semester"}, {"intake_admission", "Intake admission"}, {"expected_completion", "Expected date to complete"}, {"programme", "Programme title"}, {"mode", "Mode"},
        {"address1", "Address 1"}, {"address2", "Address 2"}, {"city", "City"}, {"state", "State"}, {"postcode", "Postcode"},
        {"home_address", "Home address (one line)"}, {"notes", "Notes"}, {"renewal_status", "Application status"}, {"online_payment", "Online payment"},
    };

    public static final String[] PROFILE_FIELDS = {"name", "student_id", "country", "email", "personal_email", "phone", "phone2", "visa_expiry", "passport_number", "passport_expiry", "study_status", "gender", "intake_semester", "intake_admission", "expected_completion", "programme", "mode", "address1", "address2", "city", "state", "postcode", "notes"};
    public static final Map<String, String> PROFILE_LABELS = new LinkedHashMap<>();
    static {
        String[][] l = {{"name", "Name"}, {"student_id", "Student ID"}, {"country", "Country"}, {"email", "Email"}, {"phone", "Phone"}, {"phone2", "Home country phone"}, {"expected_completion", "Expected date to complete"}, {"visa_expiry", "Visa expiry"},
            {"passport_number", "Passport number"}, {"passport_expiry", "Passport expiry"}, {"study_status", "Study status"}, {"home_address", "Home address"}, {"notes", "Notes"},
            {"personal_email", "Personal email"}, {"gender", "Gender"}, {"intake_semester", "Intake semester"}, {"intake_admission", "Intake admission"},
            {"programme", "Programme"}, {"mode", "Mode"}, {"address1", "Address 1"}, {"address2", "Address 2"}, {"city", "City"}, {"state", "State"}, {"postcode", "Postcode"}};
        for (String[] x : l) PROFILE_LABELS.put(x[0], x[1]);
    }

    private static final Map<String, Set<String>> HEADERS = new LinkedHashMap<>();
    static {
        h("name", "name student studentname fullname studentfullname");
        h("student_id", "studentid studentidnumber idnumber id studentnumber studentno matricnumber matricno");
        h("email", "email emailadd emailaddress studentemail unikl uniklemail");
        h("personal_email", "email1add email1 personalemail emailpersonal otheremail");
        h("gender", "gender sex");
        h("intake_semester", "intakesemester semester intake");
        h("intake_admission", "intakeadmission admission admissionintake");
        h("expected_completion", "expecteddatetocomplete expecteddateofcompletion expectedcompletion expectedcompletiondate expectedcompletedate expecteddatecomplete expectedgraduation expectedgraduationdate expectedenddate completiondate");
        h("programme", "programmetitle programme program programtitle course");
        h("mode", "mode modeofstudy");
        h("address1", "address01 address1 addressline1 addressline01");
        h("address2", "address02 address2 addressline2 addressline02");
        h("city", "city town");
        h("state", "state province");
        h("postcode", "postcode postalcode zip zipcode");
        h("phone2", "homecountryphone homecountryphonenumber homecountrynumber homephone phone2 phonenumber2 secondphone hpnumber2 hp2 internationalphone overseasphone");
        h("phone", "phone phonenumber phoneextension localphone localphonenumber telephone mobile contact extension ext hpnumber hp hpno handphone mobilenumber");
        h("visa_expiry", "visaexpiry visaexpiration visaend visaenddate visaexpirydate expirydate expirationdate");
        h("passport_number", "passportnumber passportno passportnum travel_document_number");
        h("notes", "notes note comments");
        h("study_status", "studentstatus studystatus studyphase educationstatus academicstatus enrollmentstatus programstatus");
        h("home_address", "homeaddress address residentialaddress studentaddress permanentaddress");
        h("country", "country nationality homecountry countryoforigin citizenship citizenshipsts nation countryname origin countrynationality nationalitycountry");
        h("passport_expiry", "passportexpiry passportexpirydate passportexpirydat passportexpiration passportexpirationdate passportvalidity passportvaliduntil passportvalidto");
        h("renewal_status", "renewalstatus renewalprogress progress applicationstatus");
        h("email_sent", "emailstatus emailsent emailsentstatus");
        h("email_sent_date", "emailsentdate");
        h("documents_received", "documentsreceived");
        h("passport_received", "passportreceived");
        h("application_submitted", "applicationsubmitted");
        h("renewal_complete", "renewalcomplete");
        h("passport_returned", "passportreturned passportgiventostudent");
        h("online_payment", "onlinepayment paidonline onlinepaid paymentonline onlinepay");
        h("archived", "archived isarchived");
        h("checklist_passport_received", "checklistpassportreceived passportdocumentreceived originalpassportreceived");
        h("photo_received", "visacopyreceived visacopy photoreceived photo photodocumentreceived");
        h("forms_received", "attendanceslipreceived attendanceslip formsreceived formreceived forms renewalformsreceived");
        h("other_documents_received", "otherdocumentsreceived otherrequireddocumentsreceived otherdocsreceived otherdocuments");
        h("custom_missing_documents", "missingdocuments custommissingdocuments additionalmissingdocuments");
        h("last_result_received", "lastresultreceived lastresult finalresultreceived");
    }

    private static void h(String field, String aliases) { HEADERS.put(field, new HashSet<>(Arrays.asList(aliases.split(" ")))); }

    private static final Set<String> BOOLEAN_FIELDS = Set.of("email_sent", "documents_received", "passport_received", "application_submitted", "renewal_complete", "passport_returned", "archived", "checklist_passport_received", "photo_received", "forms_received", "other_documents_received", "last_result_received", "online_payment");

    public static String cleanHeader(String v) { return Util.nz(v).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", ""); }

    /** Guesses which column holds which detail: field -> column index. */
    public static Map<String, Integer> detectColumns(List<String> headers) {
        Map<String, Integer> mapping = new LinkedHashMap<>();
        for (int i = 0; i < headers.size(); i++) {
            String key = cleanHeader(headers.get(i));
            for (Map.Entry<String, Set<String>> e : HEADERS.entrySet())
                if (e.getValue().contains(key)) { mapping.put(e.getKey(), i); break; }
        }
        return mapping;
    }

    /** The header row may not be the first row (exports often have a title line and a blank line first). Returns its index. */
    public static int findHeaderRow(List<List<String>> rows) {
        int best = 0, bestScore = -1;
        for (int i = 0; i < Math.min(rows.size(), 15); i++) {
            List<String> h = new ArrayList<>();
            for (String c : rows.get(i)) h.add(Util.nz(c).trim());
            Map<String, Integer> m = detectColumns(h);
            int score = m.size() + (m.containsKey("name") ? 3 : 0);
            if (score > bestScore) { bestScore = score; best = i; }
        }
        return best;
    }

    /** True for a file that lists programme titles, not students. */
    public static boolean isProgrammeList(List<List<String>> rows) {
        if (rows.isEmpty()) return false;
        Map<String, Integer> m = detectColumns(rows.get(findHeaderRow(rows)));
        return m.containsKey("programme") && !m.containsKey("name") && !m.containsKey("student_id") && !m.containsKey("email");
    }

    /** The different titles under the "Programme title" heading, in file order. Null when there is no such heading. */
    public static List<String> programmeTitles(List<List<String>> rows) {
        if (rows.isEmpty()) return null;
        int header = findHeaderRow(rows);
        Integer col = detectColumns(rows.get(header)).get("programme");
        if (col == null) return null;
        List<String> out = new ArrayList<>();
        for (List<String> r : rows.subList(header + 1, rows.size())) if (col < r.size()) out.add(r.get(col));
        return Util.distinctTitles(out);
    }

    public static String get(Student s, String f) {
        return switch (f) {
            case "name" -> s.name; case "student_id" -> s.studentId; case "country" -> s.country; case "email" -> s.email;
            case "phone" -> s.phone; case "phone2" -> s.phone2; case "expected_completion" -> s.expectedCompletion; case "visa_expiry" -> s.visaExpiry; case "passport_number" -> s.passportNumber;
            case "passport_expiry" -> s.passportExpiry; case "study_status" -> s.studyStatus; case "home_address" -> s.fullAddress();
            case "notes" -> s.notes; case "personal_email" -> s.personalEmail; case "gender" -> s.gender;
            case "intake_semester" -> s.intakeSemester; case "intake_admission" -> s.intakeAdmission; case "programme" -> s.programme;
            case "mode" -> s.mode; case "address1" -> s.address1; case "address2" -> s.address2; case "city" -> s.city;
            case "state" -> s.state; case "postcode" -> s.postcode; default -> "";
        };
    }

    public static void set(Student s, String f, String v) {
        switch (f) {
            case "name" -> s.name = v; case "student_id" -> s.studentId = v; case "country" -> s.country = v; case "email" -> s.email = v;
            case "phone" -> s.phone = v; case "phone2" -> s.phone2 = v; case "expected_completion" -> s.expectedCompletion = v; case "visa_expiry" -> s.visaExpiry = v; case "passport_number" -> s.passportNumber = v;
            case "passport_expiry" -> s.passportExpiry = v; case "study_status" -> s.studyStatus = v;
            case "home_address" -> { s.address1 = v; s.address2 = ""; s.city = ""; s.state = ""; s.postcode = ""; s.homeAddress = ""; }
            case "notes" -> s.notes = v; case "personal_email" -> s.personalEmail = v; case "gender" -> s.gender = v;
            case "intake_semester" -> s.intakeSemester = v; case "intake_admission" -> s.intakeAdmission = v; case "programme" -> s.programme = v;
            case "mode" -> s.mode = v; case "address1" -> s.address1 = v; case "address2" -> s.address2 = v; case "city" -> s.city = v;
            case "state" -> s.state = v; case "postcode" -> s.postcode = v; default -> { }
        }
    }

    private static boolean yes(String raw) { return Set.of("yes", "y", "true", "1", "sent", "complete", "completed").contains(raw.toLowerCase(Locale.ROOT)); }

    public static Student normalizeRow(List<String> values, Map<String, Integer> mapping) {
        Student s = new Student();
        s.studyStatus = "";
        s.renewalStatus = "";
        boolean hasSplitAddress = mapping.containsKey("address1") || mapping.containsKey("address2")
            || mapping.containsKey("city") || mapping.containsKey("state") || mapping.containsKey("postcode");
        for (Map.Entry<String, Integer> e : mapping.entrySet()) {
            String field = e.getKey();
            if (field.equals("home_address") && hasSplitAddress) continue;
            int idx = e.getValue();
            String raw = idx >= 0 && idx < values.size() && values.get(idx) != null ? values.get(idx).trim() : "";
            // Strip one leading formula-guard apostrophe added by CSV/Excel exports (e.g. '+60123456789)
            if (raw.length() >= 2 && raw.charAt(0) == '\'' && "=+-@".indexOf(raw.charAt(1)) >= 0) raw = raw.substring(1);
            if (field.endsWith("expiry") || field.equals("email_sent_date")) {
                String d = Util.parseDate(raw);   // real dates become yyyy-MM-dd; other text is kept as written
                switch (field) {
                    case "visa_expiry" -> s.visaExpiry = d; case "passport_expiry" -> s.passportExpiry = d;
                    default -> s.emailSentDate = d;
                }
            } else if (field.equals("study_status")) {
                s.studyStatus = Util.migrateStudyStatus(raw);
            } else if (BOOLEAN_FIELDS.contains(field)) {
                boolean b = yes(raw);
                switch (field) {
                    case "email_sent" -> s.emailSent = b; case "documents_received" -> s.documentsReceived = b;
                    case "passport_received" -> s.passportReceived = b; case "application_submitted" -> s.applicationSubmitted = b;
                    case "renewal_complete" -> s.renewalComplete = b; case "passport_returned" -> s.passportReturned = b;
                    case "archived" -> s.archived = b; case "checklist_passport_received" -> s.checklistPassportReceived = b;
                    case "photo_received" -> s.photoReceived = b; case "forms_received" -> s.formsReceived = b;
                    case "other_documents_received" -> s.otherDocumentsReceived = b; case "last_result_received" -> s.lastResultReceived = b;
                    case "online_payment" -> s.onlinePayment = b; default -> { }
                }
            } else if (field.equals("renewal_status")) {
                s.renewalStatus = switch (raw.toLowerCase(Locale.ROOT)) {
                    case "not yet", "not due", "not due yet" -> "Not yet";
                    case "waiting for documents", "waiting for docs" -> "Not yet";
                    case "collected", "documents collected" -> "Collected";
                    case "submitted to emgs", "submitted" -> "Submitted to EMGS";
                    case "emgs request passport", "emgs requested passport", "request passport" -> "EMGS request passport";
                    case "emgs issue", "emgs issued", "emgs issued visa", "on hold (emgs issue)", "on hold" -> "On hold (EMGS issue)";
                    case "done", "renewal complete", "complete" -> "Done";
                    default -> "";
                };
            } else if (field.equals("intake_admission") || field.equals("intake_semester")) {
                // Excel stores dates as serial numbers (45931 = 1 Jul 2026): show them as a date, keep other text as written
                String shown = Util.excelDateText(raw);
                if (field.equals("intake_admission")) s.intakeAdmission = shown; else s.intakeSemester = shown;
            } else if (field.equals("expected_completion")) {
                s.expectedCompletion = Util.parseDate(raw);   // real dates become yyyy-MM-dd; text such as "June 2027" is kept
            } else if (field.equals("gender")) {
                String g = raw.toLowerCase(Locale.ROOT);
                s.gender = g.startsWith("f") ? "Female" : g.startsWith("m") ? "Male" : "";
            } else if (field.equals("custom_missing_documents")) s.customMissingDocuments = raw;
            else set(s, field, raw);
        }
        if (!s.renewalStatus.isEmpty()) s.applyStatusFlags(s.renewalStatus);
        else s.renewalStatus = s.renewalComplete ? "Done" : s.applicationSubmitted ? "Submitted to EMGS" : s.documentsReceived && s.passportReceived ? "Collected" : "Not yet";
        return s;
    }

    /** The saved student with the same Student ID, if the row has one. */
    static Student sameStudentId(Student st, List<Student> records) {
        String sid = Util.norm(st.studentId);
        if (sid.isEmpty()) return null;
        for (Student r : records) if (Util.norm(r.studentId).equals(sid)) return r;
        return null;
    }

    public static String identity(String name, String visa, String passport) {
        return Util.norm(name) + "|" + Util.parseDate(visa) + "|" + Util.norm(passport).replace(" ", "");
    }

    public static Student findExisting(Student st, List<Student> records) {
        String sid = Util.norm(st.studentId);
        if (!sid.isEmpty()) for (Student r : records) if (Util.norm(r.studentId).equals(sid)) return r;
        String name = Util.norm(st.name);
        if (name.isEmpty()) return null;
        List<Student> sameName = new ArrayList<>();
        for (Student r : records) if (Util.norm(r.name).equals(name)) sameName.add(r);
        String passport = Util.norm(st.passportNumber).replace(" ", "");
        if (!passport.isEmpty()) {
            List<Student> hits = new ArrayList<>();
            for (Student r : sameName) if (Util.norm(r.passportNumber).replace(" ", "").equals(passport)) hits.add(r);
            if (hits.size() == 1) return hits.get(0);
        }
        if (sameName.size() == 1) {
            Student o = sameName.get(0);
            String op = Util.norm(o.passportNumber).replace(" ", ""), oid = Util.norm(o.studentId);
            if ((passport.isEmpty() || op.isEmpty() || passport.equals(op)) && (sid.isEmpty() || oid.isEmpty() || sid.equals(oid))) return o;
        }
        return null;
    }

    /** field -> {old, new} for details the file has a different value for. */
    public static Map<String, String[]> changes(Student st, Student record) {
        Map<String, String[]> out = new LinkedHashMap<>();
        for (String f : PROFILE_FIELDS) {
            String n = Util.nz(get(st, f)).trim(), o = Util.nz(get(record, f)).trim();
            if (!n.isEmpty() && !n.equals(o)) out.put(f, new String[]{o, n});
        }
        return out;
    }

    public static final class Item {
        public Student student;
        public String status;
        public List<String> missing = new ArrayList<>(), invalid = new ArrayList<>();
        public Student match;
        public Map<String, String[]> changes = new LinkedHashMap<>();
        /** The file moves this student's visa expiry to a later date, so importing starts their next renewal. */
        public boolean nextRenewal;
    }

    /** True when the import gives a still-studying student a later visa expiry than the one saved. */
    static boolean startsNextRenewal(Student record, Map<String, String[]> changes) {
        String[] v = changes.get("visa_expiry");
        if (v == null || Util.finished(record)) return false;
        java.time.LocalDate oldD = Util.asDate(v[0]), newD = Util.asDate(v[1]);
        return oldD != null && newD != null && newD.isAfter(oldD);
    }

    public static List<Item> preview(List<List<String>> rows, Map<String, Integer> mapping, boolean updateExisting, List<Student> records) {
        if (rows.size() < 2) throw new IllegalArgumentException("I couldn't find a table with a header row and student data.");
        List<Student> mapped = new ArrayList<>();
        for (List<String> row : rows.subList(1, rows.size())) {
            Student s = normalizeRow(row, mapping);
            if (!s.name.isEmpty() || !s.email.isEmpty()) mapped.add(s);
        }
        if (mapped.isEmpty()) throw new IllegalArgumentException("No student rows found. Include a Name or Student column and a Visa Expiry column.");
        Set<String> known = new HashSet<>();
        Set<String> knownStudentIds = new HashSet<>();
        for (Student r : records) {
            known.add(identity(r.name, r.visaExpiry, r.passportNumber));
            String sid = Util.norm(r.studentId);
            if (!sid.isEmpty()) knownStudentIds.add(sid);
        }
        List<Item> out = new ArrayList<>();
        Set<Integer> matchedRecordIds = new HashSet<>();
        for (Student st : mapped) {
            Item it = new Item();
            it.student = st;
            if (st.name.isEmpty()) it.missing.add("Name");
            if (!st.visaExpiry.isEmpty() && Util.asDate(st.visaExpiry) == null) it.invalid.add("Visa expiry (" + st.visaExpiry + ")");
            if (!st.passportExpiry.isEmpty() && Util.asDate(st.passportExpiry) == null) it.invalid.add("Passport expiry (" + st.passportExpiry + ")");
            Student match = updateExisting && !st.name.isEmpty() ? findExisting(st, records) : null;
            Student sameId = sameStudentId(st, records);
            if (!it.invalid.isEmpty()) it.status = "Invalid date";
            else if (match != null) {
                it.match = match;
                if (!matchedRecordIds.add(match.id)) {
                    it.status = "Duplicate";
                } else {
                    it.changes = changes(st, match);
                    it.status = it.changes.isEmpty() ? "Duplicate" : "Update";
                    it.nextRenewal = it.status.equals("Update") && startsNextRenewal(match, it.changes);
                }
            } else if (sameId != null) {
                it.match = sameId;   // never add a second copy of a student whose ID is already in the list
                it.status = "Duplicate";
            } else {
                String id = identity(st.name, st.visaExpiry, st.passportNumber);
                String sid = Util.norm(st.studentId);
                boolean dup = known.contains(id) || (!sid.isEmpty() && knownStudentIds.contains(sid));
                if (!dup) {
                    known.add(id);
                    if (!sid.isEmpty()) knownStudentIds.add(sid);
                }
                it.status = dup ? "Duplicate" : (!it.missing.isEmpty() ? "Incomplete" : "New");
            }
            out.add(it);
        }
        return out;
    }

    public record Result(int added, int updated, int skipped, int renewalsStarted) {}

    /** Saves the chosen rows. The undo list is filled so the whole import can be undone. */
    public static Result apply(Store store, List<Item> preview, boolean includeIncomplete, List<Store.UndoItem> undo) {
        Set<String> known = new HashSet<>();
        Set<String> knownStudentIds = new HashSet<>();
        for (Student r : store.all()) {
            known.add(identity(r.name, r.visaExpiry, r.passportNumber));
            String sid = Util.norm(r.studentId);
            if (!sid.isEmpty()) knownStudentIds.add(sid);
        }
        int added = 0, skipped = 0, updated = 0, renewed = 0;
        for (Item it : preview) {
            boolean take = it.status.equals("New") || (includeIncomplete && it.status.equals("Incomplete") && !it.student.name.isEmpty());
            if (!take) continue;
            String id = identity(it.student.name, it.student.visaExpiry, it.student.passportNumber);
            String sid = Util.norm(it.student.studentId);
            if (known.contains(id) || (!sid.isEmpty() && knownStudentIds.contains(sid))) { skipped++; continue; }
            Student s = store.add(it.student);
            store.record(s, "Record imported", "", "Imported from file");
            undo.add(new Store.UndoItem(s.id, null));
            known.add(id);
            if (!sid.isEmpty()) knownStudentIds.add(sid);
            added++;
        }
        for (Item it : preview) {
            if (!it.status.equals("Update")) continue;
            Student rec = store.find(it.match.id);
            if (rec == null) continue;
            Student before = rec.copy();
            boolean renew = startsNextRenewal(rec, it.changes);
            for (Map.Entry<String, String[]> c : it.changes.entrySet()) {
                if (renew && c.getKey().equals("visa_expiry")) continue;   // handled below together with the reset
                set(rec, c.getKey(), c.getValue()[1]);
                store.record(rec, PROFILE_LABELS.get(c.getKey()), c.getValue()[0], c.getValue()[1]);
            }
            if (renew) { Dialogs.startNextRenewal(store, rec, it.changes.get("visa_expiry")[1], new ArrayList<>()); renewed++; }
            undo.add(new Store.UndoItem(rec.id, before));
            updated++;
        }
        store.save();
        return new Result(added, updated, skipped, renewed);
    }
}
