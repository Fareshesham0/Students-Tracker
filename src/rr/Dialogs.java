package rr;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.*;
import java.time.LocalDate;
import java.util.*;
import java.util.List;
import static rr.Theme.*;

/** Dialogs about one student or a few students: the edit form, details, notes, bulk actions, email drafts, templates. */
public final class Dialogs extends DataDialogs {
    private Dialogs() {}

    private static String yn(boolean b) { return b ? "Yes" : "No"; }

    private static JTable simpleTable(String[] cols, int[] widths) {
        DefaultTableModel m = new DefaultTableModel(cols, 0) { public boolean isCellEditable(int r, int c) { return false; } };
        JTable t = new JTable(m);
        Ui.table(t);
        for (int i = 0; i < widths.length; i++) t.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        return t;
    }

    private static void addRows(JTable t, List<String[]> rows) { DefaultTableModel m = (DefaultTableModel) t.getModel(); for (String[] r : rows) m.addRow(r); }

    // ------------------------------------------------------------ add / edit student
    public static void studentForm(App app, Student rec) {
        Store st = app.store;
        JDialog d = Ui.dialog(app.frame, rec != null ? "Edit student" : "Add student", 640, 740);
        Student s = rec != null ? rec : new Student();
        Ui.Form f = new Ui.Form();
        JTextField name = Ui.field(s.name, 30), sid = Ui.field(s.studentId, 30), email = Ui.field(s.email, 30), phone = Ui.field(s.phone, 30), phone2 = Ui.field(s.phone2, 30), pemail = Ui.field(s.personalEmail, 30),
            a1 = Ui.field(s.address1, 30), a2 = Ui.field(s.address2, 30), cityF = Ui.field(s.city, 30), stateF = Ui.field(s.state, 30), postF = Ui.field(s.postcode, 30),
            semF = Ui.field(s.intakeSemester, 30), admF = Ui.field(s.intakeAdmission, 30), expF = Ui.field(Util.dmy(s.expectedCompletion), 30);
        JComboBox<String> progBox = new Ui.WideCombo(app.programmeChoices().toArray(new String[0]));
        progBox.setEditable(true);   // choose from the list, or write one that isn't in it
        progBox.setSelectedItem(s.programme);
        progBox.setPreferredSize(new Dimension(Theme.px(200), semF.getPreferredSize().height));
        progBox.setMinimumSize(progBox.getPreferredSize());
        if (progBox.getEditor().getEditorComponent() instanceof JTextField tf) tf.setCaretPosition(0);   // show the start of a long title
        JPanel progRow = new JPanel(new BorderLayout(6, 0));
        progRow.setOpaque(false);
        progRow.add(progBox, BorderLayout.CENTER);
        progRow.add(Ui.button("Edit list…", () -> {
            Object typed = progBox.getEditor().getItem();
            programmes(app, d);
            progBox.setModel(new DefaultComboBoxModel<>(app.programmeChoices().toArray(new String[0])));
            progBox.setSelectedItem(typed);
        }), BorderLayout.EAST);
        JComboBox<String> gender = Ui.combo(Util.GENDERS, false);
        gender.setSelectedItem(s.gender);
        JComboBox<String> modeBox = Ui.combo(Util.MODES, true);
        modeBox.setSelectedItem(s.mode);
        JTextField visa = Ui.field(s.visaExpiry, 30), pass = Ui.field(s.passportNumber, 30), pexp = Ui.field(s.passportExpiry, 30), notes = Ui.field(s.notes, 30), custom = Ui.field(s.customMissingDocuments, 30);
        JComboBox<String> country = Ui.combo(app.knownCountries().toArray(new String[0]), true);
        country.setSelectedItem(s.country);
        JComboBox<String> study = Ui.combo(Util.STUDY_STATUSES, false);
        study.setSelectedItem(s.studyStatus.isEmpty() ? Util.STUDY_STATUSES[0] : s.studyStatus);
        JComboBox<String> renewal = Ui.combo(Util.RENEWAL_STATUSES, false);
        renewal.setSelectedItem(Arrays.asList(Util.RENEWAL_STATUSES).contains(s.renewalStatus) ? s.renewalStatus : Util.RENEWAL_STATUSES[0]);
        f.add("Student name *", name); f.add("Student ID", sid); f.add("Country (citizenship)", country); f.add("Gender", gender);
        f.add("Student status", study); f.add("Intake semester", semF); f.add("Intake admission", admF); f.add("Expected date to complete", expF); f.add("Programme title", progRow); f.add("Mode (write anything)", modeBox);
        f.add(app.store.uniEmailLabel() + " (student email)", email); f.add("Personal email", pemail); f.add("HP number / phone (local)", phone); f.add("Phone number (home country)", phone2);
        f.add("Address 1", a1); f.add("Address 2", a2); f.add("City", cityF); f.add("State", stateF); f.add("Postcode", postF);
        f.add("Visa expiry (date or any text)", visa);
        f.add("Passport number", pass); f.add("Passport expiry (date or any text)", pexp); f.add("Notes", notes); f.add("Other missing documents (comma separated)", custom);
        f.add("Renewal status", renewal);
        JLabel docsHead = Ui.label("Document checklist (tick each item when received)", Font.BOLD, 12f, TEXT);
        JCheckBox cPass = Ui.check("Passport received", s.checklistPassportReceived), cVisa = Ui.check("Visa copy received", s.photoReceived), cSlip = Ui.check("Attendance slip received", s.formsReceived),
            cResult = Ui.check("Last result received", s.lastResultReceived), cOther = Ui.check("Other required documents", s.otherDocumentsReceived), cReturned = Ui.check("Passport returned to student", s.passportReturned),
            cOnline = Ui.check("Online payment made", s.onlinePayment);
        JPanel checks = Ui.panel(new GridLayout(3, 2, 8, 2));
        checks.add(cPass); checks.add(cVisa); checks.add(cSlip); checks.add(cResult); checks.add(cOther); checks.add(new JLabel());
        JPanel extra = Ui.vbox();
        Ui.addAll(extra, Ui.gap(6), docsHead, checks, cReturned, cOnline, Ui.gap(4), Ui.label("Choose the current application step. Study status and address can be changed whenever needed.", Font.PLAIN, 12f, c("#52606d")));
        f.addWide(extra);
        Runnable save = () -> {
            String nm = name.getText().trim();
            if (nm.isEmpty()) { Ui.error(d, "Missing name", "Please enter a student name."); return; }
            String rawVisa = visa.getText().trim(), rawPass = pexp.getText().trim();
            String v = Util.parseDate(rawVisa), pe = Util.parseDate(rawPass);
            if (!rawVisa.isEmpty() && Util.asDate(v) == null) {
                Ui.error(d, "Invalid visa expiry date", "Could not read '" + rawVisa + "' as a valid date.\nUse a format like 15/06/2027 or 2027-06-15.");
                return;
            }
            if (!rawPass.isEmpty() && Util.asDate(pe) == null) {
                Ui.error(d, "Invalid passport expiry date", "Could not read '" + rawPass + "' as a valid date.\nUse a format like 15/06/2029 or 2029-06-15.");
                return;
            }
            String newSid = Util.norm(sid.getText());
            if (!newSid.isEmpty()) {
                for (Student other : st.all()) {
                    if ((rec == null || other.id != rec.id) && Util.norm(other.studentId).equals(newSid)) {
                        if (!Ui.confirm(d, "Duplicate Student ID", "Another student (" + other.name + ") already has Student ID '" + sid.getText().trim() + "'.\n\nSave anyway?")) return;
                        break;
                    }
                }
            }
            String countryText = app.canonicalCountry(String.valueOf(country.getEditor().getItem() == null ? "" : country.getEditor().getItem()));
            Student before = rec != null ? rec.copy() : null;
            Student t = rec != null ? rec : new Student();
            t.name = nm; t.studentId = sid.getText().trim(); t.country = countryText; t.studyStatus = (String) study.getSelectedItem(); t.email = email.getText().trim();
            t.phone = phone.getText().trim(); t.phone2 = phone2.getText().trim(); t.visaExpiry = v;
            t.personalEmail = pemail.getText().trim(); t.gender = String.valueOf(gender.getSelectedItem() == null ? "" : gender.getSelectedItem());
            t.mode = String.valueOf(modeBox.getEditor().getItem() == null ? "" : modeBox.getEditor().getItem()).trim();
            t.intakeSemester = semF.getText().trim(); t.intakeAdmission = admF.getText().trim(); t.expectedCompletion = Util.parseDate(expF.getText().trim());
            t.programme = String.valueOf(progBox.getEditor().getItem() == null ? "" : progBox.getEditor().getItem()).trim();
            t.address1 = a1.getText().trim(); t.address2 = a2.getText().trim(); t.city = cityF.getText().trim(); t.state = stateF.getText().trim(); t.postcode = postF.getText().trim();
            t.homeAddress = ""; t.passportNumber = pass.getText().trim(); t.passportExpiry = pe;
            t.notes = notes.getText().trim(); t.customMissingDocuments = custom.getText().trim();
            t.applyStatusFlags((String) renewal.getSelectedItem());
            t.passportReturned = cReturned.isSelected(); t.onlinePayment = cOnline.isSelected(); t.checklistPassportReceived = cPass.isSelected(); t.photoReceived = cVisa.isSelected();
            t.formsReceived = cSlip.isSelected(); t.lastResultReceived = cResult.isSelected(); t.otherDocumentsReceived = cOther.isSelected();
            if (before != null) {
                st.record(t, "Name", before.name, t.name); st.record(t, "Student ID", before.studentId, t.studentId); st.record(t, "Study status", before.studyStatus, t.studyStatus);
                st.record(t, "Email", before.email, t.email); st.record(t, "Phone", before.phone, t.phone); st.record(t, "Home country phone", before.phone2, t.phone2); st.record(t, "Home address", before.fullAddress(), t.fullAddress()); st.record(t, "Personal email", before.personalEmail, t.personalEmail);
                st.record(t, "Gender", before.gender, t.gender); st.record(t, "Intake semester", before.intakeSemester, t.intakeSemester);
                st.record(t, "Intake admission", before.intakeAdmission, t.intakeAdmission); st.record(t, "Expected date to complete", before.expectedCompletion, t.expectedCompletion); st.record(t, "Programme", before.programme, t.programme); st.record(t, "Mode", before.mode, t.mode);
                st.record(t, "Country", before.country, t.country); st.record(t, "Passport expiry", before.passportExpiry, t.passportExpiry); st.record(t, "Visa expiry", before.visaExpiry, t.visaExpiry);
                st.record(t, "Passport number", before.passportNumber, t.passportNumber); st.record(t, "Notes", before.notes, t.notes);
                st.record(t, "Other missing documents", before.customMissingDocuments, t.customMissingDocuments);
                st.record(t, "Renewal status", before.renewalStatus, t.renewalStatus); st.record(t, "Passport returned", yn(before.passportReturned), yn(t.passportReturned));
                st.record(t, "Online payment", yn(before.onlinePayment), yn(t.onlinePayment));
                st.record(t, "Passport received", yn(before.checklistPassportReceived), yn(t.checklistPassportReceived)); st.record(t, "Visa copy received", yn(before.photoReceived), yn(t.photoReceived));
                st.record(t, "Attendance slip received", yn(before.formsReceived), yn(t.formsReceived)); st.record(t, "Last result received", yn(before.lastResultReceived), yn(t.lastResultReceived));
                st.record(t, "Other documents received", yn(before.otherDocumentsReceived), yn(t.otherDocumentsReceived));
                if (Util.complete(before) != Util.complete(t)) st.record(t, "Documents complete", yn(Util.complete(before)), yn(Util.complete(t)));
            } else {
                st.add(t);
                st.record(t, "Record created", "", "Student added");
            }
            boolean saved = app.saveStore();
            app.setUndo(before != null ? List.of(new Store.UndoItem(t.id, before)) : List.of(new Store.UndoItem(t.id, null)));
            d.dispose();
            app.refresh();
            if (saved) app.showSaved("Saved");
        };
        Dashboard.ScrollPanel holder = new Dashboard.ScrollPanel();
        holder.setLayout(new BorderLayout());
        holder.setOpaque(false);
        holder.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 8));
        holder.add(f);
        JScrollPane sp = new JScrollPane(holder);
        sp.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        sp.setBorder(null); sp.getViewport().setBackground(BG); sp.getVerticalScrollBar().setUnitIncrement(16);
        Ui.dialogBody(d, sp, Ui.button("Cancel", d::dispose), Ui.button("Save student", Ui.Kind.PRIMARY, save));
        d.setVisible(true);
    }

    // ------------------------------------------------------------ details, notes, history
    public static void details(App app, Student r) {
        Store st = app.store;
        JDialog d = Ui.dialog(app.frame, "Student details — " + r.name, 780, 760);
        JPanel c = Ui.vbox();
        LocalDate due = Util.reminderDate(r.visaExpiry, st.reminderMonths());
        Ui.addAll(c, Ui.copyable(r.name, Font.BOLD, 22f, TEXT), Ui.copyable("Student ID: " + (r.studentId.isEmpty() ? "—" : r.studentId), Font.PLAIN, 13f, c("#617485")), Ui.gap(10));
        String[][] vals = {{st.uniEmailLabel(), dash(r.email)}, {"Personal email", dash(r.personalEmail)}, {"HP number / phone (local)", dash(r.phone)}, {"Phone number (home country)", dash(r.phone2)},
            {"Gender", dash(r.gender)}, {"Country (citizenship)", dash(r.country)}, {"Student status", dash(r.studyStatus)}, {"Intake semester", dash(r.intakeSemester)}, {"Intake admission", dash(r.intakeAdmission)}, {"Expected date to complete", dash(Util.dmy(r.expectedCompletion))},
            {"Programme title", dash(r.programme)}, {"Mode", dash(r.mode)}, {"Address 1", dash(r.address1)}, {"Address 2", dash(r.address2)},
            {"City", dash(r.city)}, {"State", dash(r.state)}, {"Postcode", dash(r.postcode)}, {"Home address (combined)", dash(r.fullAddress())},
            {"Application status", r.renewalStatus.isEmpty() ? "Not yet" : r.renewalStatus}, {"Visa expiry", dash(Util.dmy(r.visaExpiry))}, {"Email reminder", due == null ? "—" : Util.fmtDMY(due)},
            {"Passport number", dash(r.passportNumber)}, {"Passport expiry", dash(Util.dmy(r.passportExpiry))}, {"Email sent", !r.emailSentDate.isEmpty() ? r.emailSentDate : yn(r.emailSent)}, {"Passport returned", yn(r.passportReturned)}, {"Online payment", yn(r.onlinePayment)}};
        JPanel grid = Ui.panel(new GridLayout(0, 2, 16, 6));
        for (String[] v : vals) {
            JPanel cell = Ui.vbox();
            JLabel head = Ui.label(v[0], Font.PLAIN, 12f, c("#617485")); head.setAlignmentX(Component.LEFT_ALIGNMENT);
            Ui.addAll(cell, head, Ui.copyable(v[1], Font.PLAIN, 13f, c("#243746")));
            grid.add(cell);
        }
        grid.setBorder(BorderFactory.createTitledBorder(BorderFactory.createLineBorder(BORDER), " Contact and renewal "));
        grid.setAlignmentX(Component.LEFT_ALIGNMENT);
        c.add(grid);
        c.add(Ui.gap(8));
        JPanel docs = Ui.panel(new GridLayout(0, 2, 12, 4));
        String[] docLabels = {"Passport", "Visa copy", "Attendance slip", "Last result", "Other required documents"};
        for (int i = 0; i < docLabels.length; i++) {
            final int idx = i;
            final String docName = docLabels[i];
            boolean initGot = switch (idx) {
                case 0 -> r.checklistPassportReceived;
                case 1 -> r.photoReceived;
                case 2 -> r.formsReceived;
                case 3 -> r.lastResultReceived;
                default -> r.otherDocumentsReceived;
            };
            JCheckBox cb = Ui.check("", initGot);
            Runnable syncUi = () -> {
                boolean got = cb.isSelected();
                cb.setText((got ? "●  " : "○  ") + docName + ": " + (got ? "Received" : "Missing"));
                cb.setForeground(got ? c("#397d4c") : c("#a8323e"));
            };
            syncUi.run();
            cb.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            cb.setToolTipText("Click to toggle " + docName + " (Received / Missing)");
            cb.addActionListener(e -> {
                Student before = r.copy();
                boolean got = cb.isSelected();
                switch (idx) {
                    case 0 -> r.checklistPassportReceived = got;
                    case 1 -> r.photoReceived = got;
                    case 2 -> r.formsReceived = got;
                    case 3 -> r.lastResultReceived = got;
                    default -> r.otherDocumentsReceived = got;
                }
                syncUi.run();
                st.record(r, docName, got ? "Missing" : "Received", got ? "Received" : "Missing");
                if (Util.complete(before) != Util.complete(r)) st.record(r, "Documents complete", yn(Util.complete(before)), yn(Util.complete(r)));
                app.setUndo(before);
                if (app.saveStore()) app.showSaved("Saved");
                app.refresh();
            });
            docs.add(cb);
        }
        docs.setBorder(BorderFactory.createTitledBorder(BorderFactory.createLineBorder(BORDER), " Required documents "));
        docs.setAlignmentX(Component.LEFT_ALIGNMENT);
        c.add(docs);
        if (!r.customMissingDocuments.isEmpty()) Ui.addAll(c, Ui.copyableWrap("Additional missing: " + r.customMissingDocuments, 13f, TEXT));
        Ui.addAll(c, Ui.gap(8), Ui.label("Student notes", Font.BOLD, 13f, TEXT), Ui.copyableWrap(r.notes.isEmpty() ? "No student notes yet." : r.notes, 13f, c("#52606d")), Ui.gap(8), Ui.label("Contact activity", Font.BOLD, 13f, TEXT), Ui.gap(4));
        JTable t = simpleTable(new String[]{"Date and time", "Contact note"}, new int[]{150, 540});
        Runnable fill = () -> { ((DefaultTableModel) t.getModel()).setRowCount(0); for (Store.Note n : st.notesFor(r.id, true)) ((DefaultTableModel) t.getModel()).addRow(new String[]{n.createdAt(), n.note()}); };
        fill.run();
        JScrollPane sp = Ui.scroll(t);
        sp.setPreferredSize(new Dimension(300, 130));
        sp.setAlignmentX(Component.LEFT_ALIGNMENT);
        c.add(sp);
        JTextArea input = Ui.area("", 3, 40);
        JScrollPane inScroll = Ui.scroll(input);
        inScroll.setAlignmentX(Component.LEFT_ALIGNMENT);
        Ui.addAll(c, Ui.gap(8), inScroll, Ui.gap(4), Ui.label("Tip: start a note with [!] to pin it to the top", Font.PLAIN, 12f, MUTED));
        StringBuilder all = new StringBuilder(r.name + "\nStudent ID: " + dash(r.studentId) + "\n");
        for (String[] v : vals) all.append(v[0]).append(": ").append(v[1]).append("\n");
        if (!r.notes.isEmpty()) all.append("Notes: ").append(r.notes).append("\n");
        Dashboard.ScrollPanel holder = new Dashboard.ScrollPanel();
        holder.setLayout(new BorderLayout());
        holder.setOpaque(false);
        holder.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 8));
        holder.add(c, BorderLayout.NORTH);
        JScrollPane bodyScroll = new JScrollPane(holder);
        bodyScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        bodyScroll.setBorder(null);
        bodyScroll.getViewport().setBackground(BG);
        bodyScroll.getVerticalScrollBar().setUnitIncrement(16);
        Ui.dialogBody(d, bodyScroll,
            Ui.button("Edit student", Ui.Kind.PRIMARY, () -> {
                d.dispose();
                app.editStudent(r);
                Student updated = st.find(r.id);
                if (updated != null) details(app, updated);
            }),
            Ui.button("Copy all details", () -> { Ui.toClipboard(all.toString().trim()); app.showSaved("Student details copied"); }),
            Ui.button("Close", d::dispose),
            Ui.button("Add contact note", () -> {
                String note = input.getText().trim();
                if (note.isEmpty()) return;
                st.addNote(r.id, note); boolean saved = app.saveStore(); input.setText(""); fill.run(); if (saved) app.showSaved("Contact note saved");
            }));
        d.setVisible(true);
    }

    private static String dash(String s) { return s == null || s.isEmpty() ? "—" : s; }

    public static void notes(App app, Student r) {
        Store st = app.store;
        JDialog d = Ui.dialog(app.frame, "Activity notes — " + r.name, 780, 560);
        JTable t = simpleTable(new String[]{"Date and time", "Contact note"}, new int[]{155, 555});
        Runnable fill = () -> { ((DefaultTableModel) t.getModel()).setRowCount(0); for (Store.Note n : st.notesFor(r.id, false)) ((DefaultTableModel) t.getModel()).addRow(new String[]{n.createdAt(), n.note()}); };
        fill.run();
        JTextArea input = Ui.area("", 4, 40);
        JPanel c = new JPanel(new BorderLayout(0, 8));
        c.setOpaque(false);
        c.add(Ui.title("Contact notes for " + r.name + "  ·  Student ID: " + dash(r.studentId), 16f), BorderLayout.NORTH);
        c.add(Ui.scroll(t), BorderLayout.CENTER);
        JPanel south = Ui.vbox();
        Ui.addAll(south, Ui.label("Add a brief note about a call, email reply, or document handover.", Font.PLAIN, 12f, c("#52606d")), Ui.gap(3), Ui.scroll(input));
        c.add(south, BorderLayout.SOUTH);
        Ui.dialogBody(d, c, Ui.button("Close", d::dispose), Ui.button("Add note", Ui.Kind.PRIMARY, () -> {
            String note = input.getText().trim();
            if (note.isEmpty()) return;
            st.addNote(r.id, note); app.saveStore(); input.setText(""); fill.run();
        }));
        d.setVisible(true);
    }

    public static void history(App app, Student r) {
        JDialog d = Ui.dialog(app.frame, "Renewal history — " + r.name, 860, 450);
        JTable t = simpleTable(new String[]{"Date and time", "Change", "Before", "After"}, new int[]{150, 200, 220, 220});
        List<Store.History> list = app.store.historyFor(r.id);
        for (Store.History h : list) ((DefaultTableModel) t.getModel()).addRow(new String[]{h.changedAt(), h.field(), dash(h.oldValue()), dash(h.newValue())});
        JPanel c = new JPanel(new BorderLayout(0, 8));
        c.setOpaque(false);
        c.add(Ui.title(r.name + "  ·  Student ID: " + dash(r.studentId), 16f), BorderLayout.NORTH);
        c.add(Ui.scroll(t), BorderLayout.CENTER);
        if (list.isEmpty()) c.add(Ui.label("No changes have been recorded yet.", Font.PLAIN, 13f, c("#52606d")), BorderLayout.SOUTH);
        Ui.dialogBody(d, c, Ui.button("Close", d::dispose));
        d.setVisible(true);
    }

    // ------------------------------------------------------------ missing documents
    public static void missingDocuments(App app, Student r) {
        JDialog d = Ui.dialog(app.frame, "Missing documents — " + r.name, 520, 460);
        JCheckBox[] boxes = {Ui.check("Passport", !r.checklistPassportReceived), Ui.check("Visa copy", !r.photoReceived), Ui.check("Attendance slip", !r.formsReceived), Ui.check("Last result", !r.lastResultReceived), Ui.check("Other required documents", !r.otherDocumentsReceived)};
        String[] labels = {"Passport", "Visa copy", "Attendance slip", "Last result", "Other required documents"};
        JTextArea extra = Ui.area(r.customMissingDocuments, 4, 40);
        JPanel c = Ui.vbox();
        Ui.addAll(c, Ui.title("Select what is still missing for " + r.name + ".", 15f), Ui.gap(8));
        JPanel quick = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        quick.setOpaque(false);
        quick.add(Ui.button("Uncheck all", () -> { for (JCheckBox b : boxes) b.setSelected(false); }));
        quick.add(Box.createHorizontalStrut(8));
        quick.add(Ui.button("Check all", () -> { for (JCheckBox b : boxes) b.setSelected(true); }));
        quick.setAlignmentX(Component.LEFT_ALIGNMENT);
        Ui.addAll(c, quick, Ui.gap(8));
        for (JCheckBox b : boxes) Ui.addAll(c, b);
        Ui.addAll(c, Ui.gap(10), Ui.label("Additional missing items (separate names with commas or new lines)", Font.PLAIN, 12f, TEXT), Ui.gap(4), Ui.scroll(extra));
        Ui.dialogBody(d, c, Ui.button("Cancel", d::dispose), Ui.button("Save missing documents", Ui.Kind.PRIMARY, () -> {
            Student s = app.store.find(r.id);
            if (s == null) { d.dispose(); return; }
            Student before = s.copy();
            boolean[] got = new boolean[5];
            for (int i = 0; i < 5; i++) got[i] = !boxes[i].isSelected();
            s.checklistPassportReceived = got[0]; s.photoReceived = got[1]; s.formsReceived = got[2]; s.lastResultReceived = got[3]; s.otherDocumentsReceived = got[4];
            s.customMissingDocuments = String.join(", ", Util.splitItems(extra.getText()));
            boolean[] was = {before.checklistPassportReceived, before.photoReceived, before.formsReceived, before.lastResultReceived, before.otherDocumentsReceived};
            for (int i = 0; i < 5; i++) app.store.record(s, labels[i] + " status", was[i] ? "Received" : "Missing", got[i] ? "Received" : "Missing");
            app.store.record(s, "Additional missing documents", before.customMissingDocuments, s.customMissingDocuments);
            boolean saved = app.saveStore();
            app.setUndo(before);
            d.dispose();
            app.refresh();
            if (saved) app.showSaved("Saved");
        }));
        d.setVisible(true);
    }

    // ------------------------------------------------------------ bulk actions
    public static void bulk(App app, List<Student> chosen) {
        if (chosen.isEmpty()) return;
        Store st = app.store;
        JDialog d = Ui.dialog(app.frame, "Bulk actions", 580, 440);
        int n = chosen.size();
        List<String> names = new ArrayList<>();
        for (Student s : chosen) names.add(s.name);
        String shown = String.join(", ", names.subList(0, Math.min(3, n))) + (n > 3 ? " and " + (n - 3) + " more" : "");
        JComboBox<String> status = Ui.combo(Util.RENEWAL_STATUSES, false);
        Set<String> cur = new HashSet<>();
        for (Student s : chosen) cur.add(s.renewalStatus);
        status.setSelectedItem(cur.size() == 1 ? cur.iterator().next() : Util.RENEWAL_STATUSES[0]);
        List<Student> unsent = chosen.stream().filter(s -> !s.emailSent).toList(), active = chosen.stream().filter(s -> !s.archived).toList(), archived = chosen.stream().filter(s -> s.archived).toList();
        JPanel c = Ui.vbox();
        JPanel sr = Ui.panel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        sr.add(Ui.label("Application status")); sr.add(status);
        JButton applyStatus = Ui.button("Apply status to selected", () -> {
            String target = (String) status.getSelectedItem();
            List<Store.UndoItem> undo = new ArrayList<>();
            for (Student s0 : chosen) {
                Student s = st.find(s0.id);
                if (s == null) continue;
                undo.add(new Store.UndoItem(s.id, s.copy()));
                String old = s.renewalStatus;
                s.applyStatusFlags(target);
                st.record(s, "Renewal status", old, target);
            }
            app.setUndo(undo); boolean saved = app.saveStore(); d.dispose(); app.refresh();
            if (saved) app.showSaved("Renewal status updated · undo is available");
        });
        JButton markSent = Ui.button("Mark email sent for " + unsent.size() + " not-yet-sent student(s)", () -> {
            List<Store.UndoItem> undo = new ArrayList<>();
            for (Student s0 : unsent) { Student s = st.find(s0.id); if (s == null) continue; undo.add(new Store.UndoItem(s.id, s.copy())); app.markSent(s); }
            if (!undo.isEmpty()) app.setUndo(undo);
            boolean saved = app.saveStore(); d.dispose(); app.refresh();
            if (saved && !undo.isEmpty()) app.showSaved("Emails marked sent · undo is available");
        });
        markSent.setEnabled(!unsent.isEmpty());
        List<Student> target = !active.isEmpty() ? active : archived;
        JButton archive = Ui.button(!active.isEmpty() ? "Archive " + active.size() + " active student(s)" : "Restore " + archived.size() + " archived student(s)", () -> {
            if (target.isEmpty()) return;
            boolean archiving = !active.isEmpty();
            if (!Ui.confirm(d, (archiving ? "Archive" : "Restore") + " selected students?", (archiving ? "Archive " : "Restore ") + target.size() + " selected student record(s)?")) return;
            List<Store.UndoItem> undo = new ArrayList<>();
            for (Student s0 : target) {
                Student s = st.find(s0.id);
                if (s == null) continue;
                undo.add(new Store.UndoItem(s.id, s.copy()));
                s.archived = archiving;
                st.record(s, "Archive status", archiving ? "Active" : "Archived", archiving ? "Archived" : "Active");
            }
            app.setUndo(undo); boolean saved = app.saveStore(); d.dispose(); app.refresh();
            if (saved) app.showSaved("Students archived/restored · undo is available");
        });
        archive.setEnabled(!target.isEmpty());
        JComboBox<String> country = Ui.combo(app.knownCountries().toArray(new String[0]), true);
        country.setSelectedItem("");
        JPanel cr = Ui.panel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        cr.add(country);
        cr.add(Ui.button("Apply country", () -> {
            String val = app.canonicalCountry(String.valueOf(country.getEditor().getItem() == null ? "" : country.getEditor().getItem()).trim());
            if (val.isEmpty()) return;
            List<Store.UndoItem> undo = new ArrayList<>();
            for (Student s0 : chosen) { Student s = st.find(s0.id); if (s == null) continue; undo.add(new Store.UndoItem(s.id, s.copy())); String old = s.country; s.country = val; st.record(s, "Country", old, val); }
            app.setUndo(undo); boolean saved = app.saveStore(); d.dispose(); app.refresh(); if (saved) app.showSaved("Country set to " + val);
        }));
        Ui.addAll(c, Ui.title("Bulk actions for " + n + " selected student(s)", 17f), Ui.gap(4), Ui.wrap(shown, 520, 13f, c("#52606d")), Ui.gap(12), sr, Ui.gap(6), applyStatus, Ui.gap(10), markSent, Ui.gap(8), archive,
            Ui.gap(12), Ui.label("Set country for all selected", Font.BOLD, 13f, TEXT), Ui.gap(4), cr);
        Ui.dialogBody(d, c, Ui.button("Close", d::dispose));
        d.setVisible(true);
    }

    // ------------------------------------------------------------ next renewal
    /** Starts the next renewal cycle: new visa date, progress, documents, passport returned and email sent are reset; archived students are restored. */
    static void startNextRenewal(Store st, Student s, String newVisa, List<Store.UndoItem> undo) {
        undo.add(new Store.UndoItem(s.id, s.copy()));
        String oldVisa = s.visaExpiry, oldStatus = s.renewalStatus;
        boolean wasArchived = s.archived;
        s.visaExpiry = newVisa;
        s.applyStatusFlags("Not yet");
        s.passportReturned = false;
        s.emailSent = false; s.emailSentDate = "";
        s.checklistPassportReceived = false; s.photoReceived = false; s.formsReceived = false; s.lastResultReceived = false; s.otherDocumentsReceived = false;
        s.customMissingDocuments = "";
        s.archived = false;
        st.record(s, "Visa expiry", oldVisa, newVisa);
        st.record(s, "Renewal status", oldStatus, "Not yet");
        if (wasArchived) st.record(s, "Archive status", "Archived", "Active");
        st.record(s, "Renewal cycle", "", "Next renewal started, new visa expiry " + newVisa);
    }

    public static void nextRenewal(App app, List<Student> chosen) {
        Store st = app.store;
        List<Student> list = chosen.stream().filter(s -> !Util.finished(s)).toList();
        int skipped = chosen.size() - list.size();
        if (list.isEmpty()) { Ui.info(app.frame, "Nothing to renew", chosen.isEmpty() ? "Tick or select a student first." : "Completed and Quitted students don't need another renewal."); return; }
        JDialog d = Ui.dialog(app.frame, "Start next renewal", 680, list.size() == 1 ? 400 : Math.min(640, 360 + list.size() * 30));
        DefaultTableModel m = new DefaultTableModel(new String[]{"Student", "Current visa expiry", "New visa expiry (YYYY-MM-DD)"}, 0) { public boolean isCellEditable(int r, int c) { return c == 2; } };
        for (Student s : list) m.addRow(new Object[]{s.name, dash(s.visaExpiry), ""});
        JTable t = new JTable(m);
        Ui.table(t);
        t.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
        int[] w = {220, 150, 250};
        for (int i = 0; i < w.length; i++) t.getColumnModel().getColumn(i).setPreferredWidth(w[i]);
        JPanel c = new JPanel(new BorderLayout(0, 8));
        c.setOpaque(false);
        JPanel head = Ui.vbox();
        Ui.addAll(head, Ui.title(list.size() == 1 ? "Next renewal for " + list.get(0).name : "Next renewal for " + list.size() + " students", 19f), Ui.gap(4),
            Ui.label("Type the new visa expiry date in the last column (click the cell, type, press Enter).", Font.PLAIN, 13f, MUTED),
            Ui.label("Each student goes back to \"Not yet\", with documents and email status reset.", Font.PLAIN, 13f, MUTED),
            Ui.label("Archived students are restored. History keeps the old dates. You can undo right after.", Font.PLAIN, 13f, MUTED));
        c.add(head, BorderLayout.NORTH);
        c.add(Ui.scroll(t), BorderLayout.CENTER);
        JPanel south = Ui.vbox();
        if (skipped > 0) Ui.addAll(south, Ui.wrap(skipped + " Completed or Quitted student(s) were left out.", 580, 12f, MUTED), Ui.gap(4));
        JButton plusYear = Ui.button("Fill all: current date + 1 year", () -> {
            if (t.isEditing()) t.getCellEditor().stopCellEditing();
            for (int i = 0; i < list.size(); i++) { LocalDate cur = Util.asDate(list.get(i).visaExpiry); if (cur != null) m.setValueAt(cur.plusYears(1).toString(), i, 2); }
        });
        JPanel pr = Ui.panel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        pr.add(plusYear);
        south.add(pr);
        c.add(south, BorderLayout.SOUTH);
        Ui.dialogBody(d, c, Ui.button("Cancel", d::dispose), Ui.button("Start next renewal", Ui.Kind.PRIMARY, () -> {
            if (t.isEditing()) t.getCellEditor().stopCellEditing();
            String[] dates = new String[list.size()];
            for (int i = 0; i < list.size(); i++) {
                Student s = list.get(i);
                String v = Util.parseDate(String.valueOf(m.getValueAt(i, 2) == null ? "" : m.getValueAt(i, 2)).trim());
                LocalDate nd = Util.asDate(v);
                if (nd == null) { Ui.error(d, "Check the date", "Enter the new visa expiry for " + s.name + " as YYYY-MM-DD, such as 2027-12-04."); return; }
                LocalDate old = Util.asDate(s.visaExpiry);
                if (old != null && !nd.isAfter(old)) { Ui.error(d, "Check the date", "The new visa expiry for " + s.name + " must be later than the current one (" + s.visaExpiry + ")."); return; }
                dates[i] = nd.toString();
            }
            List<Store.UndoItem> undo = new ArrayList<>();
            for (int i = 0; i < list.size(); i++) { Student s = st.find(list.get(i).id); if (s != null) startNextRenewal(st, s, dates[i], undo); }
            app.setUndo(undo);
            boolean saved = app.saveStore();
            d.dispose();
            app.clearTicks();
            app.refresh();
            if (saved) app.showSaved(Util.plural(undo.size(), "student") + " moved to the next renewal \u00b7 undo is available");
        }));
        d.setVisible(true);
    }

    // ------------------------------------------------------------ batch email
    public static void batchEmail(App app, List<Student> records) {
        Store st = app.store;
        List<Student> with = records.stream().filter(r -> r.email.contains("@") || r.personalEmail.contains("@")).toList(), without = records.stream().filter(r -> !(r.email.contains("@") || r.personalEmail.contains("@"))).toList();
        if (with.isEmpty()) { Ui.info(app.frame, "Email address needed", records.size() == 1 ? "Add an email address for this student first." : "None of the chosen students have an email address yet."); return; }
        boolean single = with.size() == 1;
        List<Mail.Template> templates = Mail.templates(st);
        JDialog d = Ui.dialog(app.frame, "Draft email", 640, single ? 580 : 740);
        JPanel c = Ui.vbox();
        Ui.addAll(c, Ui.title(single ? "Email " + with.get(0).name : "Email " + with.size() + " students", 20f), Ui.gap(4));
        if (!single) {
            List<String> names = with.stream().map(r -> r.name).toList();
            Ui.addAll(c, Ui.wrap(String.join(", ", names.subList(0, Math.min(8, names.size()))) + (names.size() > 8 ? " and " + (names.size() - 8) + " more" : ""), 580, 13f, MUTED));
        }
        if (!without.isEmpty()) {
            List<String> sk = without.stream().map(r -> r.name).toList();
            Ui.addAll(c, Ui.gap(6), Ui.wrap("Skipped (no email address): " + String.join(", ", sk.subList(0, Math.min(6, sk.size()))) + (sk.size() > 6 ? " and " + (sk.size() - 6) + " more" : ""), 580, 13f, RED));
        }
        String[] tn = templates.stream().map(Mail.Template::name).toArray(String[]::new);
        JComboBox<String> tbox = Ui.combo(tn, false);
        String last = st.get("last_email_template", "");
        tbox.setSelectedItem(Arrays.asList(tn).contains(last) ? last : tn[0]);
        JLabel subj = Ui.label(" ", Font.PLAIN, 12f, MUTED);
        Runnable upd = () -> subj.setText("Subject: " + Mail.find(templates, (String) tbox.getSelectedItem()).subject());
        tbox.addActionListener(e -> upd.run());
        upd.run();
        JPanel trow = Ui.panel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        trow.add(Ui.label("Message")); trow.add(tbox);
        Ui.addAll(c, Ui.gap(12), trow, Ui.gap(4), subj, Ui.gap(10));
        ButtonGroup bg = new ButtonGroup();
        JRadioButton rTo = new JRadioButton("One email to everyone, all students in the To line"), rBcc = new JRadioButton("One email to everyone, addresses hidden in BCC"), rSep = new JRadioButton("A separate personalised draft for each student");
        for (JRadioButton rb : new JRadioButton[]{rTo, rBcc, rSep}) { rb.setOpaque(false); rb.setForeground(TEXT); bg.add(rb); }
        (single ? rSep : rTo).setSelected(true);
        if (!single) {
            Ui.Card box = new Ui.Card(null);
            Ui.addAll(box.body, rTo, Ui.wrap("Everyone can see the other recipients. {name} becomes \"Student\", {visa_expiry} becomes [visa expiry date] and {missing_documents} becomes [missing documents], so check the draft first.", 470, 12f, MUTED), Ui.gap(8),
                rBcc, Ui.wrap("Students can't see each other's email addresses. Same greeting as above.", 470, 12f, MUTED), Ui.gap(8),
                rSep, Ui.wrap("Each student gets their own name, visa date and list of missing documents. This opens one email window per student.", 470, 12f, MUTED));
            Ui.addAll(c, box, Ui.gap(8));
        }
        String uniEmail = st.uniEmailLabel();
        JComboBox<String> sendTo = Ui.combo(new String[]{uniEmail, "Personal email", "Both emails"}, false);
        String savedTo = st.get("email_send_to", uniEmail);
        sendTo.setSelectedItem(savedTo.equals("UniKL email") ? uniEmail : savedTo);
        JPanel toRow = Ui.panel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        toRow.add(Ui.label("Send to")); toRow.add(sendTo);
        Ui.addAll(c, toRow, Ui.gap(8));
        JTextField cc = Ui.field(st.get("email_cc", ""), 34);
        JPanel ccRow = Ui.panel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        ccRow.add(Ui.label("Cc (optional)")); ccRow.add(cc);
        JCheckBox mark = Ui.check("Also mark as 'email sent'", false);
        Ui.addAll(c, ccRow, Ui.muted("Separate several addresses with commas. Your Cc is remembered for next time."), Ui.gap(8), mark, Ui.gap(6), Ui.muted("Edit your messages with the Email templates button."));
        Ui.dialogBody(d, c, Ui.button("Cancel", d::dispose), Ui.button(single ? "Open email draft" : "Open email drafts", Ui.Kind.PRIMARY, () -> {
            List<String> ccList = Mail.parseAddresses(cc.getText());
            Mail.Template t = Mail.find(templates, (String) tbox.getSelectedItem());
            st.set("email_cc", String.join(", ", ccList)); st.set("last_email_template", t.name()); app.saveStore();
            int months = st.reminderMonths();
            st.set("email_send_to", (String) sendTo.getSelectedItem());
            int pick = sendTo.getSelectedIndex();
            List<Student> targets = new ArrayList<>();
            List<String> noAddress = new ArrayList<>();
            for (Student r : with) {
                String u = r.email.contains("@") ? r.email.trim() : "", p = r.personalEmail.contains("@") ? r.personalEmail.trim() : "";
                String addr = pick == 0 ? u : pick == 1 ? p : (u.isEmpty() ? p : p.isEmpty() ? u : u + "," + p);
                if (addr.isEmpty()) { noAddress.add(r.name); continue; }
                Student cp = r.copy(); cp.email = addr; targets.add(cp);
            }
            if (targets.isEmpty()) { Ui.error(d, "Email address needed", "None of these students have a " + sendTo.getSelectedItem().toString().toLowerCase(Locale.ROOT).replace(" emails", " email address") + " yet. Pick a different option."); return; }
            if (!noAddress.isEmpty() && !Ui.confirm(d, "Some have no address", noAddress.size() + " student(s) have no " + sendTo.getSelectedItem().toString().toLowerCase(Locale.ROOT) + " and will be skipped. Continue?")) return;
            List<String> urls;
            if (rTo.isSelected() || rBcc.isSelected()) {
                urls = Mail.sharedDrafts(targets, rTo.isSelected() ? "to" : "bcc", ccList, t, months);
                if (urls.size() > 1) Ui.info(d, "Long recipient list", "The list was too long for one email, so it was split into " + urls.size() + " drafts.");
            } else {
                if (targets.size() > 8 && !Ui.confirm(d, "Open many drafts?", "This will open " + targets.size() + " email windows. Continue?")) return;
                urls = Mail.separateDrafts(targets, ccList, t, months);
            }
            boolean shouldMark = mark.isSelected();
            Mail.open(urls,
                () -> SwingUtilities.invokeLater(() -> {
                    if (shouldMark) {
                        int marked = 0;
                        List<Store.UndoItem> undo = new ArrayList<>();
                        for (Student r : targets) {
                            Student s = st.find(r.id);
                            if (s != null && !s.emailSent) { undo.add(new Store.UndoItem(s.id, s.copy())); app.markSent(s); marked++; }
                        }
                        if (!undo.isEmpty()) app.setUndo(undo);
                        boolean saved = app.saveStore();
                        app.refresh();
                        if (saved && marked > 0) app.showSaved(marked + " student(s) marked as sent · undo is available");
                    }
                }),
                err -> SwingUtilities.invokeLater(() -> Ui.error(app.frame, "Couldn't open email draft",
                    "Your email app could not be opened.\n\n" + err + (shouldMark ? "\n\nNo students were marked as sent." : ""))));
            app.clearTicks();
            d.dispose();
            app.refresh();
        }));
        d.setVisible(true);
    }

    // ------------------------------------------------------------ templates & timing
    public static void templates(App app) {
        Store st = app.store;
        List<Mail.Template> list = new ArrayList<>(Mail.templates(st));
        JDialog d = Ui.dialog(app.frame, "Email templates", 900, 640);
        DefaultListModel<String> lm = new DefaultListModel<>();
        JList<String> jl = new JList<>(lm);
        jl.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        jl.setFixedCellHeight(28);
        JTextField name = Ui.field("", 30), subject = Ui.field("", 30);
        JTextArea body = Ui.area("", 14, 40);
        int[] index = {-1};
        Runnable commit = () -> {
            if (index[0] < 0 || index[0] >= list.size()) return;
            list.set(index[0], new Mail.Template(name.getText().trim(), subject.getText(), body.getText()));
            lm.set(index[0], list.get(index[0]).name().isEmpty() ? "(no name)" : list.get(index[0]).name());
        };
        boolean[] busy = {false};
        java.util.function.Consumer<Integer> load = i -> {
            index[0] = i;
            name.setText(list.get(i).name()); subject.setText(list.get(i).subject()); body.setText(list.get(i).body()); body.setCaretPosition(0);
        };
        java.util.function.Consumer<Integer> fill = sel -> {
            busy[0] = true;
            index[0] = -1;
            lm.clear();
            for (Mail.Template t : list) lm.addElement(t.name().isEmpty() ? "(no name)" : t.name());
            jl.setSelectedIndex(sel);
            busy[0] = false;
            load.accept(sel);
        };
        jl.addListSelectionListener(e -> {
            if (e.getValueIsAdjusting() || busy[0]) return;
            int i = jl.getSelectedIndex();
            if (i < 0 || i == index[0]) return;
            busy[0] = true; commit.run(); busy[0] = false;
            load.accept(i);
        });
        JPanel left = new JPanel(new BorderLayout(0, 6));
        left.setOpaque(false);
        left.add(Ui.label("Your templates", Font.BOLD, 14f, TEXT), BorderLayout.NORTH);
        JScrollPane ls = Ui.scroll(jl);
        ls.setPreferredSize(new Dimension(220, 300));
        left.add(ls, BorderLayout.CENTER);
        JPanel lb = Ui.panel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        lb.add(Ui.button("New", () -> {
            busy[0] = true; commit.run(); busy[0] = false;
            Set<String> existing = new HashSet<>();
            for (Mail.Template t : list) existing.add(t.name().toLowerCase(Locale.ROOT));
            String nm = "New template";
            int num = 2;
            while (existing.contains(nm.toLowerCase(Locale.ROOT))) nm = "New template " + num++;
            list.add(new Mail.Template(nm, "", "Hi {name},\n\n"));
            fill.accept(list.size() - 1);
        }));
        lb.add(Ui.button("Delete", () -> {
            int i = index[0];
            if (i < 0) return;
            if (list.size() <= 1) { Ui.info(d, "Keep one template", "You need at least one template."); return; }
            if (!Ui.confirm(d, "Delete template?", "Delete the template \"" + list.get(i).name() + "\"?")) return;
            list.remove(i);
            fill.accept(Math.max(0, i - 1));
        }));
        left.add(lb, BorderLayout.SOUTH);
        JPanel right = Ui.vbox();
        Ui.addAll(right, Ui.label("Template name", Font.PLAIN, 13f, TEXT), name, Ui.gap(8), Ui.label("Subject", Font.PLAIN, 13f, TEXT), subject, Ui.gap(8), Ui.label("Message", Font.PLAIN, 13f, TEXT), Ui.scroll(body), Ui.gap(6),
            Ui.wrap("Placeholders you can use: {name}, {email}, {visa_expiry}, {reminder_date}, {missing_documents}, {passport_expiry}", 560, 12f, MUTED));
        name.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32)); subject.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
        JPanel c = new JPanel(new BorderLayout(14, 0));
        c.setOpaque(false);
        c.add(left, BorderLayout.WEST);
        c.add(right, BorderLayout.CENTER);
        Ui.dialogBody(d, c, Ui.button("Cancel", d::dispose), Ui.button("Save templates", Ui.Kind.PRIMARY, () -> {
            commit.run();
            Set<String> seen = new HashSet<>();
            for (Mail.Template t : list) {
                if (t.name().isEmpty()) { Ui.error(d, "Name needed", "Give every template a name."); return; }
                if (!seen.add(t.name().toLowerCase(Locale.ROOT))) { Ui.error(d, "Names must be different", "Two templates have the same name."); return; }
            }
            Mail.saveTemplates(st, list);
            if (!app.saveStore()) return;
            d.dispose();
            Ui.info(app.frame, "Templates saved", "Your email templates are saved on this computer.");
        }));
        fill.accept(0);
        d.setVisible(true);
    }

    public static void timing(App app) {
        JDialog d = Ui.dialog(app.frame, "Reminder timing", 480, 270);
        JSpinner months = new JSpinner(new SpinnerNumberModel(app.store.reminderMonths(), 0, 24, 1));
        JPanel row = Ui.panel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        row.add(Ui.label("Visa renewal reminder")); row.add(months);
        JPanel c = Ui.vbox();
        Ui.addAll(c, Ui.label("Choose how early the visa renewal reminder should appear.", Font.PLAIN, 13f, c("#52606d")), Ui.gap(12), row, Ui.gap(10), Ui.label("Months before visa expiry (0–24). The default is 3 months.", Font.PLAIN, 12f, c("#52606d")));
        Ui.dialogBody(d, c, Ui.button("Cancel", d::dispose), Ui.button("Save timing", Ui.Kind.PRIMARY, () -> {
            app.store.set("visa_reminder_months", months.getValue());
            if (!app.saveStore()) return;
            d.dispose();
            app.refresh();
        }));
        d.setVisible(true);
    }

    /** White-label university branding: name, campus city/coordinates, email label, and custom logo. */
    public static void universitySettings(App app) {
        Store st = app.store;
        JDialog d = Ui.dialog(app.frame, "University settings", 580, 420);
        Ui.Form f = new Ui.Form();

        JTextField nameF = Ui.field(st.uniName(), 28);
        JTextField cityF = Ui.field(st.uniCity(), 28);
        double[] coords = {st.uniLat(), st.uniLng()};
        JTextField emailLblF = Ui.field(st.uniEmailLabel(), 28);

        String[][] presets = {
            {"Choose a city preset...", "", "", ""},
            {"Kuala Lumpur, Malaysia", "Kuala Lumpur", "3.139", "101.687"},
            {"Cyberjaya / Putrajaya, Malaysia", "Cyberjaya", "2.921", "101.655"},
            {"Shah Alam / Subang, Malaysia", "Shah Alam", "3.073", "101.518"},
            {"Penang, Malaysia", "Penang", "5.416", "100.332"},
            {"Johor Bahru, Malaysia", "Johor Bahru", "1.493", "103.741"},
            {"Kuching, Malaysia", "Kuching", "1.553", "110.359"},
            {"Kota Kinabalu, Malaysia", "Kota Kinabalu", "5.980", "116.073"},
            {"Singapore", "Singapore", "1.352", "103.820"},
            {"London, UK", "London", "51.507", "-0.128"},
            {"Melbourne, Australia", "Melbourne", "-37.814", "144.963"},
            {"Dubai, UAE", "Dubai", "25.205", "55.271"},
            {"Istanbul, Turkey", "Istanbul", "41.008", "28.978"}
        };
        String[] presetNames = new String[presets.length];
        for (int i = 0; i < presets.length; i++) presetNames[i] = presets[i][0];
        JComboBox<String> presetBox = Ui.combo(presetNames, false);
        presetBox.addActionListener(e -> {
            int idx = presetBox.getSelectedIndex();
            if (idx > 0) {
                cityF.setText(presets[idx][1]);
                coords[0] = Double.parseDouble(presets[idx][2]);
                coords[1] = Double.parseDouble(presets[idx][3]);
            }
        });

        java.nio.file.Path[] pendingLogo = {null};
        boolean[] clearLogo = {false};
        JLabel logoStatus = Ui.label(st.uniLogoPath() != null ? "Custom logo active" : "Default app logo", Font.PLAIN, 12f, MUTED);
        JPanel logoRow = Ui.panel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        logoRow.add(Ui.button("Choose logo...", () -> {
            JFileChooser fc = new JFileChooser();
            fc.setDialogTitle("Select university logo (PNG or JPG)");
            fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("Images (PNG, JPG)", "png", "jpg", "jpeg"));
            if (fc.showOpenDialog(d) == JFileChooser.APPROVE_OPTION) {
                pendingLogo[0] = fc.getSelectedFile().toPath();
                clearLogo[0] = false;
                logoStatus.setText("Selected: " + pendingLogo[0].getFileName());
            }
        }));
        logoRow.add(Ui.button("Reset logo", () -> {
            pendingLogo[0] = null;
            clearLogo[0] = true;
            logoStatus.setText("Default app logo");
        }));
        logoRow.add(logoStatus);

        f.add("University name", nameF);
        f.add("Campus city preset", presetBox);
        f.add("Campus city", cityF);
        f.add("Student email label", emailLblF);
        f.add("University logo", logoRow);
        f.addWide(Ui.wrap("Your university name, campus city, and logo appear across the Global map, Dashboard, and exported PDFs.", 500, 12f, MUTED));

        Ui.dialogBody(d, f, Ui.button("Cancel", d::dispose), Ui.button("Save settings", Ui.Kind.PRIMARY, () -> {
            // Validate logo dimensions BEFORE saving any settings (prevents OOM on huge images and partial saves)
            java.awt.image.BufferedImage loadedLogo = null;
            if (!clearLogo[0] && pendingLogo[0] != null) {
                try (var iis = javax.imageio.ImageIO.createImageInputStream(pendingLogo[0].toFile())) {
                    if (iis == null) { Ui.error(d, "Invalid image", "Could not read that image file."); return; }
                    var readers = javax.imageio.ImageIO.getImageReaders(iis);
                    if (!readers.hasNext()) { Ui.error(d, "Invalid image", "Unsupported image format."); return; }
                    var reader = readers.next();
                    try {
                        reader.setInput(iis, true, true);
                        int iw = reader.getWidth(0), ih = reader.getHeight(0);
                        if (iw <= 0 || ih <= 0 || iw > 4096 || ih > 4096) {
                            Ui.error(d, "Image too large", "Please choose a logo smaller than 4096 × 4096 pixels.");
                            return;
                        }
                        loadedLogo = reader.read(0);
                    } finally { reader.dispose(); }
                    if (loadedLogo == null) { Ui.error(d, "Invalid image", "Could not read that image file."); return; }
                } catch (Exception ex) {
                    Ui.error(d, "Could not read logo", ex.getMessage());
                    return;
                }
            }
            try {
                java.nio.file.Path dest = st.dir.resolve("university_logo.png");
                if (clearLogo[0]) java.nio.file.Files.deleteIfExists(dest);
                else if (loadedLogo != null) javax.imageio.ImageIO.write(loadedLogo, "png", dest.toFile());
            } catch (Exception ex) {
                Ui.error(d, "Could not save logo", ex.getMessage());
                return;
            }
            st.set("uni_name", nameF.getText().trim());
            st.set("uni_city", cityF.getText().trim().isEmpty() ? "Kuala Lumpur" : cityF.getText().trim());
            st.set("uni_lat", String.valueOf(coords[0]));
            st.set("uni_lng", String.valueOf(coords[1]));
            st.set("uni_email_label", emailLblF.getText().trim().isEmpty() ? "University email" : emailLblF.getText().trim());
            if (!app.saveStore()) return;
            d.dispose();
            app.applyUniversityBranding();
            app.rebuild();
        }));
        d.setVisible(true);
    }
}
