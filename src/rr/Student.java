package rr;

import java.util.*;

/** One student record. Dates are stored as yyyy-MM-dd text, like the earlier versions of the app. */
public final class Student {
    public int id;
    public String name = "", studentId = "", country = "", email = "", phone = "", homeAddress = "";
    public String visaExpiry = "", passportNumber = "", passportExpiry = "", notes = "";
    public String studyStatus = "In Study", renewalStatus = "Not yet";
    /** Added in the newer file layout. Email = UniKL (student) email; personalEmail = the other one. */
    public String gender = "", intakeSemester = "", intakeAdmission = "", programme = "", mode = "", personalEmail = "";
    /** Second phone (home country); "phone" is the local one. Expected completion is yyyy-MM-dd, or any text. */
    public String phone2 = "", expectedCompletion = "";
    public String address1 = "", address2 = "", city = "", state = "", postcode = "";

    /** The address as one line, built from the parts (falls back to the old single-line address). */
    public String fullAddress() {
        List<String> p = new ArrayList<>();
        for (String x : new String[]{address1, address2, city, postcode, state}) if (x != null && !x.isBlank()) p.add(x.trim());
        return p.isEmpty() ? homeAddress : String.join(", ", p);
    }
    public String emailSentDate = "", customMissingDocuments = "";
    public boolean emailSent, documentsReceived, passportReceived, applicationSubmitted, renewalComplete;
    public boolean passportReturned, archived, onlinePayment;
    public boolean checklistPassportReceived, photoReceived /* visa copy */, formsReceived /* attendance slip */;
    public boolean otherDocumentsReceived, lastResultReceived;

    public Student copy() {
        Student s = new Student();
        s.id = id; s.name = name; s.studentId = studentId; s.country = country; s.email = email; s.phone = phone;
        s.homeAddress = homeAddress; s.visaExpiry = visaExpiry; s.passportNumber = passportNumber;
        s.passportExpiry = passportExpiry; s.notes = notes; s.studyStatus = studyStatus; s.renewalStatus = renewalStatus;
        s.emailSentDate = emailSentDate; s.customMissingDocuments = customMissingDocuments;
        s.emailSent = emailSent; s.documentsReceived = documentsReceived; s.passportReceived = passportReceived;
        s.applicationSubmitted = applicationSubmitted; s.renewalComplete = renewalComplete;
        s.passportReturned = passportReturned; s.archived = archived; s.onlinePayment = onlinePayment;
        s.checklistPassportReceived = checklistPassportReceived; s.photoReceived = photoReceived;
        s.formsReceived = formsReceived; s.otherDocumentsReceived = otherDocumentsReceived;
        s.lastResultReceived = lastResultReceived;
        s.gender = gender; s.intakeSemester = intakeSemester; s.intakeAdmission = intakeAdmission; s.programme = programme;
        s.mode = mode; s.personalEmail = personalEmail; s.address1 = address1; s.address2 = address2; s.city = city;
        s.state = state; s.postcode = postcode; s.phone2 = phone2; s.expectedCompletion = expectedCompletion;
        return s;
    }

    /** Make the four progress flags agree with the renewal status. */
    public void applyStatusFlags(String status) {
        renewalStatus = status;
        switch (status) {
            case "Collected" -> setFlags(true, true, false, false);
            case "Submitted to EMGS", "EMGS request passport", "On hold (EMGS issue)", "EMGS issue" -> setFlags(true, true, true, false);
            case "Done" -> setFlags(true, true, true, true);
            default -> setFlags(false, false, false, false);
        }
    }

