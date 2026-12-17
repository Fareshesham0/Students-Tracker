package rr;

import java.util.*;

/** Tiny JSON reader/writer so the app needs no outside libraries. */
public final class Json {
    private Json() {}

    public static Object parse(String text) {
        P p = new P(text);
        p.ws();
        Object v = p.value();
        p.ws();
        if (p.i < p.s.length()) throw new IllegalArgumentException("Unexpected text after JSON");
        return v;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> asMap(Object o) { return o instanceof Map ? (Map<String, Object>) o : new LinkedHashMap<>(); }

    @SuppressWarnings("unchecked")
    public static List<Object> asList(Object o) { return o instanceof List ? (List<Object>) o : new ArrayList<>(); }

    public static String str(Object o) { return o == null ? "" : (o instanceof Double d && d == Math.rint(d) ? String.valueOf(d.longValue()) : String.valueOf(o)); }

    public static String stringify(Object o) {
        StringBuilder sb = new StringBuilder();
        write(sb, o, 0);
        return sb.toString();
    }

    private static void write(StringBuilder sb, Object o, int depth) {
        if (o == null) { sb.append("null"); }
        else if (o instanceof String s) { quote(sb, s); }
        else if (o instanceof Boolean || o instanceof Integer || o instanceof Long) { sb.append(o); }
        else if (o instanceof Number n) { sb.append(n.doubleValue() == Math.rint(n.doubleValue()) ? String.valueOf(n.longValue()) : String.valueOf(n)); }
        else if (o instanceof Map<?, ?> m) {
            if (m.isEmpty()) { sb.append("{}"); return; }
            sb.append("{\n");
            int n = 0;
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (n++ > 0) sb.append(",\n");
                indent(sb, depth + 1);
                quote(sb, String.valueOf(e.getKey()));
                sb.append(": ");
                write(sb, e.getValue(), depth + 1);
            }
            sb.append('\n');
            indent(sb, depth);
            sb.append('}');
        } else if (o instanceof List<?> l) {
            if (l.isEmpty()) { sb.append("[]"); return; }
            sb.append("[\n");
            int n = 0;
            for (Object e : l) {
                if (n++ > 0) sb.append(",\n");
                indent(sb, depth + 1);
                write(sb, e, depth + 1);
            }
            sb.append('\n');
            indent(sb, depth);
            sb.append(']');
        } else { quote(sb, String.valueOf(o)); }
    }

    private static void indent(StringBuilder sb, int d) { for (int i = 0; i < d; i++) sb.append("  "); }

    private static void quote(StringBuilder sb, String s) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (i + 1 < s.length() && Character.isLowSurrogate(s.charAt(i + 1))) {
                    sb.append(c).append(s.charAt(++i));
                } else {
                    sb.append('\uFFFD');
                }
                continue;
            }
            if (Character.isLowSurrogate(c)) {
                sb.append('\uFFFD');
                continue;
            }
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> { if (c < 0x20) sb.append(String.format("\\u%04x", (int) c)); else sb.append(c); }
            }
        }
        sb.append('"');
    }

    private static final int MAX_DEPTH = 64;

    private static final class P {
        final String s;
        int i;
        int depth;
        P(String s) { this.s = s.startsWith("﻿") ? s.substring(1) : s; }

        void ws() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }

        Object value() {
            if (i >= s.length()) throw new IllegalArgumentException("Unexpected end of JSON");
            char c = s.charAt(i);
            if (c == '{') return object();
            if (c == '[') return array();
            if (c == '"') return string();
            if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
            if (s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
            if (s.startsWith("null", i)) { i += 4; return null; }
            int st = i;
            while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) i++;
            if (st == i) throw new IllegalArgumentException("Bad JSON at position " + i);
            String num = s.substring(st, i);
            try { return Long.parseLong(num); } catch (NumberFormatException e) { return Double.parseDouble(num); }
        }

        Map<String, Object> object() {
            if (++depth > MAX_DEPTH) throw new IllegalArgumentException("JSON nesting is too deep");
            try {
                Map<String, Object> m = new LinkedHashMap<>();
                i++;
                ws();
                if (s.charAt(i) == '}') { i++; return m; }
                while (true) {
                    ws();
                    String k = string();
                    ws();
                    if (s.charAt(i++) != ':') throw new IllegalArgumentException("Expected ':'");
                    ws();
                    m.put(k, value());
                    ws();
                    char c = s.charAt(i++);
                    if (c == '}') return m;
                    if (c != ',') throw new IllegalArgumentException("Expected ',' or '}'");
                }
            } finally { depth--; }
        }

        List<Object> array() {
            if (++depth > MAX_DEPTH) throw new IllegalArgumentException("JSON nesting is too deep");
            try {
                List<Object> l = new ArrayList<>();
                i++;
                ws();
                if (s.charAt(i) == ']') { i++; return l; }
                while (true) {
                    ws();
                    l.add(value());
                    ws();
                    char c = s.charAt(i++);
                    if (c == ']') return l;
                    if (c != ',') throw new IllegalArgumentException("Expected ',' or ']'");
                }
            } finally { depth--; }
        }

        String string() {
            if (s.charAt(i) != '"') throw new IllegalArgumentException("Expected string");
            i++;
            StringBuilder sb = new StringBuilder();
            while (true) {
                char c = s.charAt(i++);
                if (c == '"') return sb.toString();
                if (c == '\\') {
                    char e = s.charAt(i++);
                    switch (e) {
                        case 'n' -> sb.append('\n');
                        case 'r' -> sb.append('\r');
                        case 't' -> sb.append('\t');
                        case 'b' -> sb.append('\b');
                        case 'f' -> sb.append('\f');
                        case 'u' -> { sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; }
                        default -> sb.append(e);
                    }
                } else sb.append(c);
            }
        }
    }
}
