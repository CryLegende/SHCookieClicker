package org.Cry_Legende.sHCookieClicker;

import org.Cry_Legende.sHCookieClicker.command.AdminCommand;
import org.Cry_Legende.sHCookieClicker.command.StatsCommand;
import org.Cry_Legende.sHCookieClicker.config.Appearance;
import org.Cry_Legende.sHCookieClicker.config.ConfigFiles;
import org.Cry_Legende.sHCookieClicker.config.MenuLayout;
import org.Cry_Legende.sHCookieClicker.config.Messages;
import org.Cry_Legende.sHCookieClicker.config.Settings;
import org.Cry_Legende.sHCookieClicker.data.Database;
import org.Cry_Legende.sHCookieClicker.data.ProfileStore;
import org.Cry_Legende.sHCookieClicker.data.Ranking;
import org.Cry_Legende.sHCookieClicker.data.Saver;
import org.Cry_Legende.sHCookieClicker.game.ClickService;
import org.Cry_Legende.sHCookieClicker.game.ClickerListener;
import org.Cry_Legende.sHCookieClicker.game.ClickerDisplay;
import org.Cry_Legende.sHCookieClicker.game.Clickers;
import org.Cry_Legende.sHCookieClicker.game.Events;
import org.Cry_Legende.sHCookieClicker.game.Explosions;
import org.Cry_Legende.sHCookieClicker.game.Feedback;
import org.Cry_Legende.sHCookieClicker.game.Holograms;
import org.Cry_Legende.sHCookieClicker.game.ParticleAnimator;
import org.Cry_Legende.sHCookieClicker.game.Sessions;
import org.Cry_Legende.sHCookieClicker.hook.CookiePlaceholders;
import org.Cry_Legende.sHCookieClicker.menu.Menu;
import org.Cry_Legende.sHCookieClicker.menu.MenuListener;
import org.Cry_Legende.sHCookieClicker.util.Numbers;
import org.Cry_Legende.socle.Socle;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;

public final class SHCookieClicker extends JavaPlugin {
    private Thread mainThread;
    private volatile Settings settings;
    private volatile Messages messages;
    private volatile MenuLayout menus;
    private volatile Clickers clickers;
    /** Le thème de fête en cours, vide sans thème, et l'apparence du clicker qui en découle. */
    private volatile String theme = "";
    private volatile Appearance appearance;

    private Database database;
    private ProfileStore profiles;
    private Saver saver;
    private Ranking ranking;
    private final Sessions sessions = new Sessions();
    private Feedback feedback;
    private ClickerDisplay display;
    private Events events;
    private ParticleAnimator particles;
    private Explosions explosions;
    private Holograms holograms;
    private ClickService clicks;
    private CookiePlaceholders placeholders;
    private BukkitTask rankingTask;
    private boolean ready;

