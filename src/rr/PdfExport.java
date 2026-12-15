package rr;

import javax.imageio.*;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.List;

/** Saves the dashboard as a clean A4 landscape PDF for presenting. No outside libraries: pages are drawn as sharp images. */
public final class PdfExport {
    private PdfExport() {}

    private static final int W = 2339, H = 1654, M = 90;     // A4 landscape at 200 dpi
    private static final Color BG = Color.WHITE, INK = new Color(0x24, 0x37, 0x46), MUTED = new Color(0x61, 0x74, 0x85), LINE = new Color(0xd8, 0xe1, 0xe7),
        PANEL = new Color(0xf4, 0xf7, 0xf9), PRIMARY = new Color(0x3f, 0x7a, 0x8c), TEAL = new Color(0x4f, 0x8a, 0x9c), GREEN = new Color(0x4c, 0x9a, 0x6a),
        AMBER = new Color(0xc8, 0x92, 0x2e), PURPLE = new Color(0x7a, 0x69, 0xa8), RED = new Color(0xc2, 0x5a, 0x64), BROWN = new Color(0xb8, 0x7e, 0x5a), GREY = new Color(0x9a, 0xa9, 0xb5);
    private static final Color[] COUNTRY = {TEAL, GREEN, AMBER, PURPLE, RED, new Color(0x5c, 0x85, 0xb5), BROWN, new Color(0x7f, 0x9a, 0x6b)};

    private static Font font(int style, int px) {
        for (String n : new String[]{"Segoe UI", "Calibri", "Arial", "SansSerif"}) {
            Font f = new Font(n, style, px);
            if (f.getFamily().equalsIgnoreCase(n) || n.equals("SansSerif")) return f;
        }
        return new Font("SansSerif", style, px);
    }

    private record Up(LocalDate date, String name, String country, String status, String study) {}

    /** Everything the pages show, computed from the student list and today's date. */
    private static final class Data {
        LocalDate today = LocalDate.now();
        String uniName;
        BufferedImage uniLogo;
        List<Student> active = new ArrayList<>();
        List<Util.CountryCount> groups, named = new ArrayList<>();
        int emailDue, submitted, passports, soon, ready;
        int[] statusCounts = new int[6]; // Not yet, Collected, Submitted to EMGS, EMGS request passport, On hold (EMGS issue), Renewal done
        int[] studyCounts = new int[Util.STUDY_STATUSES.length];
        List<Student> archivedFinished = new ArrayList<>();
        List<int[]> months = new ArrayList<>();
        int monthTotal;
        List<Up> ups = new ArrayList<>();

        Data(Store store) {
            uniName = store.uniName();
            Path lp = store.uniLogoPath();
            if (lp != null) {
                try { uniLogo = ImageIO.read(lp.toFile()); } catch (Exception ignored) { }
            }
            int reminderMonths = store.reminderMonths();
            for (Student s : store.active()) active.add(s);
            List<String> raw = new ArrayList<>();
            for (Student s : active) raw.add(s.country);
            groups = Util.countryCounts(raw);
            for (Util.CountryCount g : groups) if (!g.label().equals("Not set")) named.add(g);
            for (Student s : active) {
                if (Util.emailDue(s, reminderMonths, today)) emailDue++;
                if (!Util.finished(s) && Util.isSubmitted(s.renewalStatus)) submitted++;
                if (Util.passportSoon(s, today)) passports++;
                if (Util.visaSoon(s, today)) soon++;
                if (Util.readyToStart(s, reminderMonths, today)) ready++;
                switch (s.renewalStatus) {
                    case "Not yet" -> statusCounts[0]++;
                    case "Collected" -> statusCounts[1]++;
                    case "Submitted to EMGS" -> statusCounts[2]++;
                    case "EMGS request passport" -> statusCounts[3]++;
                    case "On hold (EMGS issue)", "EMGS issue" -> statusCounts[4]++;
                    case "Done" -> statusCounts[5]++;
                    default -> statusCounts[0]++;
                }
            }
            for (Student s : store.all()) {                  // study status counts everyone, archived students too
                int sidx = Arrays.asList(Util.STUDY_STATUSES).indexOf(s.studyStatus);
                studyCounts[sidx < 0 ? 0 : sidx]++;
                if (s.archived && Util.finished(s)) archivedFinished.add(s);
            }
            int y = today.getYear(), m = today.getMonthValue();
            for (int i = 0; i < 12; i++) { months.add(new int[]{y, m, 0}); if (++m > 12) { m = 1; y++; } }
            List<Student> listed = new ArrayList<>(active);
            listed.addAll(archivedFinished);                  // Completed / Quitted students always appear in the table
            for (Student s : listed) {
                LocalDate e = Util.asDate(s.visaExpiry);
                boolean done = Util.complete(s), fin = Util.finished(s);
                if (e != null && !done && !fin && !s.archived) for (int[] mm : months) if (mm[0] == e.getYear() && mm[1] == e.getMonthValue()) { mm[2]++; monthTotal++; }
                if (done && !fin) continue;                       // finished renewals are not listed
                if (!fin && e == null) continue;                        // no visa date to show
                ups.add(new Up(e, s.name, Util.cleanCountry(s.country), s.renewalStatus, s.studyStatus.isEmpty() ? "In Study" : s.studyStatus));
            }
            ups.sort(Comparator.comparing(Up::date, Comparator.nullsLast(Comparator.<LocalDate>naturalOrder())).thenComparing(u -> Util.lower(u.name())));
        }
    }

