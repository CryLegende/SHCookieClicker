package org.Cry_Legende.sHCookieClicker.config;

import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * Réglages des évènements (section « evenements » de config.yml) : série, cookie bonus, frénésie, cookie géant et
 * fournée commune. Le cookie doré et l'explosion gardent leurs sections.
 */
public record EventSettings(boolean enabled, Streak streak, Bonus bonus, Frenzy frenzy, Giant giant, Batch batch) {

    /**
     * @param pauseMillis écart maximal entre deux clics de la série
     * @param step        clics de série entre deux paliers
     * @param bonus       cookies par clic × bonus × numéro du palier
     * @param maxTier     numéro de palier le plus haut
     * @param shownFrom   série affichée dans la barre d'action à partir de ce nombre de clics
     */
    public record Streak(long pauseMillis, int step, long bonus, int maxTier, int shownFrom) {
        /** Bonus du palier atteint à {@code streak} clics de série, en multiple des cookies par clic ; 0 hors palier. */
        public long bonusAt(int streak) {
            if (step <= 0 || streak <= 0 || streak % step != 0) {
                return 0;
            }
            return bonus * Math.min(maxTier, streak / step);
        }

        public int tierAt(int streak) {
            return step <= 0 ? 0 : Math.min(maxTier, streak / step);
        }
    }

    /** Un gain possible du cookie bonus : son poids au tirage et son multiplicateur des cookies par clic. */
    public record Prize(int weight, long multiplier) {
    }

    /**
     * @param chance      un clic sur « chance »
     * @param pityClicks  clics sans évènement après lesquels il arrive à coup sûr (0 : jamais)
     * @param lifeTicks   durée de vie, en ticks
     * @param minDistance distance minimale au clicker, en blocs
     * @param maxDistance distance maximale au clicker, en blocs
     * @param size        taille de la tête (1 : tête de mannequin)
     * @param glow        couleur du contour lumineux (0xRRGGBB)
     * @param prizes      gains, du plus fréquent au plus rare
     */
    public record Bonus(int chance, int pityClicks, int lifeTicks, double minDistance, double maxDistance, float size, int glow,
                        List<Prize> prizes) {
        /** Rang du gain tiré (0 = le premier de la liste). */
        public int draw(RandomGenerator random) {
            int total = 0;
            for (Prize prize : prizes) {
                total += prize.weight();
            }
            if (total <= 0) {
                return 0;
            }
            int roll = random.nextInt(total);
            for (int index = 0; index < prizes.size(); index++) {
                roll -= prizes.get(index).weight();
                if (roll < 0) {
                    return index;
                }
            }
            return prizes.size() - 1;
        }
    }

    public record Frenzy(int chance, long millis, long multiplier) {
    }

    /**
     * @param clicks     clics à faire
     * @param millis     temps donné
     * @param multiplier gain en cas de réussite, en multiple des cookies par clic
     * @param size       taille de l'objet pendant le défi (2 : deux fois plus gros)
     * @param nearMiss   part des clics à partir de laquelle le défi est « raté de peu »
     * @param barColor   couleur de la barre de boss
     * @param barOverlay style de la barre de boss
     */
    public record Giant(int chance, int clicks, long millis, long multiplier, float size, double nearMiss,
                        BossBar.Color barColor, BossBar.Overlay barOverlay) {
    }

    /**
     * @param goal         clics de tous les joueurs pour une fournée
     * @param millis       durée du cookie doré donné
     * @param barMillis    jauge montrée à qui a cliqué depuis moins de ce délai
     * @param barDistance  et se tient à moins de ce nombre de blocs d'un clicker
     * @param activeMillis le cookie doré va à qui a cliqué depuis moins de ce délai
     * @param barColor     couleur de la jauge
     * @param barOverlay   style de la jauge
     */
    public record Batch(int goal, long millis, long barMillis, double barDistance, long activeMillis,
                        BossBar.Color barColor, BossBar.Overlay barOverlay) {
    }

    static EventSettings parse(ConfigurationSection section) {
        return parse(section, new ArrayList<>());
    }