    @Override
    public void onEnable() {
        Socle.demarrer(this);
        mainThread = Thread.currentThread();
        getDataFolder().mkdirs();
        List<String> errors = loadConfiguration(true);
        errors.forEach(error -> getLogger().severe(error));

        profiles = new ProfileStore(profile -> saver.enqueue(profile));
        if (!openDatabase()) {
            registerCommands();
            return;
        }
        saver = new Saver(database, getLogger());
        saver.schedule(settings.saveSeconds);
        ranking = new Ranking(profiles);
        ranking.refresh();
        rankingTask = Bukkit.getScheduler().runTaskTimerAsynchronously(this, ranking::refresh, settings.rankingSeconds * 20L, settings.rankingSeconds * 20L);

        feedback = new Feedback(this);
        display = new ClickerDisplay(this);
        events = new Events(this);
        particles = new ParticleAnimator();
        explosions = new Explosions(this);
        holograms = new Holograms(this);
        clicks = new ClickService(this);

        Bukkit.getPluginManager().registerEvents(new ClickerListener(this), this);
        Bukkit.getPluginManager().registerEvents(new MenuListener(this), this);
        registerCommands();
        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            placeholders = new CookiePlaceholders(this);
            placeholders.register();
        }
        Bukkit.getScheduler().runTaskTimer(this, feedback::tick, 2, 2);
        Bukkit.getScheduler().runTaskTimer(this, particles::tick, 1, 1);
        Bukkit.getScheduler().runTaskTimer(this, events::tick, 5, 5);
        holograms.start();
        display.start();
        ready = true;
        // Rechargement à chaud : les joueurs déjà là reprennent une session
        for (Player player : Bukkit.getOnlinePlayers()) {
            clicks.join(player);
        }
    }

    @Override
    public void onDisable() {
        ready = false;
        if (placeholders != null) {
            placeholders.unregister();
        }
        if (rankingTask != null) {
            rankingTask.cancel();
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder(false) instanceof Menu) {
                player.closeInventory();
            }
        }
        if (clicks != null) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                clicks.leave(player, false);
            }
        }
        if (explosions != null) {
            explosions.clear();
        }
        if (events != null) {
            events.stop();
        }
        if (display != null) {
            display.stop();
        }
        if (holograms != null) {
            holograms.stop();
        }
        if (saver != null) {
            saver.shutdown();
        }
        if (database != null) {
            database.close();
        }
    }

    // ---- démarrage

    /**
     * Lit config.yml, messages.yml, menus.yml et locations.yml. Au démarrage, un fichier illisible est remplacé par
     * les valeurs du jar ; au rechargement, rien n'est changé.
     *
     * @return les erreurs, une par fichier illisible
     */
    private List<String> loadConfiguration(boolean boot) {
        List<String> errors = new ArrayList<>();
        Settings newSettings = null;
        Messages newMessages = null;
        MenuLayout newMenus = null;
        Clickers newClickers = null;
        try {
            // Boutiques, designs et thèmes : ceux du jar ne sont que des exemples, jamais recopiés
            ConfigFiles.Loaded config = ConfigFiles.load(this, "config.yml",
                    "boutique.ameliorations", "boutique.vipelite", "designs.blocs", "designs.effets", "themes");
            newSettings = Settings.parse(config.file(), config.jar());
        } catch (IOException | InvalidConfigurationException exception) {
            errors.add("config.yml\n" + exception.getMessage());
        }
        try {
            newMessages = new Messages(ConfigFiles.load(this, "messages.yml").file());
        } catch (IOException | InvalidConfigurationException exception) {
            errors.add("messages.yml\n" + exception.getMessage());
        }
        try {
            newMenus = new MenuLayout(ConfigFiles.load(this, "menus.yml").file());
        } catch (IOException | InvalidConfigurationException exception) {
            errors.add("menus.yml\n" + exception.getMessage());
        }
        try {
            File file = new File(getDataFolder(), "locations.yml");
            YamlConfiguration locations = new YamlConfiguration();
            if (file.isFile()) {
                locations.load(file);
            }
            newClickers = Clickers.load(locations);
        } catch (IOException | InvalidConfigurationException exception) {
            errors.add("locations.yml\n" + exception.getMessage());
        }
        if (!errors.isEmpty() && !boot) {
            return errors;
        }
        try {
            if (newSettings == null) {
                newSettings = Settings.parse(ConfigFiles.jar(this, "config.yml"), ConfigFiles.jar(this, "config.yml"));
            }
            if (newMessages == null) {
                newMessages = new Messages(ConfigFiles.jar(this, "messages.yml"));
            }
            if (newMenus == null) {
                newMenus = new MenuLayout(ConfigFiles.jar(this, "menus.yml"));
            }
        } catch (IOException | InvalidConfigurationException exception) {
            throw new IllegalStateException("Fichiers du jar illisibles", exception);
        }
        if (newClickers == null) {
            newClickers = Clickers.load(new YamlConfiguration());
        }
        newSettings.warnings.forEach(warning -> getLogger().warning("config.yml : " + warning + "."));
        settings = newSettings;
        messages = newMessages;
        menus = newMenus;
        clickers = newClickers;
        if (boot) {
            theme = readTheme();
        }
        if (!theme.isEmpty() && !settings.themes.containsKey(theme)) {
            getLogger().warning("Le thème « " + theme + " » n'existe plus dans config.yml : le cookie garde sa tête ordinaire.");
        }
        appearance = settings.appearance(theme);
        return errors;
    }

    // ---- thème de fête

    /** Le thème en cours, gardé dans theme.yml d'un démarrage à l'autre ; vide : aucun. */
    private String readTheme() {
        File file = new File(getDataFolder(), "theme.yml");
        return file.isFile() ? YamlConfiguration.loadConfiguration(file).getString("theme", "").trim() : "";
    }

    public String theme() {
        return theme;
    }

    /** Allume un thème de config.yml, ou l'éteint (nom vide). Les joueurs voient le cookie changer tout de suite. */
    public void theme(String name) {
        if (name.equals(theme)) {
            return;
        }
        theme = name;
        appearance = settings.appearance(name);
        display.reload();
        Path file = getDataFolder().toPath().resolve("theme.yml");
        String text = "# Écrit par SHCookieClicker. Le thème se change avec /shcookieclicker theme.\ntheme: '" + name + "'\n";
        saver.write(file, text);
    }

    /** L'apparence du clicker, tête du thème en cours comprise. */
    public Appearance appearance() {
        return appearance;
    }

    /** Base SQLite ou MySQL. Faux si aucune n'est joignable. */
    private boolean openDatabase() {
        database = settings.mysql
                ? Database.mysql(settings.mysqlHost, settings.mysqlPort, settings.mysqlName, settings.mysqlUser, settings.mysqlPassword, "SHCookieClicker-MySQL", getLogger())
                : Database.sqlite(new File(getDataFolder(), "cookieclicker.db"), getLogger());
        try {
            long start = System.nanoTime();
            try {
                database.createSchema();
            } catch (SQLException exception) {
                // Base dont l'utilisateur n'a que les droits de lecture et d'écriture : tables créées à la main
                getLogger().warning("Tables non créées (" + exception.getMessage() + ") : elles doivent déjà exister.");
            }
            Database.LoadResult result = database.loadAll(profiles);
            long millis = (System.nanoTime() - start) / 1_000_000;
            String summary = Numbers.group(result.players(), " ") + " joueurs, " + Numbers.group(result.purchaseRows(), " ")
                    + " achats (" + Numbers.group(result.playersWithPurchases(), " ") + " joueurs)";
            getLogger().info("Progressions chargées en " + millis + " ms : " + summary + ".");
            return true;
        } catch (SQLException | RuntimeException exception) {
            getLogger().log(Level.SEVERE, "Base du Cookie Clicker injoignable : le clicker reste inactif", exception);
            database.close();
            database = null;
            return false;
        }
    }

    private void registerCommands() {
        AdminCommand admin = new AdminCommand(this);
        PluginCommand root = getCommand("shcookieclicker");
        if (root != null) {
            root.setExecutor(admin);
            root.setTabCompleter(admin);
        }
        StatsCommand stats = new StatsCommand(this);
        PluginCommand cookies = getCommand("cookies");
        if (cookies != null) {
            cookies.setExecutor(stats);
            cookies.setTabCompleter(stats);
        }
    }

    // ---- rechargement

    /** /shcookieclicker reload : rien ne change si un fichier est illisible. */
    public List<String> reload() {
        int oldSave = settings.saveSeconds;
        List<String> errors = loadConfiguration(false);
        if (!errors.isEmpty()) {
            return errors;
        }
        if (saver != null && settings.saveSeconds != oldSave) {
            saver.schedule(settings.saveSeconds);
        }
        if (ready) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (player.getOpenInventory().getTopInventory().getHolder(false) instanceof Menu) {
                    player.closeInventory();
                }
            }
            display.reload();
            holograms.restart();
            ranking.markChanged();
        }
        return errors;
    }

    // ---- fil principal

    /**
     * Exécute la tâche sur le fil principal, tout de suite si on y est déjà. Avec les mondes en parallèle de
     * DivineMC, les événements d'un joueur arrivent sur le fil de son monde ; les tâches du fil principal ne
     * tournent jamais en même temps que les mondes.
     */
    public void sync(Runnable task) {
        if (Thread.currentThread() == mainThread) {
            task.run();
        } else if (isEnabled()) {
            Bukkit.getScheduler().runTask(this, task);
        }
    }

    // ---- accès

    public boolean isReady() {
        return ready;
    }

    public Settings settings() {
        return settings;
    }

    public Messages messages() {
        return messages;
    }

    public MenuLayout menus() {
        return menus;
    }

    public Clickers clickers() {
        return clickers;
    }

    /** Relit locations.yml après la pose ou le retrait d'un clicker. */
    public void reloadClickers() {
        File file = new File(getDataFolder(), "locations.yml");
        clickers = Clickers.load(YamlConfiguration.loadConfiguration(file));
    }

    public Database database() {
        return database;
    }

    public ProfileStore profiles() {
        return profiles;
    }

    public Saver saver() {
        return saver;
    }

    public Ranking ranking() {
        return ranking;
    }

    public Sessions sessions() {
        return sessions;
    }

    public Feedback feedback() {
        return feedback;
    }

    public ClickerDisplay display() {
        return display;
    }

    public Events events() {
        return events;
    }

    public ParticleAnimator particles() {
        return particles;
    }

    public Explosions explosions() {
        return explosions;
    }

    public Holograms holograms() {
        return holograms;
    }

    public ClickService clicks() {
        return clicks;
    }

    /** Nombre écrit pour les textes du plugin (séparateur de config.yml). */
    public String number(long value) {
        return Numbers.group(value, settings.thousandsSeparator);
    }
}
