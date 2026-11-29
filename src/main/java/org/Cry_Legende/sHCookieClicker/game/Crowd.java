package org.Cry_Legende.sHCookieClicker.game;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pendant le cookie mobile, les joueurs près d'un clicker se voient en transparence entre eux ({@link GhostView}) :
 * une quinzaine de joueurs visent le même cookie sans se cacher la vue. Un clic qui tombe sur un de ces fantômes
 * traverse vers le cookie (ClickerDisplay). Les joueurs plus loin, eux, voient tout le monde normalement.
 * <p>
 * Un joueur qui s'éloigne, la fin du cookie mobile ou l'arrêt du plugin rendent tout le monde visible.
 */
final class Crowd {
    /** Écart de hauteur maximal avec le clicker pour être dans la foule, en blocs. */
    private static final double MAX_HEIGHT = 6;

    private final GhostView ghosts = new GhostView("shcc_fantomes");

    void start() {
        ghosts.start();
    }

    void stop() {
        ghosts.stop();
    }

    /** Ce joueur voit cette entité (un autre joueur de la foule) en transparence. Sûr depuis le fil réseau. */
    boolean isGhost(UUID viewer, int entityId) {
        return ghosts.sees(viewer, entityId);
    }

    /** Fil principal, à chaque passage pendant le cookie mobile. */
    void update(Collection<Clickers.Spot> spots, double radius) {
        if (radius <= 0) {
            release();
            return;
        }
        List<Player> inside = new ArrayList<>();
        Map<Integer, Player> byId = new HashMap<>();
        for (Player player : Bukkit.getOnlinePlayers()) {
            byId.put(player.getEntityId(), player);
            if (near(player.getLocation(), spots, radius)) {
                inside.add(player);
            }
        }
        Set<UUID> insideIds = new HashSet<>();
        inside.forEach(player -> insideIds.add(player.getUniqueId()));
        // Ceux qui ne sont plus tous les deux dans la foule se revoient
        for (UUID viewerId : ghosts.viewers()) {
            Player viewer = Bukkit.getPlayer(viewerId);
            if (!insideIds.contains(viewerId)) {
                ghosts.release(viewer, viewerId);
                continue;
            }
            for (int id : ghosts.ghostsOf(viewerId)) {
                Player ghost = byId.get(id);
                if (ghost == null || !insideIds.contains(ghost.getUniqueId())) {
                    ghosts.remove(viewer, viewerId, id, ghost);
                }
            }
        }
        for (Player viewer : inside) {
            List<Player> targets = new ArrayList<>(inside.size());
            for (Player target : inside) {
                if (viewer != target && viewer.getWorld() == target.getWorld()) {
                    targets.add(target);
                }
            }
            ghosts.addAll(viewer, targets);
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

    /** Tout le monde se revoit (fin du cookie mobile, arrêt du plugin). Fil principal. */
    void release() {
        ghosts.clear();
    }

    /** Départ d'un joueur : il n'est plus vu en transparence, et ne voit plus personne ainsi. Fil principal. */
    void quit(Player player) {
        ghosts.quit(player);
    }
}
