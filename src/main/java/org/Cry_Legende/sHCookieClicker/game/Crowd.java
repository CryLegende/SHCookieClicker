package org.Cry_Legende.sHCookieClicker.game;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerCommon;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoRemove;
import org.Cry_Legende.sHCookieClicker.SHCookieClicker;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pendant le cookie mobile, les joueurs près d'un clicker ne se voient plus entre eux : ni leur corps, ni leur
 * zone de clic, qui gênaient quand une quinzaine de joueurs visent le même cookie. Le masquage passe par l'API de
 * Paper (le serveur cesse d'envoyer l'entité, le pseudo flottant suit) ; Paper retire aussi le joueur masqué de la
 * liste des joueurs (Tab), ce retrait-là est bloqué : la liste ne bouge pas pendant le tournoi.
 * <p>
 * Un joueur qui s'éloigne, la fin du cookie mobile ou l'arrêt du plugin rendent tout le monde visible. Un joueur qui
 * part est d'abord rendu visible, pour que son départ retire bien son nom de la liste chez les autres.
 */
final class Crowd {
    /** Écart de hauteur maximal avec le clicker pour être dans la foule, en blocs. */
    private static final double MAX_HEIGHT = 6;

    private final SHCookieClicker plugin;
    /** Pour chaque joueur, ceux que ce plugin lui masque. */
    private final Map<UUID, Set<UUID>> hidden = new ConcurrentHashMap<>();
    private PacketListenerCommon filter;

    Crowd(SHCookieClicker plugin) {
        this.plugin = plugin;
    }

    void start() {
        if (filter == null) {
            filter = PacketEvents.getAPI().getEventManager().registerListener(new KeepInTab());
        }
    }

    void stop() {
        release();
        if (filter != null) {
            PacketEvents.getAPI().getEventManager().unregisterListener(filter);
            filter = null;
        }
    }

    /** Fil principal, à chaque passage pendant le cookie mobile. */
    void update(Collection<Clickers.Spot> spots, double radius) {
        if (radius <= 0) {
            release();
            return;
        }
        List<Player> inside = new ArrayList<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (near(player.getLocation(), spots, radius)) {
                inside.add(player);
            }
        }
        Set<UUID> insideIds = ConcurrentHashMap.newKeySet();
        inside.forEach(player -> insideIds.add(player.getUniqueId()));
        // Ceux qui ne sont plus tous les deux dans la foule se revoient
        for (Map.Entry<UUID, Set<UUID>> entry : hidden.entrySet()) {
            Player viewer = Bukkit.getPlayer(entry.getKey());
            for (UUID target : List.copyOf(entry.getValue())) {
                if (viewer == null || !insideIds.contains(entry.getKey()) || !insideIds.contains(target)) {
                    reveal(viewer, entry.getKey(), target);
                }
            }
        }
        for (Player viewer : inside) {
            for (Player target : inside) {
                if (viewer != target) {
                    conceal(viewer, target);
                }
            }
        }
    }

    private static boolean near(Location at, Collection<Clickers.Spot> spots, double radius) {
        String world = at.getWorld().getName();
        for (Clickers.Spot spot : spots) {
            if (!spot.world().equals(world)) {
                continue;
            }
            double dx = spot.x() + 0.5 - at.getX();
            double dz = spot.z() + 0.5 - at.getZ();
            double dy = spot.y() + 0.5 - at.getY();
            if (dx * dx + dz * dz <= radius * radius && Math.abs(dy) <= MAX_HEIGHT) {
                return true;
            }
        }
        return false;
    }

    private void conceal(Player viewer, Player target) {
        Set<UUID> targets = hidden.computeIfAbsent(viewer.getUniqueId(), key -> ConcurrentHashMap.newKeySet());
        // Marqué avant l'appel : le retrait de la liste que Paper envoie est bloqué par KeepInTab
        if (targets.add(target.getUniqueId())) {
            viewer.hidePlayer(plugin, target);
        }
    }

    private void reveal(Player viewer, UUID viewerId, UUID targetId) {
        Set<UUID> targets = hidden.get(viewerId);
        if (targets == null || !targets.remove(targetId)) {
            return;
        }
        if (targets.isEmpty()) {
            hidden.remove(viewerId, targets);
        }
        Player target = Bukkit.getPlayer(targetId);
        if (viewer == null || target == null) {
            return;
        }
        viewer.showPlayer(plugin, target);
        if (!viewer.canSee(target)) {
            // Un autre plugin le masque aussi (vanish) : son nom, gardé dans la liste, en part maintenant
            PacketEvents.getAPI().getPlayerManager().sendPacketSilently(viewer, new WrapperPlayServerPlayerInfoRemove(targetId));
        }
    }

    /** Tout le monde se revoit (fin du cookie mobile, arrêt du plugin). Fil principal. */
    void release() {
        for (Map.Entry<UUID, Set<UUID>> entry : List.copyOf(hidden.entrySet())) {
            Player viewer = Bukkit.getPlayer(entry.getKey());
            for (UUID target : List.copyOf(entry.getValue())) {
                reveal(viewer, entry.getKey(), target);
            }
        }
        hidden.clear();
    }

    /** Départ d'un joueur (avant que Paper retire son nom de la liste) : il redevient visible pour tous. */
    void quit(Player player) {
        UUID uuid = player.getUniqueId();
        hidden.remove(uuid);
        for (Map.Entry<UUID, Set<UUID>> entry : List.copyOf(hidden.entrySet())) {
            if (entry.getValue().contains(uuid)) {
                reveal(Bukkit.getPlayer(entry.getKey()), entry.getKey(), uuid);
            }
        }
    }

    /** Bloque le retrait de la liste des joueurs que Paper envoie avec un masquage de ce plugin. */
    private final class KeepInTab extends PacketListenerAbstract {
        KeepInTab() {
            super(PacketListenerPriority.NORMAL);
        }

        @Override
        public void onPacketSend(PacketSendEvent event) {
            if (event.getPacketType() != PacketType.Play.Server.PLAYER_INFO_REMOVE || hidden.isEmpty() || event.getUser() == null) {
                return;
            }
            UUID viewer = event.getUser().getUUID();
            Set<UUID> targets = viewer == null ? null : hidden.get(viewer);
            if (targets == null || targets.isEmpty()) {
                return;
            }
            WrapperPlayServerPlayerInfoRemove packet = new WrapperPlayServerPlayerInfoRemove(event);
            List<UUID> kept = new ArrayList<>(packet.getProfileIds());
            if (!kept.removeIf(targets::contains)) {
                return;
            }
            if (kept.isEmpty()) {
                event.setCancelled(true);
            } else {
                packet.setProfileIds(kept);
                event.markForReEncode(true);
            }
        }
    }
}
