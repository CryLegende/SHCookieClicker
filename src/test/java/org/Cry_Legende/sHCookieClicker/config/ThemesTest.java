package org.Cry_Legende.sHCookieClicker.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ThemesTest {
    private static Map<String, String> lire(String yaml, List<String> avis) throws Exception {
        YamlConfiguration file = new YamlConfiguration();
        file.loadFromString(yaml);
        return Themes.parse(file.getConfigurationSection("themes"), avis);
    }

    @Test
    void gardeLOrdreEtRefuseLesNomsFaux() throws Exception {
        List<String> avis = new ArrayList<>();
        Map<String, String> themes = lire("themes:\n  Noel:\n    tete: ' a '\n  hiver:\n    tete: b\n  aucun:\n    tete: c\n  'mon thème':\n    tete: d\n  vide:\n    tete: ''\n", avis);
        assertEquals(List.of("noel", "hiver"), new ArrayList<>(themes.keySet()));
        assertEquals("a", themes.get("noel"));
        assertEquals(3, avis.size());
    }

    @Test
    void sansSection() throws Exception {
        assertTrue(lire("autre: 1\n", new ArrayList<>()).isEmpty());
    }

    @Test
    void leThemeNeChangeQueLaTete() {
        Appearance base = Appearance.parse(null, new ArrayList<>());
        Appearance fete = base.withTexture("x");
        assertEquals("x", fete.texture());
        assertEquals(base, fete.withTexture(base.texture()));
    }
}
