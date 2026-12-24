package org.Cry_Legende.sHCookieClicker.config;

import org.bukkit.configuration.ConfigurationSection;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Les thèmes des fêtes (section « themes » de config.yml) : nom du thème, et la tête montrée tant qu'il est allumé. */
public final class Themes {
    /** Le mot de /shcookieclicker theme qui éteint le thème : aucun thème ne peut porter ce nom. */
    public static final String NONE = "aucun";

    private Themes() {
    }

    static Map<String, String> parse(ConfigurationSection section, List<String> warn) {
        Map<String, String> themes = new LinkedHashMap<>();
        if (section != null) {
            for (String key : section.getKeys(false)) {
                String name = key.toLowerCase(Locale.ROOT);
                String head = section.getString(key + ".tete", "");
                if (!name.matches("[a-z0-9-]+") || name.equals(NONE)) {
                    warn.add("themes." + key + " : nom refusé (minuscules, chiffres et tirets, sauf « " + NONE + " »)");
                } else if (head == null || head.isBlank()) {
                    warn.add("themes." + key + ".tete : vide, thème ignoré");
                } else {
                    themes.put(name, head.trim());
                }
            }
        }
        return Collections.unmodifiableMap(themes);
    }
}