    static EventSettings parse(ConfigurationSection section, List<String> warn) {
        if (section == null) {
            section = new YamlConfiguration();
        }
        Streak streak = new Streak(
                Math.round(clamp(section.getDouble("serie.pause-max-secondes", 1.5), 0.2, 10) * 1000),
                Math.max(1, section.getInt("serie.palier", 100)),
                Math.max(0, section.getLong("serie.bonus", 3)),
                Math.max(1, section.getInt("serie.palier-max", 5)),
                Math.max(1, section.getInt("serie.affichage-min", 10)));
        Bonus bonus = new Bonus(
                Math.max(0, section.getInt("cookie-bonus.chance", 250)),
                Math.max(0, section.getInt("cookie-bonus.garantie-clics", 400)),
                (int) Math.max(10, Math.round(clamp(section.getDouble("cookie-bonus.duree-secondes", 3), 0.5, 30) * 20)),
                clamp(section.getDouble("cookie-bonus.distance-min", 1.2), 0.8, 3),
                clamp(section.getDouble("cookie-bonus.distance-max", 2.2), 1, 4),
                (float) clamp(section.getDouble("cookie-bonus.taille", 0.6), 0.2, 2),
                color(section.getString("cookie-bonus.contour", "#FFAA00"), 0xFFAA00, "evenements.cookie-bonus.contour", warn),
                prizes(section.getMapList("cookie-bonus.gains")));
        Frenzy frenzy = new Frenzy(
                Math.max(0, section.getInt("frenesie.chance", 2000)),
                Math.round(clamp(section.getDouble("frenesie.duree-secondes", 8), 1, 120) * 1000),
                Math.max(1, section.getLong("frenesie.multiplicateur", 5)));
        Giant giant = new Giant(
                Math.max(0, section.getInt("cookie-geant.chance", 1500)),
                Math.max(1, section.getInt("cookie-geant.clics", 40)),
                Math.round(clamp(section.getDouble("cookie-geant.duree-secondes", 8), 1, 60) * 1000),
                Math.max(0, section.getLong("cookie-geant.multiplicateur", 100)),
                (float) clamp(section.getDouble("cookie-geant.taille", 1.8), 1, 4),
                clamp(section.getDouble("cookie-geant.rate-de-peu", 0.75), 0, 1),
                barColor(section.getString("cookie-geant.barre-couleur", "yellow"), "evenements.cookie-geant.barre-couleur", warn),
                barOverlay(section.getString("cookie-geant.barre-style", "progress"), BossBar.Overlay.PROGRESS,
                        "evenements.cookie-geant.barre-style", warn));
        Batch batch = new Batch(
                Math.max(0, section.getInt("fournee.objectif", 2500)),
                Math.round(clamp(section.getDouble("fournee.duree-secondes", 20), 1, 300) * 1000),
                Math.round(Math.max(1, section.getDouble("fournee.barre-secondes", 30)) * 1000),
                Math.max(0, section.getDouble("fournee.barre-distance", 16)),
                Math.round(Math.max(1, section.getDouble("fournee.joueurs-actifs-secondes", 60)) * 1000),
                barColor(section.getString("fournee.barre-couleur", "yellow"), "evenements.fournee.barre-couleur", warn),
                barOverlay(section.getString("fournee.barre-style", "notched_10"), BossBar.Overlay.NOTCHED_10,
                        "evenements.fournee.barre-style", warn));
        return new EventSettings(section.getBoolean("actif", true), streak, bonus, frenzy, giant, batch);
    }

    private static List<Prize> prizes(List<Map<?, ?>> raw) {
        List<Prize> prizes = new ArrayList<>();
        for (Map<?, ?> entry : raw) {
            Object weight = entry.get("poids");
            Object multiplier = entry.get("multiplicateur");
            if (weight instanceof Number w && multiplier instanceof Number m && w.intValue() > 0 && m.longValue() > 0) {
                prizes.add(new Prize(w.intValue(), m.longValue()));
            }
        }
        if (prizes.isEmpty()) {
            prizes = List.of(new Prize(55, 10), new Prize(27, 25), new Prize(12, 50), new Prize(5, 150), new Prize(1, 500));
        }
        return List.copyOf(prizes);
    }

    private static BossBar.Color barColor(String name, String path, List<String> warn) {
        BossBar.Color color = name == null ? null : BossBar.Color.NAMES.value(name.trim().toLowerCase(Locale.ROOT));
        if (color == null) {
            warn.add(path + " : couleur « " + name + " » inconnue, yellow à la place");
            return BossBar.Color.YELLOW;
        }
        return color;
    }

    private static BossBar.Overlay barOverlay(String name, BossBar.Overlay fallback, String path, List<String> warn) {
        BossBar.Overlay overlay = name == null ? null : BossBar.Overlay.NAMES.value(name.trim().toLowerCase(Locale.ROOT));
        if (overlay == null) {
            warn.add(path + " : style « " + name + " » inconnu, " + BossBar.Overlay.NAMES.key(fallback) + " à la place");
            return fallback;
        }
        return overlay;
    }

    /** Couleur '#RRGGBB' en entier, ou {@code fallback} si elle est illisible. */
    private static int color(String hex, int fallback, String path, List<String> warn) {
        String digits = hex == null ? "" : hex.trim().replace("#", "");
        try {
            return Integer.parseInt(digits, 16) & 0xFFFFFF;
        } catch (NumberFormatException exception) {
            warn.add(path + " : « " + hex + " » n'est pas une couleur #RRGGBB");
            return fallback;
        }
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
