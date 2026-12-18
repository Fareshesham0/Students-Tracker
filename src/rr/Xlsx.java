package rr;

import org.w3c.dom.*;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.zip.*;

/** Reads .xlsx and .docx tables and writes .xlsx workbooks, using only what Java already includes. */
public final class Xlsx {
    private Xlsx() {}

    public record Sheet(String name, List<String> headers, List<List<Object>> rows, Set<Integer> dateColumns) {
        public Sheet(String name, List<String> headers, List<List<Object>> rows) { this(name, headers, rows, Set.of()); }
    }

    private static final String R_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";

    private static Document parse(byte[] data) throws Exception {
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(true);
        f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return f.newDocumentBuilder().parse(new ByteArrayInputStream(data));
    }

    private static final int MAX_ENTRY_BYTES = 50 * 1024 * 1024; // 50 MB safety cap

    private static byte[] entry(ZipFile z, String name) throws IOException {
        ZipEntry e = z.getEntry(name);
        if (e == null) return null;
        if (e.getSize() > MAX_ENTRY_BYTES) throw new IOException("The file is too large to import safely (over 50 MB).");
        try (InputStream in = z.getInputStream(e); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n, total = 0;
            while ((n = in.read(buf)) != -1) {
                total += n;
                if (total > MAX_ENTRY_BYTES) throw new IOException("The file is too large to import safely (over 50 MB).");
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }

    private static byte[] requireEntry(ZipFile z, String name, String label) throws IOException {
        byte[] data = entry(z, name);
        if (data == null) throw new IOException("This file isn't a valid " + label + " (missing " + name + ").");
        return data;
    }

    private static List<Element> kids(Node parent, String local) {
        List<Element> out = new ArrayList<>();
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling())
            if (n instanceof Element e && local.equals(e.getLocalName())) out.add(e);
        return out;
    }

    private static List<Element> all(Node parent, String local) {
        List<Element> out = new ArrayList<>();
        NodeList nl = parent instanceof Document d ? d.getElementsByTagNameNS("*", local) : ((Element) parent).getElementsByTagNameNS("*", local);
        for (int i = 0; i < nl.getLength(); i++) out.add((Element) nl.item(i));
        return out;
    }

    private static String text(Node n) {
        StringBuilder sb = new StringBuilder();
        for (Element t : all(n, "t")) sb.append(t.getTextContent());
        return sb.toString();
    }

    public static List<List<String>> readXlsx(Path path) throws Exception {
        try (ZipFile z = new ZipFile(path.toFile())) {
            Document wb = parse(requireEntry(z, "xl/workbook.xml", "Excel (.xlsx) file"));
            boolean date1904 = false;
            for (Element pr : all(wb, "workbookPr")) {
                String d1904 = pr.getAttribute("date1904");
                if ("1".equals(d1904) || "true".equalsIgnoreCase(d1904)) { date1904 = true; break; }
            }
            Document rels = parse(requireEntry(z, "xl/_rels/workbook.xml.rels", "Excel (.xlsx) file"));
            Map<String, String> relMap = new HashMap<>();
            for (Element r : all(rels, "Relationship")) relMap.put(r.getAttribute("Id"), r.getAttribute("Target"));
            List<Element> sheets = all(wb, "sheet");
            if (sheets.isEmpty()) return new ArrayList<>();
            String target = relMap.get(sheets.get(0).getAttributeNS(R_NS, "id"));
            if (target == null) throw new IOException("The workbook has no readable sheet.");
            while (target.startsWith("/")) target = target.substring(1);
            if (!target.startsWith("xl/")) target = "xl/" + target;
            List<String> strings = new ArrayList<>();
            byte[] ss = entry(z, "xl/sharedStrings.xml");
            if (ss != null) for (Element si : kids(parse(ss).getDocumentElement(), "si")) {
                StringBuilder sb = new StringBuilder();
                for (Node n = si.getFirstChild(); n != null; n = n.getNextSibling()) {
                    if (n instanceof Element e) {
                        if ("t".equals(e.getLocalName())) sb.append(e.getTextContent());
                        else if ("r".equals(e.getLocalName())) for (Element t : kids(e, "t")) sb.append(t.getTextContent());
                    }
                }
                strings.add(sb.toString());
            }
            Document sheet = parse(requireEntry(z, target, "Excel (.xlsx) file"));
            List<List<String>> rows = new ArrayList<>();
            for (Element row : all(sheet, "row")) {
                List<String> vals = new ArrayList<>();
                for (Element c : kids(row, "c")) {
                    String ref = c.getAttribute("r");
                    int col = 0;
                    for (int i = 0; i < ref.length() && Character.isLetter(ref.charAt(i)); i++) {
                        col = col * 26 + (Character.toUpperCase(ref.charAt(i)) - 64);
                        if (col > 16384) throw new IOException("Spreadsheet has too many columns (exceeds Excel maximum XFD).");
                    }
                    if (col == 0) col = vals.size() + 1;
                    if (col > 16384) throw new IOException("Spreadsheet has too many columns (exceeds Excel maximum XFD).");
                    while (vals.size() < col) vals.add("");
                    String type = c.getAttribute("t");
                    String value = "";
                    List<Element> v = kids(c, "v");
                    if (type.equals("inlineStr")) value = text(c);
                    else if (!v.isEmpty()) {
                        value = v.get(0).getTextContent();
                        if (type.equals("s") && !value.isEmpty()) { int idx = Integer.parseInt(value.trim()); value = idx < strings.size() ? strings.get(idx) : ""; }
                        else if (date1904 && type.isEmpty() && value.matches("\\d+(\\.\\d+)?")) {
                            try {
                                double serial = Double.parseDouble(value);
                                if (serial > 20000 && serial < 78538) value = String.valueOf((long) serial + 1462L);
                            } catch (NumberFormatException ignored) { }
                        }
                    }
                    vals.set(col - 1, value);
                }
                rows.add(vals);
            }
            return rows;
        }
    }

    public static List<List<String>> readDocx(Path path) throws Exception {
        try (ZipFile z = new ZipFile(path.toFile())) {
            Document doc = parse(requireEntry(z, "word/document.xml", "Word (.docx) file"));
            List<Element> tables = all(doc, "tbl");
            if (!tables.isEmpty()) {
                List<List<String>> rows = new ArrayList<>();
                for (Element tr : kids(tables.get(0), "tr")) {
                    List<String> cells = new ArrayList<>();
                    for (Element tc : kids(tr, "tc")) {
                        List<String> parts = new ArrayList<>();
                        for (Element t : all(tc, "t")) parts.add(t.getTextContent());
                        cells.add(String.join(" ", parts).trim());
                    }
                    rows.add(cells);
                }
                return rows;
            }
            List<List<String>> parsed = new ArrayList<>();
            for (Element p : all(doc, "p")) {
                List<String> parts = new ArrayList<>();
                for (Element t : all(p, "t")) parts.add(t.getTextContent());
                String[] cut = String.join(" ", parts).trim().split("\\s*[|\\t]\\s*");
                if (cut.length > 1) parsed.add(new ArrayList<>(Arrays.asList(cut)));
            }
            return parsed;
        }
    }

    // ---------------- writing ----------------
    private static String esc(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) {
            switch (c) {
                case '&' -> sb.append("&amp;"); case '<' -> sb.append("&lt;"); case '>' -> sb.append("&gt;");
                case '"' -> sb.append("&quot;");
                default -> { if (c >= 0x20 || c == '\n' || c == '\t' || c == '\r') sb.append(c); }
            }
        }
        return sb.toString();
    }

