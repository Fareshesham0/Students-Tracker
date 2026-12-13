// Writes a renewal_data.json in the desktop app's format (Store.java / Student.toMap), from the demo generator,
// with messy real-world country spellings, free-text dates and a few unknown countries.
// Usage (from siswa-global): node tools/make-testdata.mjs src/data.js <outDir>
import fs from 'node:fs';
import path from 'node:path';
import { pathToFileURL } from 'node:url';

const [, , dataModule, outDir] = process.argv;
const D = await import(pathToFileURL(dataModule).href);
const students = D.generateStudents(42);
const spell = { Indonesia: ['INDONESIA', 'Indonesian', 'indonesia '], Bangladesh: ['Bangladeshi', 'BANGLADESH'], Yemen: ['Yemeni', 'YEMEN', 'Republic of Yemen'], Nigeria: ['Nigerian'], China: ["People's Republic of China", 'Chinese'], Iran: ['Iran (Islamic Republic of)'], Syria: ['Syrian Arab Republic'], Tanzania: ['United Republic of Tanzania'] };
const out = students.map((s, i) => {
  const variants = spell[s.country];
  let country = variants && i % 2 ? variants[i % variants.length] : s.country;
  if (i % 37 === 5) country = '';            // blank citizenship
  if (i % 41 === 7) country = 'Wakanda';     // unrecognisable
  return {
    id: s.id, name: s.name, student_id: s.studentId, country, email: s.email, phone: s.phone, home_address: '',
    visa_expiry: i % 53 === 3 ? 'Pending EMGS' : s.visaExpiry, passport_number: s.passportNumber, passport_expiry: s.passportExpiry,
    notes: s.notes, study_status: i % 29 === 2 ? 'studying' : s.studyStatus, renewal_status: s.renewalStatus,
    email_sent: s.emailSent, email_sent_date: s.emailSentDate,
    documents_received: s.documentsReceived, passport_received: s.passportReceived, application_submitted: s.applicationSubmitted, renewal_complete: s.renewalComplete,
    passport_returned: false, archived: i % 61 === 9, online_payment: s.onlinePayment,
    checklist_passport_received: s.checklistPassportReceived, visa_copy_received: s.photoReceived, attendance_slip_received: s.formsReceived,
    other_documents_received: s.otherDocumentsReceived, last_result_received: s.lastResultReceived, custom_missing_documents: s.customMissingDocuments,
    gender: s.gender, intake_semester: s.intakeSemester, intake_admission: s.intakeAdmission, programme: s.programme, mode: s.mode, personal_email: s.personalEmail,
    address1: `No. ${10 + i}, Jalan Test ${i % 9}`, address2: '', city: 'Kuala Lumpur', state: 'WP Kuala Lumpur', postcode: '50000',
  };
});
const history = students.slice(0, 20).map((s) => ({ student: s.id, name: s.name, number: s.studentId, at: '2026-12-01 10:15', field: 'Application status', old: 'Not yet', new: s.renewalStatus }));
const notes = students.slice(0, 5).map((s) => ({ student: s.id, at: '2026-12-02 09:00', note: 'Test note: called the student.' }));
fs.mkdirSync(outDir, { recursive: true });
const root = { format: 'student-renewal-reminders', version: 1, next_id: students.length + 1, students: out, history, notes, settings: { visa_reminder_months: '3' } };
fs.writeFileSync(path.join(outDir, 'renewal_data.json'), JSON.stringify(root, null, 1));
console.log('wrote', out.length, 'students to', outDir);
