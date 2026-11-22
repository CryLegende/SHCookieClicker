package org.Cry_Legende.sHCookieClicker.game;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.title.Title;
import org.Cry_Legende.sHCookieClicker.SHCookieClicker;
import org.Cry_Legende.sHCookieClicker.config.EventSettings;
import org.Cry_Legende.sHCookieClicker.config.Messages;
import org.Cry_Legende.sHCookieClicker.config.SoundSet;
import org.Cry_Legende.sHCookieClicker.data.Profile;
import org.Cry_Legende.sHCookieClicker.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.util.Iterator;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Évènements du clicker, en plus du cookie doré et de l'explosion (ClickService), tous sur le fil principal :
 * <ul>
 *     <li>série : des clics qui comptent sans pause ; tous les « palier » clics, un bonus qui grandit avec la série ;</li>
 *     <li>cookie bonus : un petit cookie doré près du clicker, vu du seul joueur, à toucher en quelques secondes ;
 *     son gain est tiré au sort (le plus rare est le jackpot). Après assez de clics sans aucun évènement, il arrive
 *     à coup sûr ;</li>
 *     <li>frénésie : quelques secondes où les clics rapportent beaucoup plus ;</li>
 *     <li>cookie géant : l'objet grossit, il faut le toucher un nombre de fois avant la fin du temps ;</li>
 *     <li>fournée commune : les clics de tous les joueurs remplissent une jauge ; pleine, chaque joueur qui a cliqué
 *     dans la dernière minute reçoit le cookie doré.</li>
 * </ul>
 * Rien ne se lance pendant le cookie mobile (tournoi) : le cookie qui bouge est déjà l'évènement.
 */
public final class Events {
    private static final Title.Times TITLE_TIMES = Title.Times.times(Duration.ofMillis(250), Duration.ofMillis(1500), Duration.ofMillis(500));
    private static final long HOLD_MILLIS = 1500;
    /** Série affichée dans la barre d'action à partir de ce nombre de clics. */
    private static final int STREAK_SHOWN = 10;
    /** Fournée : la jauge est montrée à qui a cliqué il y a moins de 30 s et se tient près d'un clicker. */
    private static final long BATCH_BAR_MILLIS = 30_000;
    private static final double BATCH_BAR_DISTANCE = 16;
    /** Fournée : le cookie doré va à qui a cliqué dans la dernière minute. */
    private static final long BATCH_COOK_MILLIS = 60_000;
    /** Cookie géant raté de peu : au moins les trois quarts des clics. */
    private static final double NEAR_MISS = 0.75;

    private final SHCookieClicker plugin;
    private long batchCount;
    private final BossBar batchBar = BossBar.bossBar(net.kyori.adventure.text.Component.empty(), 0, BossBar.Color.YELLOW, BossBar.Overlay.NOTCHED_10);
    private final Set<UUID> batchViewers = ConcurrentHashMap.newKeySet();
    private int ticks;

    /** Un cookie géant en cours pour un joueur. */
    static final class Giant {
        final Clickers.Spot spot;
        final int needed;
        final long until;
        final BossBar bar;
        int done;

        Giant(Clickers.Spot spot, int needed, long until, BossBar bar) {
            this.spot = spot;
            this.needed = needed;
            this.until = until;
            this.bar = bar;
        }
    }

    public Events(SHCookieClicker plugin) {
        this.plugin = plugin;
    }

    private EventSettings settings() {
        return plugin.settings().events;
    }

    /** Vrai si les évènements sont actifs (réglage) et qu'aucun cookie mobile n'est en cours. */
    boolean live() {
        return settings().enabled() && !plugin.display().isMoving();
    }

    /** Multiplicateur des clics de la frénésie (1 hors frénésie). */
    long frenzyMultiplier(Session session, long now) {
        return session.frenzy(now) ? settings().frenzy().multiplier() : 1;
    }

    /** Frénésie ou cookie géant en cours : pas d'autre grand évènement par-dessus. */
    boolean busy(Session session, long now) {
        return session.frenzy(now) || session.giant != null;
    }

    /** Un évènement vient de commencer pour ce joueur (cookie doré, explosion...) : la garantie repart de zéro. */
    void started(Session session) {
        session.sinceEvent = 0;
    }

    // ---- clics