    /** Builds the pages and writes the PDF. Throws IOException if the file can't be saved. */
    public static void export(Store store, Path target) throws IOException {
        Data d = new Data(store);
        int perPage = 16, tablePages = Math.max(1, (d.ups.size() + perPage - 1) / perPage), total = 1 + tablePages;
        List<byte[]> pages = new ArrayList<>();                  // each page is compressed as soon as it is drawn, so long lists stay light
        for (int i = 0; i < total; i++) {
            BufferedImage img = i == 0 ? summaryPage(d) : upcomingPage(d, i - 1, perPage);
            footer(img, d, i + 1, total);
            pages.add(jpeg(img));
            img.flush();
        }
        writePdf(target, pages);
    }

    // ------------------------------------------------------------ drawing helpers
    private static Graphics2D g(BufferedImage img) {
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        return g;
    }

    private static BufferedImage blank() {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = g(img);
        g.setColor(BG); g.fillRect(0, 0, W, H);
        g.dispose();
        return img;
    }

    private static void text(Graphics2D g, String s, int x, int y, Font f, Color c) { g.setFont(f); g.setColor(c); g.drawString(s, x, y); }

    private static void textRight(Graphics2D g, String s, int xRight, int y, Font f, Color c) {
        g.setFont(f); g.setColor(c); g.drawString(s, xRight - g.getFontMetrics().stringWidth(s), y);
    }

    private static String fit(Graphics2D g, String s, Font f, int maxW) {
        g.setFont(f);
        if (g.getFontMetrics().stringWidth(s) <= maxW) return s;
        while (s.length() > 2 && g.getFontMetrics().stringWidth(s + "…") > maxW) s = s.substring(0, s.length() - 1);
        return s + "…";
    }

    private static void panel(Graphics2D g, int x, int y, int w, int h, String title, String right) {
        g.setColor(BG); g.fill(new RoundRectangle2D.Double(x, y, w, h, 18, 18));
        g.setColor(LINE); g.setStroke(new BasicStroke(2f)); g.draw(new RoundRectangle2D.Double(x, y, w, h, 18, 18));
        text(g, title, x + 36, y + 62, font(Font.BOLD, 36), INK);
        if (right != null) textRight(g, right, x + w - 36, y + 60, font(Font.PLAIN, 26), MUTED);
    }

    private static void header(Graphics2D g, Data d, String title, String sub) {
        if (d.uniLogo != null) {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(d.uniLogo, M, 60, 110, 110, null);
        } else {
            g.drawImage(Images.logo(110), M, 60, null);
        }
        text(g, title, M + 140, 112, font(Font.BOLD, 58), INK);
        text(g, sub, M + 142, 160, font(Font.PLAIN, 28), MUTED);
        g.setColor(PRIMARY); g.fillRect(M, 196, W - 2 * M, 5);
    }

