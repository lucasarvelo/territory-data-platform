package com.lucasarvelo.territory.source;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Normalization and matching variants for Spanish municipality names.
 *
 * <p>INE publishes bilingual names such as "Alcoi/Alcoy" while MITECO sometimes uses the
 * reversed order ("Alcoy/Alcoi") or a traditional name ("Palma de Mallorca" vs "Palma").
 * Variants are generated per name and matched within the same province code, so two
 * different provinces can never collide.</p>
 */
public final class NameNormalizer {

    private static final Map<String, String> ALIASES = Map.ofEntries(
            Map.entry("palma de mallorca", "palma"),
            Map.entry("mahon", "mao"),
            Map.entry("santa eulalia del rio", "santa eularia des riu"),
            Map.entry("calonge", "calonge i sant antoni"),
            Map.entry("castell platja d aro", "castell d aro platja d aro i s agar"),
            Map.entry("roda de bara", "roda de bera"),
            Map.entry("puig", "puig de santa maria el"),
            Map.entry("real de gandia", "real de gandia el"),
            Map.entry("torre del campo", "torredelcampo"),
            Map.entry("egues", "valle de egues eguesibar"),
            Map.entry("corrales", "corrales del vino"),
            Map.entry("masalaves", "massalaves"));

    private NameNormalizer() {
    }

    public static String normalize(String input) {
        if (input == null) {
            return "";
        }
        String decomposed = Normalizer.normalize(input, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return decomposed.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }

    /** Ordered, de-duplicated matching variants for a municipality name. */
    public static List<String> variants(String name) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        if (name == null) {
            return List.of();
        }
        String raw = name.trim();
        if (raw.isEmpty()) {
            return List.of();
        }
        String full = normalize(raw);
        add(out, full);
        add(out, ALIASES.get(full));
        if (raw.contains("/")) {
            List<String> parts = Arrays.stream(raw.split("/"))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .toList();
            for (String part : parts) {
                add(out, normalize(part));
            }
            if (parts.size() > 1) {
                List<String> reversed = new ArrayList<>(parts);
                java.util.Collections.reverse(reversed);
                add(out, normalize(String.join(" ", reversed)));
                add(out, parts.stream().map(NameNormalizer::normalize).sorted().reduce((a, b) -> a + " " + b).orElse(""));
            }
            for (String part : parts) {
                int idx = part.lastIndexOf(' ');
                if (idx > 0) {
                    add(out, normalize(part.substring(0, idx)));
                }
            }
        }
        if (raw.contains(",")) {
            int idx = raw.indexOf(',');
            String left = raw.substring(0, idx).trim();
            String right = raw.substring(idx + 1).trim();
            if (!left.isEmpty() && !right.isEmpty()) {
                add(out, normalize(right + " " + left));
            }
        }
        return List.copyOf(out);
    }

    private static void add(LinkedHashSet<String> out, String value) {
        if (value != null && !value.isBlank()) {
            out.add(value);
        }
    }
}