    /**
     * Après un clic qui compte : série, cookie géant, fournée.
     *
     * @return vrai si ce clic a déjà donné quelque chose (palier, cookie géant réussi, fournée) : pas de tirage en plus
     */
    boolean counted(Player player, Session session, Profile profile, Clickers.Spot spot, long now) {
        boolean eventful = false;
        EventSettings events = settings();
        EventSettings.Streak streak = events.streak();
        if (session.streak > 0 && now - session.streakAt > streak.pauseMillis()) {
            endStreak(player, session);
        }
        session.streak++;
        session.streakAt = now;
        session.lastClickAt = now;
        session.sinceEvent++;
        long bonus = streak.bonusAt(session.streak);
        if (bonus > 0) {
            long gain = profile.collect(bonus);
            plugin.ranking().markChanged();
            int tier = streak.tierAt(session.streak);
            hold(player, session, plugin.messages().raw("serie.palier", "serie", plugin.number(session.streak), "gain", plugin.number(gain)), now);
            plugin.settings().sounds.play(player, SoundSet.Action.SERIE, 0.8f + 0.1f * tier);
            eventful = true;
        }
        Giant giant = session.giant;
        if (giant != null && giant.spot.equals(spot)) {
            giant.done++;
            if (giant.done >= giant.needed) {
                endGiant(player, session, profile, true);
                eventful = true;
            } else {
                updateGiantBar(giant, now);
            }
        }
        EventSettings.Batch batch = events.batch();
        if (batch.goal() > 0 && ++batchCount >= batch.goal()) {
            batchCount = 0;
            bake(now);
            eventful = true;
        }
        return eventful;
    }

    /** Un clic refusé (trop rapide, immobile) arrête la série. */
    void denied(Player player, Session session) {
        if (session.streak > 0) {
            endStreak(player, session);
        }
    }

    private void endStreak(Player player, Session session) {
        int reached = session.streak;
        session.streak = 0;
        if (player != null && reached >= settings().streak().step()) {
            hold(player, session, plugin.messages().raw("serie.fin", "serie", plugin.number(reached)), System.currentTimeMillis());
        }
    }

    /**
     * Tirage des évènements après un clic qui compte (hors cookie doré et explosion, tirés avant).
     *
     * @param busy un grand évènement est déjà en cours : seul le cookie bonus peut venir
     */
    void roll(Player player, Session session, Clickers.Spot spot, long now, boolean busy) {
        EventSettings events = settings();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        if (!busy && events.frenzy().chance() > 0 && random.nextInt(events.frenzy().chance()) == 0) {
            startFrenzy(player, session, now);
            return;
        }
        if (!busy && session.giant == null && events.giant().chance() > 0 && random.nextInt(events.giant().chance()) == 0) {
            startGiant(player, session, spot, now);
            return;
        }
        EventSettings.Bonus bonus = events.bonus();
        boolean pity = bonus.pityClicks() > 0 && session.sinceEvent >= bonus.pityClicks();
        if (session.giant == null && (pity || bonus.chance() > 0 && random.nextInt(bonus.chance()) == 0)
                && plugin.display().showBonus(player, spot, bonus)) {
            started(session);
            plugin.settings().sounds.play(player, SoundSet.Action.COOKIE_BONUS);
        }
    }

    // ---- frénésie

    private void startFrenzy(Player player, Session session, long now) {
        EventSettings.Frenzy frenzy = settings().frenzy();
        session.frenzyUntil = now + frenzy.millis();
        started(session);
        Messages messages = plugin.messages();
        String multiplier = String.valueOf(frenzy.multiplier());
        String seconds = String.valueOf(frenzy.millis() / 1000);
        title(player, messages.raw("frenesie.titre"), messages.raw("frenesie.sous-titre", "multiplicateur", multiplier, "secondes", seconds));
        plugin.settings().sounds.play(player, SoundSet.Action.FRENESIE);
        plugin.feedback().startBoost(session);
    }

    // ---- cookie géant

    private void startGiant(Player player, Session session, Clickers.Spot spot, long now) {
        EventSettings.Giant settings = settings().giant();
        Giant giant = new Giant(spot, settings.clicks(), now + settings.millis(),
                BossBar.bossBar(net.kyori.adventure.text.Component.empty(), 0, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS));
        session.giant = giant;
        started(session);
        updateGiantBar(giant, now);
        player.showBossBar(giant.bar);
        plugin.display().grow(player, spot, settings.size());
        Messages messages = plugin.messages();
        title(player, messages.raw("cookie-geant.titre"), messages.raw("cookie-geant.sous-titre",
                "clics", String.valueOf(settings.clicks()), "secondes", String.valueOf(settings.millis() / 1000)));
        plugin.settings().sounds.play(player, SoundSet.Action.COOKIE_GEANT);
    }