    private static void footer(BufferedImage img, Data d, int page, int pages) {
        Graphics2D g = g(img);
        text(g, "Students Tracker  ·  " + Util.fmtLong(d.today), M, H - 44, font(Font.PLAIN, 24), MUTED);
        textRight(g, "Page " + page + " of " + pages, W - M, H - 44, font(Font.PLAIN, 24), MUTED);
        g.dispose();
    }

    // ------------------------------------------------------------ page 1: the summary
    private static BufferedImage summaryPage(Data d) {
        BufferedImage img = blank();
        Graphics2D g = g(img);
        String title = d.uniName.isEmpty() ? "Students Tracker" : d.uniName + " — Students Tracker";
        header(g, d, title, "Summary as of " + Util.fmtLong(d.today));

        // KPI cards
        String[] labels = {"Active students", "Countries", "Visa emails to send", "Submitted to EMGS", "Passports expiring"};
        String[] values = {"" + d.active.size(), "" + d.named.size(), "" + d.emailDue, "" + d.submitted, "" + d.passports};
        String[] notes = {"in the list", d.named.isEmpty() ? "none added yet" : "most: " + d.named.get(0).label() + " (" + d.named.get(0).count() + ")", d.emailDue > 0 ? "to send now" : "nothing to send",
            d.submitted > 0 ? "with EMGS" : "none submitted", d.passports > 0 ? "within 6 months" : "none soon"};
        Color[] accent = {PRIMARY, GREEN, AMBER, PURPLE, BROWN};
        int gap = 26, cw = (W - 2 * M - 4 * gap) / 5, cy = 236, ch = 200;
        for (int i = 0; i < 5; i++) {
            int x = M + i * (cw + gap);
            g.setColor(PANEL); g.fill(new RoundRectangle2D.Double(x, cy, cw, ch, 16, 16));
            g.setColor(accent[i]); g.fillRoundRect(x, cy, 10, ch, 6, 6);
            text(g, labels[i], x + 34, cy + 52, font(Font.PLAIN, 26), MUTED);
            text(g, values[i], x + 34, cy + 128, font(Font.BOLD, 74), INK);
            text(g, fit(g, notes[i], font(Font.PLAIN, 24), cw - 50), x + 34, cy + 172, font(Font.PLAIN, 24), MUTED);
        }

        // country bars (left)
        int py = 470, ph = H - py - 100, lw = d.groups.size() > 16 ? 1260 : 1060;
        panel(g, M, py, lw, ph, "Students by country", d.active.size() + " students · " + d.named.size() + " countries");
        List<Util.CountryCount> list = new ArrayList<>(d.groups);   // every country is shown, none are grouped
        int top = 1; for (Util.CountryCount c : list) top = Math.max(top, c.count());
        int cols = list.size() > 16 ? 2 : 1, perCol = (list.size() + cols - 1) / Math.max(1, cols);
        int areaH = ph - 120, rowH = Math.min(96, areaH / Math.max(1, perCol)), ry = py + 100;
        int colW = (lw - 72) / cols, labelW = cols == 1 ? 300 : 210, barMax = colW - labelW - (cols == 1 ? 250 : 170);
        int fpx = rowH >= 80 ? 30 : rowH >= 60 ? 27 : 24, barH = Math.max(18, (int) (rowH * 0.42));
        for (int i = 0; i < list.size(); i++) {
            Util.CountryCount c = list.get(i);
            int col = i / perCol, row = i % perCol, x0 = M + 36 + col * colW;
            int y = ry + row * rowH, mid = y + rowH / 2;
            text(g, fit(g, c.label(), font(Font.PLAIN, fpx), labelW - 16), x0, mid + fpx / 3, font(Font.PLAIN, fpx), INK);
            g.setColor(c.label().equals("Not set") ? GREY : COUNTRY[i % COUNTRY.length]);
            int len = Math.max(10, barMax * c.count() / top);
            g.fill(new RoundRectangle2D.Double(x0 + labelW, mid - barH / 2.0, len, barH, 10, 10));
            text(g, c.count() + "   " + Math.round(100.0 * c.count() / Math.max(1, d.active.size())) + "%", x0 + labelW + len + 16, mid + fpx / 3, font(Font.BOLD, fpx), INK);
        }
        if (list.isEmpty()) text(g, "No students added yet.", M + 36, ry + 40, font(Font.PLAIN, 30), MUTED);

        // progress (top right — exact same 6 stages & counts as Dashboard and Global)
        int rx = M + lw + 30, rw = W - M - rx, ph1 = 445;
        panel(g, rx, py, rw, ph1, "Application status", null);
        Color[] sc = {GREY, TEAL, PURPLE, BROWN, RED, GREEN};
        int totalStatus = 0; for (int n : d.statusCounts) totalStatus += n;
        int bx = rx + 36, bw = rw - 72, by = py + 86;
        if (totalStatus > 0) {
            int x0 = bx;
            for (int i = 0; i < d.statusCounts.length; i++) {
                int w = (int) Math.round((double) bw * d.statusCounts[i] / totalStatus);
                if (i == d.statusCounts.length - 1) w = bx + bw - x0;
                g.setColor(sc[i]); g.fillRect(x0, by, Math.max(0, w - 3), 30);
                x0 += w;
            }
        } else { g.setColor(LINE); g.fillRect(bx, by, bw, 30); }
        String[] names = {"Not yet", "Documents collected", "Submitted to EMGS", "EMGS request passport", "On hold (EMGS issue)", "Renewal done"};
        for (int i = 0; i < names.length; i++) {
            int y = by + 80 + i * 50;
            g.setColor(sc[i]); g.fillOval(bx, y - 20, 22, 22);
            text(g, names[i], bx + 40, y, font(Font.PLAIN, 28), INK);
            textRight(g, "" + d.statusCounts[i], bx + bw, y, font(Font.BOLD, 28), INK);
        }

        // study status (middle right — clean 2-column grid with full readable labels)
        int sy = py + ph1 + 24, sh = 295;
        panel(g, rx, sy, rw, sh, "Study status", "all students, archived too");
        Color[] stc = {TEAL, AMBER, AMBER, TEAL, AMBER, GREEN, RED};
        String[] stn = {"In Study", "Defer (NonMC)", "Deferred (UnReg)", "VIVA (PG)", "Extended VIVA (PG)", "Study Completed", "Quitted"};
        int sCols = 2, sGapX = 18, sGapY = 10;
        int tileW = (rw - 72 - sGapX) / sCols;
        int tileH = 42;
        int sStartY = sy + 78;
        for (int i = 0; i < stn.length; i++) {
            int col = i / 4, row = i % 4;
            int tx = rx + 36 + col * (tileW + sGapX);
            int ty = sStartY + row * (tileH + sGapY);
            g.setColor(PANEL);
            g.fill(new RoundRectangle2D.Double(tx, ty, tileW, tileH, 10, 10));
            g.setColor(stc[i]);
            g.fillRoundRect(tx, ty, 8, tileH, 6, 6);
            text(g, fit(g, stn[i], font(Font.PLAIN, 24), tileW - 105), tx + 22, ty + 29, font(Font.PLAIN, 24), INK);
            textRight(g, "" + d.studyCounts[i], tx + tileW - 18, ty + 31, font(Font.BOLD, 28), INK);
        }

        // months (bottom right)
        int my = sy + sh + 24, mh = py + ph - my;
        panel(g, rx, my, rw, mh, "Visa expiries by month", d.monthTotal + " expiring in the next 12 months");
        int top2 = 1; for (int[] m : d.months) top2 = Math.max(top2, m[2]);
        int slot = (rw - 40) / 12, base = my + mh - 90, chartH = base - (my + 130);
        for (int i = 0; i < 12; i++) {
            int[] m = d.months.get(i);
            int x0 = rx + 20 + i * slot, barW = Math.min(60, (int) (slot * 0.62)), bx0 = x0 + (slot - barW) / 2, mid = x0 + slot / 2;
            if (m[2] > 0) {
                int bh = Math.max(14, chartH * m[2] / top2);
                g.setColor(i < 2 ? RED : i < 5 ? AMBER : TEAL);
                g.fill(new RoundRectangle2D.Double(bx0, base - bh, barW, bh, 10, 10));
                String n = "" + m[2];
                g.setFont(font(Font.BOLD, 28)); g.setColor(INK);
                g.drawString(n, mid - g.getFontMetrics().stringWidth(n) / 2, base - bh - 12);
            } else { g.setColor(LINE); g.fillRect(bx0, base - 4, barW, 4); }
            String lab = Util.MONTHS[m[1] - 1].substring(0, 3);
            Font lf = font(i == 0 ? Font.BOLD : Font.PLAIN, 26);
            g.setFont(lf);
            int lwid = g.getFontMetrics().stringWidth(lab);
            if (i == 0) { g.setColor(PRIMARY); g.fill(new RoundRectangle2D.Double(mid - lwid / 2.0 - 12, base + 12, lwid + 24, 40, 40, 40)); g.setColor(Color.WHITE); }
            else g.setColor(MUTED);
            g.drawString(lab, mid - lwid / 2, base + 42);
            if (i == 0 || m[1] == 1) { String yr = "" + m[0]; g.setFont(font(Font.PLAIN, 22)); g.setColor(MUTED); g.drawString(yr, mid - g.getFontMetrics().stringWidth(yr) / 2, base + 76); }
        }
        g.dispose();
        return img;
    }