    private void setFlags(boolean d, boolean p, boolean a, boolean c) {
        documentsReceived = d; passportReceived = p; applicationSubmitted = a; renewalComplete = c;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id); m.put("name", name); m.put("student_id", studentId); m.put("country", country);
        m.put("email", email); m.put("phone", phone); m.put("home_address", homeAddress);
        m.put("visa_expiry", visaExpiry); m.put("passport_number", passportNumber); m.put("passport_expiry", passportExpiry);
        m.put("notes", notes); m.put("study_status", studyStatus); m.put("renewal_status", renewalStatus);
        m.put("email_sent", emailSent); m.put("email_sent_date", emailSentDate);
        m.put("documents_received", documentsReceived); m.put("passport_received", passportReceived);
        m.put("application_submitted", applicationSubmitted); m.put("renewal_complete", renewalComplete);
        m.put("passport_returned", passportReturned); m.put("archived", archived); m.put("online_payment", onlinePayment);
        m.put("checklist_passport_received", checklistPassportReceived); m.put("visa_copy_received", photoReceived);
        m.put("attendance_slip_received", formsReceived); m.put("other_documents_received", otherDocumentsReceived);
        m.put("last_result_received", lastResultReceived); m.put("custom_missing_documents", customMissingDocuments);
        m.put("gender", gender); m.put("intake_semester", intakeSemester); m.put("intake_admission", intakeAdmission);
        m.put("programme", programme); m.put("mode", mode); m.put("personal_email", personalEmail);
        m.put("address1", address1); m.put("address2", address2); m.put("city", city); m.put("state", state); m.put("postcode", postcode);
        m.put("phone2", phone2); m.put("expected_completion", expectedCompletion);
        return m;
    }

    public static Student fromMap(Map<String, Object> m) {
        Student s = new Student();
        s.id = (int) Long.parseLong(Json.str(m.getOrDefault("id", "0")));
        s.name = Json.str(m.get("name")); s.studentId = Json.str(m.get("student_id")); s.country = Json.str(m.get("country"));
        s.email = Json.str(m.get("email")); s.phone = Json.str(m.get("phone")); s.homeAddress = Json.str(m.get("home_address"));
        s.visaExpiry = Json.str(m.get("visa_expiry")); s.passportNumber = Json.str(m.get("passport_number"));
        s.passportExpiry = Json.str(m.get("passport_expiry")); s.notes = Json.str(m.get("notes"));
        s.studyStatus = Json.str(m.get("study_status")); s.renewalStatus = Json.str(m.get("renewal_status"));
        if (s.renewalStatus.isEmpty() || "Waiting for documents".equals(s.renewalStatus)) s.renewalStatus = "Not yet";
        else if ("EMGS issue".equals(s.renewalStatus)) s.renewalStatus = "On hold (EMGS issue)";
        s.emailSentDate = Json.str(m.get("email_sent_date"));
        s.emailSent = bool(m.get("email_sent")); s.documentsReceived = bool(m.get("documents_received"));
        s.passportReceived = bool(m.get("passport_received")); s.applicationSubmitted = bool(m.get("application_submitted"));
        s.renewalComplete = bool(m.get("renewal_complete")); s.passportReturned = bool(m.get("passport_returned"));
        s.archived = bool(m.get("archived")); s.onlinePayment = bool(m.get("online_payment")); s.checklistPassportReceived = bool(m.get("checklist_passport_received"));
        s.photoReceived = bool(m.get("visa_copy_received")); s.formsReceived = bool(m.get("attendance_slip_received"));
        s.otherDocumentsReceived = bool(m.get("other_documents_received")); s.lastResultReceived = bool(m.get("last_result_received"));
        s.customMissingDocuments = Json.str(m.get("custom_missing_documents"));
        s.gender = Json.str(m.get("gender")); s.intakeSemester = Json.str(m.get("intake_semester"));
        s.intakeAdmission = Json.str(m.get("intake_admission")); s.programme = Json.str(m.get("programme"));
        s.mode = Json.str(m.get("mode")); s.personalEmail = Json.str(m.get("personal_email"));
        s.address1 = Json.str(m.get("address1")); s.address2 = Json.str(m.get("address2")); s.city = Json.str(m.get("city"));
        s.state = Json.str(m.get("state")); s.postcode = Json.str(m.get("postcode"));
        s.phone2 = Json.str(m.get("phone2")); s.expectedCompletion = Json.str(m.get("expected_completion"));
        // older saves: one address line goes into "Address 1"; old study status names become the new ones
        if (s.address1.isEmpty() && s.address2.isEmpty() && s.city.isEmpty() && s.state.isEmpty() && s.postcode.isEmpty()) s.address1 = s.homeAddress;
        s.homeAddress = "";
        s.intakeAdmission = Util.excelDateText(s.intakeAdmission);   // earlier imports saved Excel's date number (45931)
        s.intakeSemester = Util.excelDateText(s.intakeSemester);
        s.studyStatus = Util.migrateStudyStatus(s.studyStatus);
        return s;
    }

    private static boolean bool(Object o) { return o instanceof Boolean b ? b : "1".equals(Json.str(o)) || "true".equalsIgnoreCase(Json.str(o)); }
}
