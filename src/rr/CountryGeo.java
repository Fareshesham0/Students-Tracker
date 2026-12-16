package rr;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Country name/alias to ISO3 code and latitude/longitude lookup, backed by bundled /countries.tsv. */
public final class CountryGeo {
    public record Info(String code, String name, double lat, double lng) {}

    public static final Info HUB = new Info("MYS", "Malaysia", 3.139, 101.687);

    private static final Map<String, Info> BY_KEY = new HashMap<>();
    private static final Map<String, Info> BY_CODE = new HashMap<>();
    private static boolean loaded = false;

    private CountryGeo() {}

    private static synchronized void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        try (InputStream in = CountryGeo.class.getResourceAsStream("/countries.tsv")) {
            if (in != null) {
                try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        if (line.isBlank()) continue;
                        String[] parts = line.split("\t", -1);
                        if (parts.length < 4) continue;
                        String code = parts[0].trim();
                        double lat = Double.parseDouble(parts[1].trim());
                        double lng = Double.parseDouble(parts[2].trim());
                        String name = parts[3].trim();
                        Info info = new Info(code, name, lat, lng);
                        BY_CODE.put(code.toUpperCase(Locale.ROOT), info);
                        register(code, info);
                        register(name, info);
                        if (parts.length >= 5 && !parts[4].isBlank()) {
                            for (String alias : parts[4].split("\\|")) register(alias, info);
                        }
                    }
                }
            }
        } catch (Exception ignored) { }

        // Common university / citizenship aliases and shorthand spellings
        String[][] extra = {
            {"uk", "GBR"}, {"u.k.", "GBR"}, {"united kingdom", "GBR"}, {"great britain", "GBR"}, {"britain", "GBR"}, {"england", "GBR"}, {"scotland", "GBR"},
            {"usa", "USA"}, {"u.s.a.", "USA"}, {"us", "USA"}, {"u.s.", "USA"}, {"united states", "USA"}, {"america", "USA"},
            {"uae", "ARE"}, {"u.a.e.", "ARE"}, {"united arab emirates", "ARE"}, {"emirates", "ARE"},
            {"south korea", "KOR"}, {"korea", "KOR"}, {"republic of korea", "KOR"}, {"korea south", "KOR"},
            {"north korea", "PRK"}, {"dprk", "PRK"},
            {"palestine", "PSE"}, {"palestinian", "PSE"}, {"state of palestine", "PSE"}, {"palestinian territories", "PSE"}, {"palestinian territory", "PSE"}, {"palestinian territory occupied", "PSE"}, {"occupied palestinian territory", "PSE"},
            {"united kingdom of great britain and northern ireland", "GBR"}, {"united kingdom of great britain", "GBR"},
            {"libyan arab jamahiriya", "LBY"}, {"state of libya", "LBY"},
            {"iran islamic republic of", "IRN"}, {"korea republic of", "KOR"}, {"tanzania united republic of", "TZA"},
            {"turkiye", "TUR"}, {"türkiye", "TUR"}, {"turkey", "TUR"},
            {"myanmar", "MMR"}, {"burma", "MMR"},
            {"brunei", "BRN"}, {"brunei darussalam", "BRN"},
            {"ivory coast", "CIV"}, {"cote d'ivoire", "CIV"}, {"cote divoire", "CIV"},
            {"congo", "COG"}, {"republic of the congo", "COG"}, {"drc", "COD"}, {"dr congo", "COD"}, {"democratic republic of the congo", "COD"},
            {"russia", "RUS"}, {"russian federation", "RUS"},
            {"iran", "IRN"}, {"islamic republic of iran", "IRN"},
            {"syria", "SYR"}, {"syrian arab republic", "SYR"},
            {"tanzania", "TZA"}, {"united republic of tanzania", "TZA"},
            {"vietnam", "VNM"}, {"viet nam", "VNM"},
            {"laos", "LAO"}, {"lao pdr", "LAO"},
            {"czech republic", "CZE"}, {"czechia", "CZE"},
            {"macedonia", "MKD"}, {"north macedonia", "MKD"},
            {"swaziland", "SWZ"}, {"eswatini", "SWZ"},
            {"cape verde", "CPV"}, {"cabo verde", "CPV"},
            {"east timor", "TLS"}, {"timor leste", "TLS"}, {"timor-leste", "TLS"},
            {"hong kong", "HKG"}, {"macau", "MAC"}, {"macao", "MAC"}, {"taiwan", "TWN"},
            {"saudi", "SAU"}, {"ksa", "SAU"}, {"saudi arabia", "SAU"},
            {"bangladeshi", "BGD"}, {"pakistani", "PAK"}, {"indonesian", "IDN"}, {"indian", "IND"},
            {"chinese", "CHN"}, {"libyan", "LBY"}, {"syrian", "SYR"}, {"somali", "SOM"},
            {"yemeni", "YEM"}, {"sudanese", "SDN"}, {"egyptian", "EGY"}, {"iraqi", "IRQ"},
            {"nigerian", "NGA"}, {"kenyan", "KEN"}, {"malaysian", "MYS"}, {"thai", "THA"},
            {"singaporean", "SGP"}, {"filipino", "PHL"}, {"jordanian", "JOR"}, {"omani", "OMN"},
            {"kazakh", "KAZ"}, {"uzbek", "UZB"}, {"afghan", "AFG"}, {"nepali", "NPL"}, {"sri lankan", "LKA"}
        };
        for (String[] pair : extra) {
            Info info = BY_CODE.get(pair[1]);
            if (info != null) register(pair[0], info);
        }
    }

    private static void register(String raw, Info info) {
        String k = normalize(raw);
        if (!k.isEmpty()) BY_KEY.putIfAbsent(k, info);
    }

    private static String normalize(String s) {
        if (s == null) return "";
        String t = s.trim().toLowerCase(Locale.ROOT);
        t = t.replaceAll("['’`.,()\\-/]+", " ");
        t = t.replaceAll("\\s+", " ").trim();
        return t;
    }

    /** Looks up country coordinates by name, ISO code, or common alias. Returns null if unrecognised. */
    public static Info lookup(String countryText) {
        ensureLoaded();
        String k = normalize(countryText);
        if (k.isEmpty()) return null;
        Info hit = BY_KEY.get(k);
        if (hit != null) return hit;
        // Try stripping leading "the " or trailing " the" (ISO-3166 names like "United Kingdom ... (the)")
        if (k.startsWith("the ")) {
            hit = BY_KEY.get(k.substring(4));
            if (hit != null) return hit;
        }
        if (k.endsWith(" the")) {
            hit = BY_KEY.get(k.substring(0, k.length() - 4).trim());
            if (hit != null) return hit;
        }
        return null;
    }
}