    // ------------------------------------------------------------ page 2+: upcoming expiries and what needs doing
    private static BufferedImage upcomingPage(Data d, int page, int perPage) {
        BufferedImage img = blank();
        Graphics2D g = g(img);
        header(g, d, "Next visa expiries", d.ups.isEmpty() ? "No upcoming visa dates" : Util.plural(d.ups.size(), "student") + " listed, soonest visa date first");
        int tx = M, ty = 236, tw = 1560;
        // table header
        g.setColor(PANEL); g.fillRect(tx, ty, tw, 64);
        Font hf = font(Font.BOLD, 26);
        text(g, "Student", tx + 24, ty + 42, hf, MUTED); text(g, "Country", tx + 410, ty + 42, hf, MUTED); text(g, "Visa expiry", tx + 680, ty + 42, hf, MUTED);
        text(g, "Days left", tx + 900, ty + 42, hf, MUTED); text(g, "Study", tx + 1050, ty + 42, hf, MUTED); text(g, "Renewal", tx + 1210, ty + 42, hf, MUTED);
        int from = page * perPage, to = Math.min(d.ups.size(), from + perPage), rh = 72;
        for (int i = from; i < to; i++) {
            Up u = d.ups.get(i);
            int y = ty + 64 + (i - from) * rh, base = y + 48;
            if ((i - from) % 2 == 1) { g.setColor(new Color(0xfa, 0xfc, 0xfd)); g.fillRect(tx, y, tw, rh); }
            long days = u.date() == null ? 9999 : ChronoUnit.DAYS.between(d.today, u.date());
            Color dc = days <= 30 ? RED : days <= 90 ? AMBER : MUTED;
            text(g, fit(g, u.name(), font(Font.BOLD, 30), 360), tx + 24, base, font(Font.BOLD, 30), INK);
            text(g, fit(g, u.country().isEmpty() ? "Not set" : u.country(), font(Font.PLAIN, 28), 250), tx + 410, base, font(Font.PLAIN, 28), INK);
            text(g, u.date() == null ? "Not set" : Util.fmtDMY(u.date()), tx + 680, base, font(Font.PLAIN, 28), INK);
            text(g, u.date() == null ? "-" : days < 0 ? "expired" : days == 0 ? "today" : days + (days == 1 ? " day" : " days"), tx + 900, base, font(Font.BOLD, 28), dc);
            text(g, fit(g, u.study(), font(Font.PLAIN, 26), 150), tx + 1050, base, font(Font.PLAIN, 26), u.study().startsWith("Defer") ? AMBER : u.study().equals("Study Completed") ? GREEN : u.study().equals("Quitted") ? RED : INK);
            text(g, fit(g, u.status(), font(Font.PLAIN, 26), 330), tx + 1210, base, font(Font.PLAIN, 26), MUTED);
            g.setColor(LINE); g.fillRect(tx, y + rh - 1, tw, 2);
        }
        if (d.ups.isEmpty()) text(g, "Nothing to show yet. Add visa expiry dates to your students.", tx + 24, ty + 130, font(Font.PLAIN, 30), MUTED);

        // what needs doing (first page only)
        int rx = tx + tw + 40, rw = W - M - rx;
        if (page == 0) {
            panel(g, rx, ty, rw, 640, "What needs doing", null);
            String[][] rows = {{"Visa emails to send", "" + d.emailDue}, {"Visa expired or within 30 days", "" + d.soon},
                {"Submitted to EMGS", "" + d.submitted}, {"Passports expiring in 6 months", "" + d.passports}, {"Ready to start renewal", "" + d.ready}};
            Color[] cc = {AMBER, RED, RED, BROWN, PRIMARY};
            for (int i = 0; i < rows.length; i++) {
                int y = ty + 130 + i * 90;
                g.setColor(cc[i]); g.fillRoundRect(rx + 36, y - 40, 10, 58, 6, 6);
                text(g, fit(g, rows[i][0], font(Font.PLAIN, 28), rw - 130), rx + 66, y, font(Font.PLAIN, 28), INK);
                textRight(g, rows[i][1], rx + rw - 36, y + 4, font(Font.BOLD, 44), INK);
            }
        }
        g.dispose();
        return img;
    }