    private void updateGiantBar(Giant giant, long now) {
        long left = Math.max(0, (giant.until - now + 999) / 1000);
        giant.bar.name(Text.of(plugin.messages().raw("cookie-geant.barre",
                "fait", String.valueOf(giant.done), "clics", String.valueOf(giant.needed), "secondes", String.valueOf(left))));
        giant.bar.progress(Math.min(1f, (float) giant.done / giant.needed));
    }

    private void endGiant(Player player, Session session, Profile profile, boolean success) {
        Giant giant = session.giant;
        if (giant == null) {
            return;
        }
        session.giant = null;
        if (player == null) {
            return;
        }
        player.hideBossBar(giant.bar);
        plugin.display().grow(player, giant.spot, 1);
        Messages messages = plugin.messages();
        long now = System.currentTimeMillis();
        if (success) {
            long gain = profile == null ? 0 : profile.collect(settings().giant().multiplier());
            plugin.ranking().markChanged();
            title(player, messages.raw("cookie-geant.reussi-titre"), messages.raw("cookie-geant.reussi-sous-titre", "gain", plugin.number(gain)));
            plugin.settings().sounds.play(player, SoundSet.Action.COOKIE_GEANT_REUSSI);
            plugin.display().pop(player, giant.spot);
            return;
        }
        String key = giant.done >= giant.needed * NEAR_MISS ? "cookie-geant.rate-de-peu" : "cookie-geant.rate";
        hold(player, session, messages.raw(key, "fait", String.valueOf(giant.done), "clics", String.valueOf(giant.needed)), now);
        plugin.settings().sounds.play(player, SoundSet.Action.COOKIE_GEANT_RATE);
    }

    // ---- cookie bonus

    /** Le joueur a touché son cookie bonus : gain tiré au sort, affiché sur place. */
    void caught(Player player, Location at) {
        Session session = plugin.sessions().get(player);
        if (session == null || !live()) {
            return;
        }
        EventSettings.Bonus bonus = settings().bonus();
        int rank = bonus.draw(ThreadLocalRandom.current());
        EventSettings.Prize prize = bonus.prizes().get(rank);
        Profile profile = plugin.profiles().getOrCreate(player.getUniqueId(), player.getName());
        long gain = profile.collect(prize.multiplier());
        plugin.ranking().markChanged();
        plugin.holograms().gain(player, at, gain);
        Messages messages = plugin.messages();
        String gainText = plugin.number(gain);
        hold(player, session, messages.raw("cookie-bonus.attrape", "gain", gainText, "multiplicateur", String.valueOf(prize.multiplier())),
                System.currentTimeMillis());
        int last = bonus.prizes().size() - 1;
        SoundSet sounds = plugin.settings().sounds;
        if (rank == last && last > 0) {
            title(player, messages.raw("cookie-bonus.jackpot-titre"), messages.raw("cookie-bonus.sous-titre", "gain", gainText));
            sounds.play(player, SoundSet.Action.JACKPOT);
        } else if (rank == last - 1 && last > 1) {
            title(player, messages.raw("cookie-bonus.super-titre"), messages.raw("cookie-bonus.sous-titre", "gain", gainText));
            sounds.play(player, SoundSet.Action.COOKIE_BONUS_ATTRAPE, 1.5f);
        } else {
            sounds.play(player, SoundSet.Action.COOKIE_BONUS_ATTRAPE, 0.9f + 0.15f * rank);
        }
    }

    // ---- fournée commune

    /** La jauge est pleine : le cookie doré pour chaque joueur qui a cliqué dans la dernière minute. */
    private void bake(long now) {
        EventSettings.Batch batch = settings().batch();
        Messages messages = plugin.messages();
        String multiplier = String.valueOf(plugin.settings().goldenMultiplier);
        String seconds = String.valueOf(batch.millis() / 1000);
        for (Session session : plugin.sessions().all()) {
            if (now - session.lastClickAt > BATCH_COOK_MILLIS) {
                continue;
            }
            Player player = Bukkit.getPlayer(session.uuid());
            if (player == null) {
                continue;
            }
            session.goldenUntil = Math.max(session.goldenUntil, now + batch.millis());
            started(session);
            plugin.feedback().startBoost(session);
            title(player, messages.raw("fournee.titre"), messages.raw("fournee.sous-titre", "multiplicateur", multiplier, "secondes", seconds));
            plugin.settings().sounds.play(player, SoundSet.Action.FOURNEE);
        }
        updateBatchBar();
    }

