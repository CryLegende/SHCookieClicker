package org.Cry_Legende.sHCookieClicker.game;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ClickersTest {
    private static final String TWO = """
            locations:
              CookieClicker:
                Clicker-1:
                  world: spawn
                  x: -99.0
                  y: 89.0
                  z: 53.0
                Clicker-2:
                  world: spawn
                  x: 10.0
                  y: 64.0
                  z: 10.0
            """;

    @TempDir
    Path folder;

    @Test
    void removingOneKeepsTheOthers() throws IOException, InvalidConfigurationException {
        File file = folder.resolve("locations.yml").toFile();
        Files.writeString(file.toPath(), TWO);
        Clickers.write(file, 1, null);
        Clickers left = Clickers.load(YamlConfiguration.loadConfiguration(file));
        assertNull(left.find(1));
        assertEquals(new Clickers.Spot(2, "spawn", 10, 64, 10), left.find(2));
        assertFalse(Files.exists(folder.resolve("locations.yml.tmp")));
    }

    @Test
    void anUnreadableFileIsNeverOverwritten() throws IOException {
        File file = folder.resolve("locations.yml").toFile();
        String broken = TWO + "  : [mal écrit\n";
        Files.writeString(file.toPath(), broken);
        assertThrows(InvalidConfigurationException.class, () -> Clickers.write(file, 3, null));
        assertEquals(broken, Files.readString(file.toPath()));
    }
}