    // ------------------------------------------------------------ minimal PDF writer
    private static byte[] jpeg(BufferedImage img) throws IOException {
        ImageWriter w = ImageIO.getImageWritersByFormatName("jpeg").next();
        ImageWriteParam p = w.getDefaultWriteParam();
        p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        p.setCompressionQuality(0.93f);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream out = new MemoryCacheImageOutputStream(bos)) {
            w.setOutput(out);
            w.write(null, new IIOImage(img, null, null), p);
        } finally { w.dispose(); }
        return bos.toByteArray();
    }

    private static void writePdf(Path target, List<byte[]> pages) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        List<Integer> offsets = new ArrayList<>();
        int n = pages.size();
        // objects: 1 catalog, 2 pages, then per page: page, content, image
        write(out, "%PDF-1.4\n");
        offsets.add(out.size()); write(out, "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");
        StringBuilder kids = new StringBuilder();
        for (int i = 0; i < n; i++) kids.append(3 + i * 3).append(" 0 R ");
        offsets.add(out.size()); write(out, "2 0 obj\n<< /Type /Pages /Kids [" + kids + "] /Count " + n + " >>\nendobj\n");
        for (int i = 0; i < n; i++) {
            int pageObj = 3 + i * 3, contentObj = pageObj + 1, imageObj = pageObj + 2;
            offsets.add(out.size());
            write(out, pageObj + " 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 842 595] /Resources << /XObject << /Im0 " + imageObj + " 0 R >> >> /Contents " + contentObj + " 0 R >>\nendobj\n");
            String content = "q 842 0 0 595 0 0 cm /Im0 Do Q";
            offsets.add(out.size());
            write(out, contentObj + " 0 obj\n<< /Length " + content.length() + " >>\nstream\n" + content + "\nendstream\nendobj\n");
            byte[] jpg = pages.get(i);
            offsets.add(out.size());
            write(out, imageObj + " 0 obj\n<< /Type /XObject /Subtype /Image /Width " + W + " /Height " + H + " /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length " + jpg.length + " >>\nstream\n");
            out.write(jpg);
            write(out, "\nendstream\nendobj\n");
        }
        int xref = out.size();
        write(out, "xref\n0 " + (offsets.size() + 1) + "\n0000000000 65535 f \n");
        for (int off : offsets) write(out, String.format("%010d 00000 n \n", off));
        write(out, "trailer\n<< /Size " + (offsets.size() + 1) + " /Root 1 0 R >>\nstartxref\n" + xref + "\n%%EOF\n");
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
        Files.write(tmp, out.toByteArray());
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
    }

    private static void write(ByteArrayOutputStream out, String s) { byte[] b = s.getBytes(StandardCharsets.ISO_8859_1); out.write(b, 0, b.length); }
}
