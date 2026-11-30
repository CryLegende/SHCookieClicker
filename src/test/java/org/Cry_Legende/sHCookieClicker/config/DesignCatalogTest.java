package org.Cry_Legende.sHCookieClicker.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Catalogue des blocs à vendre du config.yml du jar : numéros gardés, les plus chers en haut, têtes valides. */
class DesignCatalogTest {

    private static ConfigurationSection blocks() throws Exception {
        YamlConfiguration jar = new YamlConfiguration();
        try (InputStream input = DesignCatalogTest.class.getResourceAsStream("/config.yml")) {
            jar.loadFromString(new String(input.readAllBytes(), StandardCharsets.UTF_8));
        }
        return jar.getConfigurationSection("designs.blocs");
    }

    @Test
    void playerHeadIsTheMostExpensiveDesign() throws Exception {
        ConfigurationSection blocks = blocks();
        // Le numéro est la clé de la base : la tête du joueur garde le sien et reste le design le plus cher
        assertEquals("TETE_JOUEUR", blocks.getString("7.bloc"));
        List<String> byPrice = new ArrayList<>(blocks.getKeys(false));
        byPrice.sort((x, y) -> Long.compare(blocks.getLong(y + ".prix"), blocks.getLong(x + ".prix")));
        assertEquals("7", byPrice.get(0));
        assertTrue(blocks.getLong("7.prix") > blocks.getLong(byPrice.get(1) + ".prix"));
    }

    @Test
    void oneMenuPage() throws Exception {
        assertTrue(blocks().getKeys(false).size() <= 7, "une page du menu");
    }

    @Test
    void everyDesignIsUsable() throws Exception {
        ConfigurationSection blocks = blocks();
        for (String id : blocks.getKeys(false)) {
            String block = blocks.getString(id + ".bloc");
            if (block.equals("TETE_JOUEUR")) {
                continue;
            }
            assertTrue(block.matches("[A-Z_]+"), id + " : " + block);
            if (block.equals("PLAYER_HEAD")) {
                assertTrue(blocks.getString(id + ".texture", "").matches("http://textures[.]minecraft[.]net/texture/[0-9a-f]{64}"), id + " : texture");
            }
        }
    }
}
