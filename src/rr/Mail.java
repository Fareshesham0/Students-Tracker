package rr;

import java.awt.Desktop;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/** Email templates and mailto: drafts. */
public final class Mail {
    private Mail() {}

    public record Template(String name, String subject, String body) {}

    public static final String[] PLACEHOLDERS = {"name", "email", "visa_expiry", "reminder_date", "missing_documents", "passport_expiry"};

    public static List<Template> defaults() {
        return new ArrayList<>(List.of(
            new Template("Visa renewal reminder", "Visa renewal documents needed", "Hi {name},\n\nYour visa expires on {visa_expiry}. Please submit your renewal application and send us your documents and passport.\n\nThank you."),
            new Template("Documents missing", "Documents still missing for your visa renewal", "Hi {name},\n\nWe are still missing the following for your visa renewal: {missing_documents}.\n\nPlease send them as soon as possible. Your visa expires on {visa_expiry}.\n\nThank you.")));
    }

    public static List<Template> templates(Store store) {
        try {
            List<Object> data = Json.asList(Json.parse(store.get("email_templates", "[]")));
            List<Template> out = new ArrayList<>();
            for (Object o : data) {
                Map<String, Object> m = Json.asMap(o);
                String n = Json.str(m.get("name")).trim();
                if (n.equals("Follow-up") && Json.str(m.get("body")).contains("friendly follow-up")) continue; // retired built-in template
                if (!n.isEmpty()) out.add(new Template(n, Json.str(m.get("subject")), Json.str(m.get("body"))));
            }
            if (!out.isEmpty()) return out;
        } catch (RuntimeException ignored) { }
        return defaults();
    }

    public static void saveTemplates(Store store, List<Template> list) {
        List<Object> out = new ArrayList<>();
        for (Template t : list) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", t.name()); m.put("subject", t.subject()); m.put("body", t.body());
            out.add(m);
        }
        store.set("email_templates", Json.stringify(out));
    }

    public static Template find(List<Template> list, String name) {
        for (Template t : list) if (t.name().equals(name)) return t;
        return list.get(0);
    }

    /** Fills a template for one student (or with neutral wording when the email goes to many). Returns {subject, body}. */
    public static String[] build(Student s, boolean shared, Template t, int months) {
        Map<String, String> v = new HashMap<>();
        if (shared) {
            v.put("name", "Student"); v.put("email", ""); v.put("visa_expiry", "[visa expiry date]"); v.put("reminder_date", "");
            v.put("missing_documents", "[missing documents]"); v.put("passport_expiry", "[passport expiry date]");
        } else {
            List<String> missing = Util.missingDocuments(s);
            var reminder = Util.reminderDate(s.visaExpiry, months);
            v.put("name", s.name); v.put("email", s.email); v.put("visa_expiry", Util.dmy(s.visaExpiry));
            v.put("reminder_date", reminder == null ? "" : Util.fmtDMY(reminder));
            v.put("missing_documents", missing.isEmpty() ? "nothing, all documents received" : String.join(", ", missing));
            v.put("passport_expiry", Util.dmy(s.passportExpiry));
        }
        return new String[]{fill(t.subject(), v), fill(t.body(), v)};
    }

    private static String fill(String text, Map<String, String> v) {
        text = text.replace("{follow_up_date}", "");
        Matcher m = Pattern.compile("\\{(" + String.join("|", PLACEHOLDERS) + ")\\}").matcher(text);
        StringBuilder sb = new StringBuilder();
        while (m.find()) m.appendReplacement(sb, Matcher.quoteReplacement(v.getOrDefault(m.group(1), "")));
        m.appendTail(sb);
        return sb.toString();
    }

    /** Percent-encodes like Python's quote(): letters, digits and _.-~ stay, plus any characters in safe. */
    public static String quote(String s, String safe) {
        StringBuilder sb = new StringBuilder();
        for (byte b : s.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xff;
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_' || c == '.' || c == '-' || c == '~' || safe.indexOf(c) >= 0) sb.append((char) c);
            else sb.append('%').append(String.format("%02X", c));
        }
        return sb.toString();
    }

    public static List<String> parseAddresses(String text) {
        List<String> out = new ArrayList<>();
        for (String a : Util.nz(text).split("[,;\\s]+")) if (a.contains("@")) out.add(a);
        return out;
    }

    private static String query(String subject, String body) { return "subject=" + quote(subject, "") + "&body=" + quote(body, ""); }

    /** One email to everyone (in To or BCC). Long lists are split into several drafts. Returns the draft links. */
    public static List<String> sharedDrafts(List<Student> records, String field, List<String> cc, Template t, int months) {
        String[] sb = build(records.get(0), true, t, months);
        String extra = cc.isEmpty() ? "" : "&cc=" + quote(String.join(",", cc), "@,");
        String base = query(sb[0], sb[1]) + extra;
        List<List<String>> chunks = new ArrayList<>();
        List<String> cur = new ArrayList<>();
        for (Student r : records) {
            String a = r.email.trim();
            List<String> trial = new ArrayList<>(cur);
            trial.add(a);
            if (!cur.isEmpty() && base.length() + quote(String.join(",", trial), "@,").length() + 12 > 1800) { chunks.add(cur); cur = new ArrayList<>(List.of(a)); }
            else cur = trial;
        }
        if (!cur.isEmpty()) chunks.add(cur);
        List<String> urls = new ArrayList<>();
        for (List<String> c : chunks) {
            String joined = quote(String.join(",", c), "@,");
            urls.add(field.equals("to") ? "mailto:" + joined + "?" + base : "mailto:?" + base + "&bcc=" + joined);
        }
        return urls;
    }

    public static List<String> separateDrafts(List<Student> records, List<String> cc, Template t, int months) {
        List<String> urls = new ArrayList<>();
        String extra = cc.isEmpty() ? "" : "&cc=" + quote(String.join(",", cc), "@,");
        for (Student r : records) {
            String[] sb = build(r, false, t, months);
            urls.add("mailto:" + quote(r.email.trim(), "@") + "?" + query(sb[0], sb[1]) + extra);
        }
        return urls;
    }

    /** Opens the drafts in the user's email app, one after another. */
    public static void open(List<String> urls) { open(urls, null); }

    /** Opens the drafts in the user's email app, reporting the first launch error if any. */
    public static void open(List<String> urls, java.util.function.Consumer<String> onError) {
        open(urls, null, onError);
    }

    /** Opens the drafts in the user's email app, running onSuccess only when all drafts launch without error. */
    public static void open(List<String> urls, Runnable onSuccess, java.util.function.Consumer<String> onError) {
        new Thread(() -> {
            if (!Desktop.isDesktopSupported()) {
                if (onError != null) onError.accept("Opening an email app automatically isn't supported on this system.");
                return;
            }
            for (int i = 0; i < urls.size(); i++) {
                try {
                    if (i > 0) Thread.sleep(700);
                    if (Desktop.getDesktop().isSupported(Desktop.Action.MAIL)) Desktop.getDesktop().mail(new URI(urls.get(i)));
                    else Desktop.getDesktop().browse(new URI(urls.get(i)));
                } catch (Exception e) {
                    if (onError != null) {
                        String msg = e.getMessage();
                        onError.accept(msg == null || msg.isBlank() ? e.getClass().getSimpleName() : msg);
                    }
                    return;
                }
            }
            if (onSuccess != null) onSuccess.run();
        }, "open-drafts").start();
    }
}