    private void updateBatchBar() {
        long goal = settings().batch().goal();
        batchBar.name(Text.of(plugin.messages().raw("fournee.barre", "fait", plugin.number(batchCount), "objectif", plugin.number(goal))));
        batchBar.progress(goal <= 0 ? 0 : Math.min(1f, (float) batchCount / goal));
    }

    // ---- minuteur (fil principal, tous les 5 ticks)

    public void tick() {
        long now = System.currentTimeMillis();
        boolean live = live();
        EventSettings events = settings();
        for (Session session : plugin.sessions().all()) {
            Player player = null;
            if (session.streak > 0 && now - session.streakAt > events.streak().pauseMillis()) {
                player = Bukkit.getPlayer(session.uuid());
                endStreak(player, session);
            }
            Giant giant = session.giant;
            if (giant != null) {
                player = player != null ? player : Bukkit.getPlayer(session.uuid());
                if (now >= giant.until) {
                    endGiant(player, session, null, false);
                } else {
                    updateGiantBar(giant, now);
                }
            }
        }
        if (++ticks % 2 == 0) {
            showBatchBar(live && events.batch().goal() > 0, now);
        }
    }

    private void showBatchBar(boolean live, long now) {
        if (live) {
            updateBatchBar();
        }
        for (Session session : plugin.sessions().all()) {
            Player player = Bukkit.getPlayer(session.uuid());
            if (player == null) {
                continue;
            }
            boolean wanted = live && now - session.lastClickAt <= BATCH_BAR_MILLIS
                    && plugin.clickers().near(player.getLocation(), BATCH_BAR_DISTANCE);
            if (wanted && batchViewers.add(session.uuid())) {
                player.showBossBar(batchBar);
            } else if (!wanted && batchViewers.remove(session.uuid())) {
                player.hideBossBar(batchBar);
            }
        }
        for (Iterator<UUID> iterator = batchViewers.iterator(); iterator.hasNext(); ) {
            if (plugin.sessions().get(iterator.next()) == null) {
                iterator.remove();
            }
        }
    }

    // ---- arrêts

    /** Début du cookie mobile : tout ce qui est en cours s'arrête sans rien donner. */
    public void suspend() {
        for (Session session : plugin.sessions().all()) {
            Player player = Bukkit.getPlayer(session.uuid());
            session.streak = 0;
            session.frenzyUntil = 0;
            session.barHoldUntil = 0;
            Giant giant = session.giant;
            session.giant = null;
            if (player == null) {
                continue;
            }
            if (giant != null) {
                player.hideBossBar(giant.bar);
                plugin.display().grow(player, giant.spot, 1);
            }
            plugin.display().removeBonus(player);
        }
        hideBatchBar();
    }

    /** Départ du joueur. */
    void leave(Player player, Session session) {
        Giant giant = session.giant;
        session.giant = null;
        if (giant != null) {
            player.hideBossBar(giant.bar);
        }
        if (batchViewers.remove(player.getUniqueId())) {
            player.hideBossBar(batchBar);
        }
    }

    /** Arrêt du plugin : plus aucune barre de boss affichée. */
    public void stop() {
        for (Session session : plugin.sessions().all()) {
            Player player = Bukkit.getPlayer(session.uuid());
            Giant giant = session.giant;
            session.giant = null;
            if (player != null && giant != null) {
                player.hideBossBar(giant.bar);
            }
        }
        hideBatchBar();
    }

    private void hideBatchBar() {
        for (UUID uuid : batchViewers) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) {
                player.hideBossBar(batchBar);
            }
        }
        batchViewers.clear();
    }

    // ---- affichage

    /** Un message dans la barre d'action, gardé un moment par-dessus les cookies. */
    private void hold(Player player, Session session, String text, long now) {
        if (text.isEmpty()) {
            return;
        }
        session.barHoldUntil = now + HOLD_MILLIS;
        session.barAt = now;
        player.sendActionBar(Text.of(text));
    }

    private static void title(Player player, String title, String subtitle) {
        if (title.isEmpty() && subtitle.isEmpty()) {
            return;
        }
        player.showTitle(Title.title(Text.of(title), Text.of(subtitle), TITLE_TIMES));
    }

    /** Série en cours à afficher dans la barre d'action, ou 0. */
    int shownStreak(Session session) {
        return settings().enabled() && session.streak >= STREAK_SHOWN ? session.streak : 0;
    }
}