    private static String colName(int n) {
        StringBuilder r = new StringBuilder();
        while (n > 0) { n--; r.insert(0, (char) ('A' + n % 26)); n /= 26; }
        return r.toString();
    }

    private static String sheetXml(Sheet sh) {
        List<Double> widths = new ArrayList<>();
        for (int i = 0; i < sh.headers().size(); i++) {
            int longest = sh.headers().get(i).length();
            for (List<Object> row : sh.rows()) if (i < row.size() && row.get(i) != null) longest = Math.max(longest, String.valueOf(row.get(i)).length());
            widths.add((double) Math.min(Math.max(longest + 3, 14), 56));
        }
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">");
        sb.append("<sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews><sheetFormatPr defaultRowHeight=\"20\"/><cols>");
        for (int i = 0; i < widths.size(); i++) sb.append("<col min=\"").append(i + 1).append("\" max=\"").append(i + 1).append("\" width=\"").append(widths.get(i)).append("\" customWidth=\"1\"/>");
        sb.append("</cols><sheetData><row r=\"1\" ht=\"24\" customHeight=\"1\">");
        for (int i = 0; i < sh.headers().size(); i++)
            sb.append("<c r=\"").append(colName(i + 1)).append("1\" s=\"2\" t=\"inlineStr\"><is><t xml:space=\"preserve\">").append(esc(sh.headers().get(i))).append("</t></is></c>");
        sb.append("</row>");
        int rn = 2;
        for (List<Object> row : sh.rows()) {
            sb.append("<row r=\"").append(rn).append("\">");
            for (int i = 0; i < row.size(); i++) {
                String ref = colName(i + 1) + rn;
                Object v = row.get(i);
                String s = v == null ? "" : String.valueOf(v);
                if (sh.dateColumns().contains(i) && !s.isEmpty()) {
                    LocalDate d = Util.asDate(s);
                    if (d != null) { sb.append("<c r=\"").append(ref).append("\" s=\"1\"><v>").append(d.toEpochDay() + 25569).append("</v></c>"); continue; }
                }
                if (v instanceof Number) sb.append("<c r=\"").append(ref).append("\"><v>").append(s).append("</v></c>");
                else if (s.isEmpty()) sb.append("<c r=\"").append(ref).append("\"/>");
                else sb.append("<c r=\"").append(ref).append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">").append(esc(Util.safeCell(s))).append("</t></is></c>");
            }
            sb.append("</row>");
            rn++;
        }
        sb.append("</sheetData>");
        if (!sh.headers().isEmpty()) sb.append("<autoFilter ref=\"A1:").append(colName(sh.headers().size())).append(sh.rows().size() + 1).append("\"/>");
        sb.append("<pageMargins left=\"0.25\" right=\"0.25\" top=\"0.5\" bottom=\"0.5\" header=\"0.2\" footer=\"0.2\"/></worksheet>");
        return sb.toString();
    }

    public static void writeWorkbook(Path path, List<Sheet> sheets) throws IOException {
        String styles = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
            + "<numFmts count=\"1\"><numFmt numFmtId=\"164\" formatCode=\"dd/mm/yyyy\"/></numFmts>"
            + "<fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font><font><b/><color rgb=\"FFFFFFFF\"/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>"
            + "<fills count=\"3\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill><fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF315B7D\"/><bgColor indexed=\"64\"/></patternFill></fill></fills>"
            + "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>"
            + "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>"
            + "<cellXfs count=\"3\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/><xf numFmtId=\"164\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\"/><xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"0\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\"/></cellXfs>"
            + "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles></styleSheet>";
        List<String> names = new ArrayList<>();
        Set<String> used = new HashSet<>();
        int number = 1;
        for (Sheet sh : sheets) {
            String name = sh.name().replaceAll("[\\[\\]:*?/\\\\]", "").trim();
            if (name.length() > 31) name = name.substring(0, 31);
            if (name.isEmpty()) name = "Sheet" + number;
            String base = name;
            int c = 2;
            while (!used.add(name.toLowerCase(Locale.ROOT))) name = (base.length() > 28 ? base.substring(0, 28) : base) + "_" + c++;
            names.add(name);
            number++;
        }
        StringBuilder overrides = new StringBuilder(), entries = new StringBuilder(), relsSb = new StringBuilder();
        for (int i = 1; i <= sheets.size(); i++) {
            overrides.append("<Override PartName=\"/xl/worksheets/sheet").append(i).append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>");
            entries.append("<sheet name=\"").append(esc(names.get(i - 1))).append("\" sheetId=\"").append(i).append("\" r:id=\"rId").append(i).append("\"/>");
            relsSb.append("<Relationship Id=\"rId").append(i).append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet").append(i).append(".xml\"/>");
        }
        String contentTypes = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>" + overrides + "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/></Types>";
        String workbook = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"" + R_NS + "\"><sheets>" + entries + "</sheets></workbook>";
        String rootRels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>";
        String wbRels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" + relsSb + "<Relationship Id=\"rId" + (sheets.size() + 1) + "\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/></Relationships>";
        Path tmp = path.resolveSibling(path.getFileName() + ".tmp");
        try {
            try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(tmp))) {
                put(zip, "[Content_Types].xml", contentTypes);
                put(zip, "_rels/.rels", rootRels);
                put(zip, "xl/workbook.xml", workbook);
                put(zip, "xl/_rels/workbook.xml.rels", wbRels);
                for (int i = 0; i < sheets.size(); i++) put(zip, "xl/worksheets/sheet" + (i + 1) + ".xml", sheetXml(sheets.get(i)));
                put(zip, "xl/styles.xml", styles);
            }
            try { Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException e) { Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING); }
        } catch (IOException | RuntimeException e) {
            try { Files.deleteIfExists(tmp); } catch (IOException ignored) { }
            throw e;
        }
    }

    private static void put(ZipOutputStream z, String name, String content) throws IOException {
        z.putNextEntry(new ZipEntry(name));
        z.write(content.getBytes(StandardCharsets.UTF_8));
        z.closeEntry();
    }
}
