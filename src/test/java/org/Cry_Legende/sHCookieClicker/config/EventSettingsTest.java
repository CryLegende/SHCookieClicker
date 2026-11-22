package org.Cry_Legende.sHCookieClicker.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EventSettingsTest {

    /** Un config.yml sans section evenements (serveur d'avant la 2.5) joue comme celui du jar. */
    @Test
    void jarFileMatchesCodeDefaults() throws Exception {
        YamlConfiguration jar = new YamlConfiguration();
        try (InputStream input = EventSettingsTest.class.getResourceAsStream("/config.yml")) {
            jar.loadFromString(new String(input.readAllBytes(), StandardCharsets.UTF_8));
        }
        assertEquals(EventSettings.parse(null), EventSettings.parse(jar.getConfigurationSection("evenements")));
    }

    @Test
    void streakBonusGrowsByTierUpToTheCap() {
        EventSettings.Streak streak = EventSettings.parse(null).streak();
        assertEquals(0, streak.bonusAt(99));
        assertEquals(3, streak.bonusAt(100));
        assertEquals(6, streak.bonusAt(200));
        assertEquals(15, streak.bonusAt(500));
        assertEquals(15, streak.bonusAt(900));
        assertEquals(0, streak.bonusAt(901));
    }
}
