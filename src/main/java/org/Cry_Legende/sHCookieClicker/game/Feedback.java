package org.Cry_Legende.sHCookieClicker.game;

import org.Cry_Legende.sHCookieClicker.SHCookieClicker;
import org.Cry_Legende.sHCookieClicker.config.Messages;
import org.Cry_Legende.sHCookieClicker.config.SoundSet;
import org.Cry_Legende.sHCookieClicker.data.Profile;
import org.Cry_Legende.sHCookieClicker.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Iterator;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Barre d'action du clicker. Un clic la met à jour au plus toutes les 100 ms ; le dernier clic d'une rafale
 * s'affiche au tick suivant. Pendant le cookie doré, la barre scintille près du clicker. Les refus (trop rapide,
 * immobile) ne sonnent et ne s'affichent qu'une fois par quart de seconde.
 */
public final class Feedback {
    private static final long BAR_MILLIS = 100;
    private static final long DENY_MILLIS = 250;
    /** L'icône au début d'une barre ({icone:item/cookie}, dessinée par SHChatControl) : le reflet du cookie doré la couperait en deux. */
    private static final Pattern ICON = Pattern.compile("\\{icone:[^}]*} ?");

    private final SHCookieClicker plugin;
    private final Set<Session> pending = ConcurrentHashMap.newKeySet();
    private final Set<Session> golden = ConcurrentHashMap.newKeySet();

    public Feedback(SHCookieClicker plugin) {
        this.plugin = plugin;
    }

    /** Après un clic qui compte. */
    void clicked(Player player, Session session, Profile profile) {
        long now = System.currentTimeMillis();
        if (session.frenzy(now)) {
            // La barre de la frénésie est envoyée par tick()
            return;
        }
        if (now - session.barAt >= BAR_MILLIS && !session.held(now)) {
            session.barAt = now;
            session.barPending = false;
            player.sendActionBar(Text.of(clickBar(session, profile)));
            return;
        }
        session.barPending = true;
        pending.add(session);
    }

    /** La barre « clic », avec la série en cours au bout. */
    private String clickBar(Session session, Profile profile) {
        Messages messages = plugin.messages();
        String bar = messages.raw("barre.clic", "cookies", plugin.number(profile.cookies()));
        int streak = plugin.events().shownStreak(session);
        return streak > 0 ? bar + messages.raw("serie.barre", "serie", plugin.number(streak)) : bar;
    }

    /** Un clic refusé : son et message, au plus quatre fois par seconde. */
    void denied(Player player, Session session, String key) {
        long now = System.currentTimeMillis();
        if (now - session.deniedAt < DENY_MILLIS) {
            return;
        }
        session.deniedAt = now;
        session.barAt = now;
        session.barHoldUntil = 0;
        plugin.settings().sounds.play(player, SoundSet.Action.CLIC_REFUSE);
        player.sendActionBar(Text.of(plugin.messages().raw(key)));
    }

    void collected(Player player, Session session, Profile profile, long gain) {
        session.barAt = System.currentTimeMillis();
        player.sendActionBar(Text.of(plugin.messages().raw("barre.ramassage", "cookies", plugin.number(profile.cookies()), "gain", plugin.number(gain))));
    }

    /** Cookie doré ou frénésie : la barre est envoyée en continu près du clicker jusqu'à la fin. */
    void startBoost(Session session) {
        golden.add(session);
    }

    void forget(Session session) {
        pending.remove(session);
        golden.remove(session);
    }

    /** Fil principal, tous les deux ticks : ne parcourt que les joueurs qui ont une barre à envoyer. */
    public void tick() {
        if (pending.isEmpty() && golden.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        for (Iterator<Session> iterator = pending.iterator(); iterator.hasNext(); ) {
            Session session = iterator.next();
            if (!session.barPending) {
                iterator.remove();
                continue;
            }
            if (now - session.barAt < BAR_MILLIS || session.held(now)) {
                continue;
            }
            iterator.remove();
            session.barPending = false;
            session.barAt = now;
            Player player = Bukkit.getPlayer(session.uuid);
            Profile profile = plugin.profiles().get(session.uuid);
            if (player != null && profile != null && !session.golden(now) && !session.frenzy(now)) {
                player.sendActionBar(Text.of(clickBar(session, profile)));
            }
        }
        for (Iterator<Session> iterator = golden.iterator(); iterator.hasNext(); ) {
            Session session = iterator.next();
            Player player = Bukkit.getPlayer(session.uuid);
            if (player == null || !session.golden(now) && !session.frenzy(now)) {
                iterator.remove();
                continue;
            }
            if (session.held(now) || !plugin.clickers().near(player.getLocation(), plugin.settings().goldenBarDistance)) {
                continue;
            }
            player.sendActionBar(Text.of(session.frenzy(now) ? frenzyBar(session, now) : goldenBar(session, now)));
        }
    }

    private String goldenBar(Session session, long now) {
        Messages messages = plugin.messages();
        if (session.idle(now, plugin.settings().afkMillis)) {
            return messages.raw("barre.afk");
        }
        if (session.overflowing(now, plugin.settings().maxClicksPerSecond)) {
            return messages.raw("barre.trop-rapide");
        }
        Profile profile = plugin.profiles().get(session.uuid);
        String text = Text.plain(profile == null ? messages.raw("barre.clic", "cookies", "0") : clickBar(session, profile));
        String base = messages.raw("cookie-dore.couleur");
        String shine = messages.raw("cookie-dore.reflet");
        Matcher found = ICON.matcher(text);
        String icon = found.lookingAt() ? found.group() : "";
        text = text.substring(icon.length());
        int length = text.length();
        if (length == 0) {
            return "";
        }
        int start = session.goldenFrame % length;
        session.goldenFrame = (start + 1) % length;
        int end = Math.min(length, start + 3);
        return icon + base + text.substring(0, start) + shine + text.substring(start, end) + base + text.substring(end);
    }

    /** Barre de la frénésie : les cookies et les secondes qui restent. */
    private String frenzyBar(Session session, long now) {
        Messages messages = plugin.messages();
        if (session.idle(now, plugin.settings().afkMillis)) {
            return messages.raw("barre.afk");
        }
        if (session.overflowing(now, plugin.settings().maxClicksPerSecond)) {
            return messages.raw("barre.trop-rapide");
        }
        Profile profile = plugin.profiles().get(session.uuid);
        long left = Math.max(0, (session.frenzyUntil - now + 999) / 1000);
        return messages.raw("frenesie.barre", "cookies", plugin.number(profile == null ? 0 : profile.cookies()), "secondes", String.valueOf(left));
    }
}
