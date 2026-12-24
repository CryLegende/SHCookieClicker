package org.Cry_Legende.sHCookieClicker.game;

import com.github.retrooper.packetevents.event.PacketListenerCommon;
import org.Cry_Legende.sHCookieClicker.SHCookieClicker;
import org.Cry_Legende.sHCookieClicker.config.Appearance;
import org.Cry_Legende.sHCookieClicker.config.Designs;
import org.Cry_Legende.sHCookieClicker.config.EventSettings;
import org.Cry_Legende.sHCookieClicker.config.MovingCookie;
import org.Cry_Legende.sHCookieClicker.data.Profile;
import org.Cry_Legende.sHCookieClicker.data.ShopKind;
import org.Cry_Legende.sHCookieClicker.hook.Heads;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;

/**
 * Le clicker : un objet qui flotte (une tête de cookie, ou le design choisi par le joueur) et la zone invisible où
 * il faut cliquer, plus large que lui. Tout est envoyé en paquets à chaque joueur, qui voit le sien : le serveur ne
 * garde aucune entité, n'écrit rien dans le monde et le clicker n'a aucun bloc. L'objet tourne sur lui-même en
 * montant et en descendant doucement, et fait un bond à chaque clic qui compte (vu du seul joueur qui clique).
 * <p>
 * Un seul minuteur, sur le fil principal : à chaque tick il joue les clics reçus (remis par ClickerInput, sur le fil
 * réseau), tous les 10 ticks il montre l'objet aux joueurs qui s'approchent d'un clicker et le retire à ceux qui
 * s'éloignent, et il envoie à ceux qui le voient la prochaine pose quand leur objet n'a plus de mouvement en cours.
 * Le client lisse le mouvement entre deux envois : au repos, un paquet de quelques dizaines d'octets tous les
 * 5 ticks et par joueur.
 * <p>
 * Pas de copie figée chez le client : toutes les vues changent sur le fil principal, une vue n'est jamais oubliée
 * sans que ses entités soient retirées chez le joueur (même après une réapparition ou un changement de monde, où le
 * client les a peut-être déjà oubliées : retirer une entité inconnue ne lui coûte rien), et l'objet et la zone de clic
 * d'un clicker gardent le même numéro d'entité pour un joueur jusqu'à son départ. Un objet renvoyé remplace donc
 * toujours celui que le client aurait encore.
 * <p>
 * Cookie mobile (/shcookieclicker moving, pour les tournois) : la zone de clic rétrécit et l'objet de chaque joueur
 * change de place tous les quelques clics qui comptent. À chaque changement, la zone de clic est remplacée par une
 * neuve : un clic envoyé avant que le joueur ait vu la nouvelle place vise l'ancienne et ne compte pas. Les joueurs
 * près du clicker se voient en transparence entre eux (Crowd) ; un clic qui tombe sur l'un d'eux traverse : il compte
 * si le regard du joueur passe par la zone de clic de son cookie.
 */
public final class ClickerDisplay {
    private static final int SWEEP_TICKS = 10;
    /** Un objet qui s'éloigne n'est retiré qu'un peu plus loin que celui qui apparaît : pas de clignotement. */
    private static final int HIDE_MARGIN = 8;
    private static final int POP_UP_TICKS = 1;
    private static final int POP_DOWN_TICKS = 3;
    /** Écart minimal entre deux bonds, en ticks : au plus un bond tous les 3 ticks, même à douze clics par seconde. */
    private static final int POP_GAP_TICKS = 3;
    /** Un clic droit envoie deux paquets (interaction puis interaction à un point) : le second est ignoré. */
    private static final long RIGHT_CLICK_GAP_MILLIS = 250;
    /** Clics en attente par joueur : un client qui en envoie bien plus que le jeu n'en permet est ignoré. */
    private static final int MAX_QUEUED_CLICKS = 40;
    /** Cookie géant : durée de la croissance et du retour à la taille normale, en ticks. */
    private static final int GROW_TICKS = 6;
    // Cookie bonus : un tour par seconde, une pose tous les 4 ticks, clignote la dernière seconde
    private static final int BONUS_TURN_TICKS = 20;
    private static final int BONUS_STEP_TICKS = 4;
    private static final int BONUS_BLINK_TICKS = 20;
    private static final float BONUS_HIT_SIZE = 0.7f;
    /** Le cookie bonus apparaît à portée de clic du joueur (yeux → centre), quand une place le permet. */
    private static final double BONUS_REACH = 3.3;
    /** Clic qui traverse un joueur transparent : portée du regard jusqu'à la zone de clic (portée du jeu, 3, et une marge). */
    private static final double THROUGH_REACH = 3.6;
    /** Marge du jeu sur la portée d'un clic d'entité : le joueur a pu avancer depuis ce que le serveur sait de lui. */
    private static final double REACH_MARGIN = 3.0;

    private final SHCookieClicker plugin;
    private final Map<UUID, View> views = new ConcurrentHashMap<>();
    /** Numéros d'entité de l'objet et de la zone de clic, par joueur et par clicker, gardés jusqu'au départ. */
    private final Map<UUID, Map<Clickers.Spot, int[]>> stableIds = new ConcurrentHashMap<>();
    private final Queue<Click> clicks = new ConcurrentLinkedQueue<>();
    private final Map<Clickers.Spot, List<Places.Offset>> bonusPlaces = new ConcurrentHashMap<>();
    private final Crowd crowd;
    /** Cookie mobile en cours, ou null. */
    private volatile Moving moving;
    private PacketListenerCommon input;
    private BukkitTask task;

    /** Les objets montés à un joueur, par clicker. */
    private static final class View {
        final Player player;
        final Map<Clickers.Spot, Shown> shown = new ConcurrentHashMap<>();
        final AtomicInteger queued = new AtomicInteger();
        volatile long rightAt;
        /** Cookie bonus montré, ou null. */
        volatile Bonus bonus;

        View(Player player) {
            this.player = player;
        }
    }

    /** Cookie mobile : heure de fin (ms) et places possibles autour de chaque clicker. */
    private record Moving(long until, Map<Clickers.Spot, List<Places.Offset>> places) {
        List<Places.Offset> at(Clickers.Spot spot) {
            return places.getOrDefault(spot, List.of());
        }
    }

    /** Un objet et sa zone de clic, montés à un joueur. */
    private static final class Shown {
        final int entityId;
        /** Zone de clic, remplacée à chaque changement de place du cookie mobile. */
        volatile int hitboxId;
        /** Zone remplacée : ses clics en retard sont bloqués sans compter. */
        volatile int oldHitboxId = Integer.MIN_VALUE;
        final Look look;
        /** Cookie mobile : place de l'objet, clics qui comptent à cette place, changement de place demandé. */
        Places.Offset offset = Places.Offset.ZERO;
        int hits;
        boolean jumpRequested;
        /** Taille multipliée (cookie géant). */
        double grow = 1;
        /** Tick du prochain envoi de pose. */
        int nextFrame;
        /** 1 entre le sommet du bond et le retour au repos. */
        int phase;
        /** Tick du dernier bond demandé (fil principal) et du dernier bond joué. */
        volatile int popRequested = Integer.MIN_VALUE;
        int popPlayed = Integer.MIN_VALUE;

        Shown(int entityId, int hitboxId, Look look) {
            this.entityId = entityId;
            this.hitboxId = hitboxId;
            this.look = look;
        }

        /** Premier envoi de pose dès le prochain passage du minuteur. */
        Shown starting(int now) {
            nextFrame = now;
            return this;
        }

        /** Le même objet à la même place, sous un autre aspect (changement de design). */
        Shown restyled(Look newLook, int now) {
            Shown copy = new Shown(entityId, hitboxId, newLook);
            copy.oldHitboxId = oldHitboxId;
            copy.offset = offset;
            copy.hits = hits;
            copy.grow = grow;
            return copy.starting(now);
        }
    }

    /** Le cookie bonus d'un joueur : un petit cookie doré près d'un clicker, à toucher avant {@code until}. */
    private static final class Bonus {
        final Clickers.Spot spot;
        final int entityId;
        final int hitboxId;
        final Places.Offset offset;
        final int until;
        final float size;
        int nextFrame;

        Bonus(Clickers.Spot spot, int entityId, int hitboxId, Places.Offset offset, int until, float size) {
            this.spot = spot;
            this.entityId = entityId;
            this.hitboxId = hitboxId;
            this.offset = offset;
            this.until = until;
            this.size = size;
        }
    }

    /** Un clic ; spot null : clic sur un joueur transparent, à faire traverser vers le cookie visé. */
    private record Click(View view, Clickers.Spot spot, int hitboxId, boolean left, boolean bonus) {
    }

    public ClickerDisplay(SHCookieClicker plugin) {
        this.plugin = plugin;
        this.crowd = new Crowd();
    }

    public void start() {
        if (task == null) {
            input = ClickerInput.register(this);
            crowd.start();
            task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1, 1);
        }
    }

    /** Arrêt du plugin : les objets disparaissent chez les joueurs, les joueurs masqués se revoient. */
    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        if (input != null) {
            ClickerInput.unregister(input);
            input = null;
        }
        crowd.stop();
        clearAll();
        clicks.clear();
        stableIds.clear();
    }

    /** Rechargement de la configuration ou des clickers : tout est remonté avec les nouveaux réglages. */
    public void reload() {
        Moving current = moving;
        if (current != null) {
            moving = new Moving(current.until(), places());
        }
        bonusPlaces.clear();
        clearAll();
        int now = Bukkit.getCurrentTick();
        for (Player player : Bukkit.getOnlinePlayers()) {
            update(player, now);
        }
    }

    // ---- cookie mobile (fil principal)

    /** Cookie mobile pendant {@code seconds} secondes, ou jusqu'à {@link #stopMoving()}. */
    public void startMoving(long seconds) {
        moving = new Moving(System.currentTimeMillis() + seconds * 1000L, places());
        plugin.events().suspend();
        reload();
    }

    /** Fin du cookie mobile ; faux s'il n'était pas en cours. */
    public boolean stopMoving() {
        if (moving == null) {
            return false;
        }
        moving = null;
        crowd.release();
        reload();
        return true;
    }

    /** Vrai pendant le cookie mobile (tournoi) : les évènements attendent. */
    public boolean isMoving() {
        return moving != null;
    }

    /** Places possibles autour de chaque clicker, d'après les blocs du monde. */
    private Map<Clickers.Spot, List<Places.Offset>> places() {
        MovingCookie settings = plugin.settings().movingCookie;
        Appearance look = plugin.appearance();
        Map<Clickers.Spot, List<Places.Offset>> places = new HashMap<>();
        for (Clickers.Spot spot : plugin.clickers().all()) {
            World world = Bukkit.getWorld(spot.world());
            if (world == null) {
                continue;
            }
            List<Places.Offset> around = Places.around(settings, spot.x() + 0.5, spot.y() + 0.5 + look.height(), spot.z() + 0.5,
                    (x, y, z) -> !world.getBlockAt(x, y, z).isPassable());
            if (around.isEmpty()) {
                plugin.getLogger().warning("Cookie mobile : aucune place libre autour du clicker " + spot.number() + ", il reste à sa place.");
            }
            places.put(spot, List.copyOf(around));
        }
        return places;
    }

    private void clearAll() {
        for (View view : views.values()) {
            destroyAll(view);
        }
        views.clear();
    }

    /** Retire chez le joueur tout ce que la vue lui a montré. */
    private static void destroyAll(View view) {
        for (Shown shown : view.shown.values()) {
            destroy(view.player, shown);
        }
        view.shown.clear();
        Bonus bonus = view.bonus;
        view.bonus = null;
        if (bonus != null) {
            ClickerPackets.destroy(view.player, bonus.entityId, bonus.hitboxId);
        }
    }

    private static void destroy(Player player, Shown shown) {
        if (shown.oldHitboxId != Integer.MIN_VALUE) {
            ClickerPackets.destroy(player, shown.entityId, shown.hitboxId, shown.oldHitboxId);
        } else {
            ClickerPackets.destroy(player, shown.entityId, shown.hitboxId);
        }
    }

    /**
     * Le joueur change de monde ou réapparaît. Le client a peut-être gardé les entités (réapparition dans le même
     * monde) : elles sont retirées, puis remontées au prochain passage. Sur le fil principal, comme le passage.
     */
    public void forget(Player player) {
        plugin.sync(() -> drop(player.getUniqueId()));
    }

    /** Départ du joueur : ses vues, ses numéros d'entité et son masquage disparaissent. */
    public void quit(Player player) {
        crowd.quit(player);
        UUID uuid = player.getUniqueId();
        plugin.sync(() -> {
            drop(uuid);
            stableIds.remove(uuid);
        });
    }

    private void drop(UUID uuid) {
        View view = views.remove(uuid);
        if (view != null) {
            destroyAll(view);
        }
    }

    /** Le joueur vient de changer de design : l'objet est remplacé sans attendre le prochain passage. */
    public void refresh(Player player) {
        plugin.sync(() -> update(player, Bukkit.getCurrentTick()));
    }

    /**
     * Un clic qui compte sur ce clicker (fil principal) : l'objet du joueur fait un bond ; en cookie mobile, il change
     * de place tous les « clics-par-place » clics.
     */
    public void pop(Player player, Clickers.Spot spot) {
        View view = views.get(player.getUniqueId());
        Shown shown = view == null ? null : view.shown.get(spot);
        if (shown == null) {
            return;
        }
        int now = Bukkit.getCurrentTick();
        if ((long) now - shown.popRequested >= POP_GAP_TICKS) {
            shown.popRequested = now;
        }
        if (moving != null && ++shown.hits >= plugin.settings().movingCookie.clicksPerPlace()) {
            shown.hits = 0;
            shown.jumpRequested = true;
        }
    }

    // ---- cookie géant et cookie bonus (fil principal)

    /** Cookie géant : l'objet du joueur grandit (ou revient à 1) autour de son centre. */
    public void grow(Player player, Clickers.Spot spot, double factor) {
        View view = views.get(player.getUniqueId());
        Shown shown = view == null ? null : view.shown.get(spot);
        if (shown == null) {
            return;
        }
        shown.grow = factor;
        int now = Bukkit.getCurrentTick();
        Appearance look = plugin.appearance();
        ClickerPackets.move(player, shown.entityId,
                Pose.at(look, shown.look.isBlock(), now + GROW_TICKS, 0, factor).shifted(shown.offset), GROW_TICKS);
        shown.phase = 0;
        shown.nextFrame = now + GROW_TICKS;
    }

    /**
     * Fait apparaître le cookie bonus du joueur près de ce clicker, à portée de clic si possible. Faux si le joueur
     * ne voit pas ce clicker, a déjà un cookie bonus ou s'il n'y a aucune place libre.
     */
    public boolean showBonus(Player player, Clickers.Spot spot, EventSettings.Bonus settings) {
        View view = views.get(player.getUniqueId());
        if (view == null || view.bonus != null || !view.shown.containsKey(spot)) {
            return false;
        }
        List<Places.Offset> places = bonusPlaces.computeIfAbsent(spot, key -> computeBonusPlaces(key, settings));
        if (places.isEmpty()) {
            return false;
        }
        Appearance look = plugin.appearance();
        double cx = spot.x() + 0.5;
        double cy = spot.y() + 0.5 + look.height();
        double cz = spot.z() + 0.5;
        Location eye = player.getEyeLocation();
        List<Places.Offset> reachable = new ArrayList<>();
        Places.Offset nearest = places.getFirst();
        double nearestDistance = Double.MAX_VALUE;
        for (Places.Offset offset : places) {
            double dx = cx + offset.x() - eye.getX();
            double dy = cy + offset.y() - eye.getY();
            double dz = cz + offset.z() - eye.getZ();
            double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (distance <= BONUS_REACH) {
                reachable.add(offset);
            }
            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearest = offset;
            }
        }
        Places.Offset offset = reachable.isEmpty() ? nearest : reachable.get(ThreadLocalRandom.current().nextInt(reachable.size()));
        int now = Bukkit.getCurrentTick();
        Bonus bonus = new Bonus(spot, ClickerPackets.newEntityId(), ClickerPackets.newEntityId(), offset, now + settings.lifeTicks(), settings.size());
        double x = cx + offset.x();
        double y = cy + offset.y();
        double z = cz + offset.z();
        ClickerPackets.spawn(player, bonus.entityId, x, y, z, Look.ofHead("defaut:" + look.texture(), Heads.texture(look.texture())),
                Pose.spin(now, BONUS_TURN_TICKS, bonus.size, 0), settings.glow());
        ClickerPackets.spawnHitbox(player, bonus.hitboxId, x, y - BONUS_HIT_SIZE / 2.0, z, BONUS_HIT_SIZE, BONUS_HIT_SIZE);
        bonus.nextFrame = now + 1;
        view.bonus = bonus;
        return true;
    }

    /** Places du cookie bonus : autour du clicker, hors de sa zone de clic, sans toucher de bloc plein. */
    private List<Places.Offset> computeBonusPlaces(Clickers.Spot spot, EventSettings.Bonus settings) {
        World world = Bukkit.getWorld(spot.world());
        if (world == null) {
            return List.of();
        }
        Appearance look = plugin.appearance();
        MovingCookie grid = new MovingCookie(1, BONUS_HIT_SIZE, settings.maxDistance(), 0.5, 1.0, 0, 1, 0);
        List<Places.Offset> around = Places.around(grid, spot.x() + 0.5, spot.y() + 0.5 + look.height(), spot.z() + 0.5,
                (x, y, z) -> !world.getBlockAt(x, y, z).isPassable());
        double clearX = look.hitWidth() / 2.0 + BONUS_HIT_SIZE / 2.0;
        double clearY = look.hitHeight() / 2.0 + BONUS_HIT_SIZE / 2.0;
        List<Places.Offset> places = new ArrayList<>();
        for (Places.Offset offset : around) {
            double flat = Math.hypot(offset.x(), offset.z());
            boolean outsideClickZone = Math.abs(offset.x()) >= clearX || Math.abs(offset.z()) >= clearX || Math.abs(offset.y()) >= clearY;
            if (outsideClickZone && flat >= settings.minDistance() && flat <= settings.maxDistance()) {
                places.add(offset);
            }
        }
        if (places.isEmpty()) {
            plugin.getLogger().warning("Cookie bonus : aucune place libre autour du clicker " + spot.number() + ".");
        }
        return List.copyOf(places);
    }

    /** Retire le cookie bonus du joueur (suspension des évènements). */
    public void removeBonus(Player player) {
        View view = views.get(player.getUniqueId());
        Bonus bonus = view == null ? null : view.bonus;
        if (bonus != null) {
            view.bonus = null;
            ClickerPackets.destroy(player, bonus.entityId, bonus.hitboxId);
        }
    }

    // ---- clics (fil réseau)

    /** Ce joueur voit cette entité en transparence (un autre joueur de la foule du cookie mobile). */
    boolean isGhost(UUID uuid, int entityId) {
        return crowd.isGhost(uuid, entityId);
    }

    /** Vrai si cette entité est la zone de clic (actuelle ou tout juste remplacée) d'un clicker de ce joueur, ou son cookie bonus. */
    boolean owns(UUID uuid, int entityId) {
        View view = views.get(uuid);
        if (view == null) {
            return false;
        }
        Bonus bonus = view.bonus;
        if (bonus != null && bonus.hitboxId == entityId) {
            return true;
        }
        for (Shown shown : view.shown.values()) {
            if (shown.hitboxId == entityId || shown.oldHitboxId == entityId) {
                return true;
            }
        }
        return false;
    }

    private static Clickers.Spot spotOf(View view, int hitboxId) {
        for (Map.Entry<Clickers.Spot, Shown> entry : view.shown.entrySet()) {
            if (entry.getValue().hitboxId == hitboxId) {
                return entry.getKey();
            }
        }
        return null;
    }

    /**
     * Un clic sur un joueur vu en transparence (cookie mobile) : il traverse, joué au prochain tick s'il passe par la zone
     * de clic du cookie. Vrai si l'entité est un de ces joueurs : le paquet ne va pas plus loin.
     */
    boolean throughGhost(UUID uuid, int entityId, boolean left) {
        if (!crowd.isGhost(uuid, entityId)) {
            return false;
        }
        View view = views.get(uuid);
        if (view == null) {
            return true;
        }
        if (!left) {
            long now = System.currentTimeMillis();
            if (now - view.rightAt < RIGHT_CLICK_GAP_MILLIS) {
                return true;
            }
            view.rightAt = now;
        }
        if (view.queued.incrementAndGet() > MAX_QUEUED_CLICKS) {
            view.queued.decrementAndGet();
            return true;
        }
        clicks.add(new Click(view, null, Integer.MIN_VALUE, left, false));
        return true;
    }

    /** Le clicker dont la zone de clic est sur la ligne du regard du joueur, à portée ; null s'il n'y en a pas. */
    private Clickers.Spot aimed(View view) {
        Player player = view.player;
        Location eye = player.getEyeLocation();
        org.bukkit.util.Vector dir = eye.getDirection();
        Appearance look = plugin.appearance();
        double width = hitWidth();
        double height = hitHeight();
        Clickers.Spot best = null;
        double bestDistance = THROUGH_REACH;
        for (Map.Entry<Clickers.Spot, Shown> entry : view.shown.entrySet()) {
            Clickers.Spot spot = entry.getKey();
            if (!spot.world().equals(player.getWorld().getName())) {
                continue;
            }
            Places.Offset offset = entry.getValue().offset;
            double cx = spot.x() + 0.5 + offset.x();
            double cy = spot.y() + 0.5 + look.height() + offset.y();
            double cz = spot.z() + 0.5 + offset.z();
            double distance = rayBox(eye.getX(), eye.getY(), eye.getZ(), dir.getX(), dir.getY(), dir.getZ(),
                    cx - width / 2, cy - height / 2, cz - width / 2, cx + width / 2, cy + height / 2, cz + width / 2);
            if (distance >= 0 && distance <= bestDistance) {
                bestDistance = distance;
                best = spot;
            }
        }
        return best;
    }

    /**
     * La zone de clic centrée là est à portée du joueur : la règle du jeu pour une vraie entité, de ses yeux à la boîte. Elle se
     * montre jusqu'à {@code apparence.rayon} blocs : un client modifié cliquerait sinon de n'importe où, sans venir au clicker.
     */
    private boolean inReach(Player player, Clickers.Spot spot, Places.Offset offset, double width, double height) {
        if (!spot.world().equals(player.getWorld().getName())) {
            return false;
        }
        AttributeInstance reach = player.getAttribute(Attribute.ENTITY_INTERACTION_RANGE);
        Location eye = player.getEyeLocation();
        double dx = eye.getX() - (spot.x() + 0.5 + offset.x());
        double dy = eye.getY() - (spot.y() + 0.5 + plugin.appearance().height() + offset.y());
        double dz = eye.getZ() - (spot.z() + 0.5 + offset.z());
        return boxDistance(dx, dy, dz, width, height) <= (reach == null ? 3.0 : reach.getValue()) + REACH_MARGIN;
    }

    /** Distance d'un point, donné depuis le centre de la boîte, à cette boîte ; 0 à l'intérieur. */
    static double boxDistance(double dx, double dy, double dz, double width, double height) {
        double x = Math.max(0, Math.abs(dx) - width / 2);
        double y = Math.max(0, Math.abs(dy) - height / 2);
        double z = Math.max(0, Math.abs(dz) - width / 2);
        return Math.sqrt(x * x + y * y + z * z);
    }

    /** Distance le long du rayon jusqu'à la boîte, -1 s'il la manque (méthode des tranches). */
    static double rayBox(double ox, double oy, double oz, double dx, double dy, double dz,
                         double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        double near = Double.NEGATIVE_INFINITY;
        double far = Double.POSITIVE_INFINITY;
        double[] o = {ox, oy, oz};
        double[] d = {dx, dy, dz};
        double[] lo = {minX, minY, minZ};
        double[] hi = {maxX, maxY, maxZ};
        for (int axis = 0; axis < 3; axis++) {
            if (Math.abs(d[axis]) < 1e-9) {
                if (o[axis] < lo[axis] || o[axis] > hi[axis]) {
                    return -1;
                }
                continue;
            }
            double t1 = (lo[axis] - o[axis]) / d[axis];
            double t2 = (hi[axis] - o[axis]) / d[axis];
            near = Math.max(near, Math.min(t1, t2));
            far = Math.min(far, Math.max(t1, t2));
        }
        if (near > far || far < 0) {
            return -1;
        }
        return Math.max(0, near);
    }

    /** Un clic sur la zone de clic ou le cookie bonus : joué au prochain tick, sur le fil principal. */
    void click(UUID uuid, int hitboxId, boolean left) {
        View view = views.get(uuid);
        if (view == null) {
            return;
        }
        Bonus bonus = view.bonus;
        boolean onBonus = bonus != null && bonus.hitboxId == hitboxId;
        Clickers.Spot spot = onBonus ? bonus.spot : spotOf(view, hitboxId);
        if (spot == null) {
            return;
        }
        if (!left) {
            long now = System.currentTimeMillis();
            if (now - view.rightAt < RIGHT_CLICK_GAP_MILLIS) {
                return;
            }
            view.rightAt = now;
        }
        if (view.queued.incrementAndGet() > MAX_QUEUED_CLICKS) {
            view.queued.decrementAndGet();
            return;
        }
        clicks.add(new Click(view, spot, hitboxId, left, onBonus));
    }

    private void playClicks() {
        for (Click click; (click = clicks.poll()) != null; ) {
            click.view.queued.decrementAndGet();
            Player player = click.view.player;
            if (!player.isOnline() || views.get(player.getUniqueId()) != click.view) {
                continue;
            }
            try {
                if (click.bonus) {
                    catchBonus(click.view, click.hitboxId);
                    continue;
                }
                Clickers.Spot spot = click.spot;
                if (spot == null) {
                    // A traversé un joueur transparent : compte seulement si le regard passe par la zone de clic
                    spot = aimed(click.view);
                    if (spot == null) {
                        continue;
                    }
                } else {
                    Shown shown = click.view.shown.get(spot);
                    if (shown == null || shown.hitboxId != click.hitboxId) {
                        // Zone remplacée depuis : le clic visait l'ancienne place du cookie mobile
                        continue;
                    }
                    if (!inReach(player, spot, shown.offset, hitWidth(), hitHeight())) {
                        continue;
                    }
                }
                if (click.left) {
                    plugin.clicks().leftClick(player, spot);
                } else {
                    plugin.clicks().rightClick(player);
                }
            } catch (RuntimeException exception) {
                plugin.getLogger().log(Level.SEVERE, "Clic de " + player.getName() + " impossible", exception);
            }
        }
    }

    private void catchBonus(View view, int hitboxId) {
        Bonus bonus = view.bonus;
        if (bonus == null || bonus.hitboxId != hitboxId
                || !inReach(view.player, bonus.spot, bonus.offset, BONUS_HIT_SIZE, BONUS_HIT_SIZE)) {
            return;
        }
        view.bonus = null;
        ClickerPackets.destroy(view.player, bonus.entityId, bonus.hitboxId);
        Appearance look = plugin.appearance();
        World world = Bukkit.getWorld(bonus.spot.world());
        if (world == null) {
            return;
        }
        Location at = new Location(world, bonus.spot.x() + 0.5 + bonus.offset.x(),
                bonus.spot.y() + 0.5 + look.height() + bonus.offset.y(), bonus.spot.z() + 0.5 + bonus.offset.z());
        plugin.events().caught(view.player, at);
    }

    // ---- minuteur

    private void tick() {
        Moving current = moving;
        if (current != null && System.currentTimeMillis() >= current.until()) {
            stopMoving();
            current = null;
        }
        Appearance look = plugin.appearance();
        int now = Bukkit.getCurrentTick();
        playClicks();
        if (now % SWEEP_TICKS == 0) {
            views.values().removeIf(view -> !view.player.isOnline());
            for (Player player : Bukkit.getOnlinePlayers()) {
                update(player, now);
            }
            if (current != null) {
                crowd.update(plugin.clickers().all(), plugin.settings().movingCookie.hideRadius());
            }
        }
        for (View view : views.values()) {
            for (Map.Entry<Clickers.Spot, Shown> entry : view.shown.entrySet()) {
                animate(view.player, entry.getKey(), entry.getValue(), look, now);
            }
            Bonus bonus = view.bonus;
            if (bonus != null) {
                animateBonus(view, bonus, now);
            }
        }
    }

    /** Montre, remplace ou retire les objets d'un joueur selon sa position et son design. */
    private void update(Player player, int now) {
        if (!player.isOnline()) {
            return;
        }
        Appearance look = plugin.appearance();
        Session session = plugin.sessions().get(player);
        Clickers clickers = plugin.clickers();
        View view = views.get(player.getUniqueId());
        if (session == null || !session.isLoaded() || !clickers.hasClickers(player.getWorld())) {
            if (view != null) {
                destroyAll(view);
                views.remove(player.getUniqueId());
            }
            return;
        }
        if (view == null) {
            view = new View(player);
            views.put(player.getUniqueId(), view);
        }
        // Un clicker retiré
        List<Clickers.Spot> spots = clickers.all();
        for (Map.Entry<Clickers.Spot, Shown> entry : new ArrayList<>(view.shown.entrySet())) {
            if (!spots.contains(entry.getKey())) {
                destroy(player, entry.getValue());
                view.shown.remove(entry.getKey());
            }
        }
        Look wanted = lookOf(player, look);
        Location at = player.getLocation();
        // Jamais plus loin que ce que le client a chargé
        int radius = Math.min(look.radius(), Math.max(16, (player.getViewDistance() - 1) * 16));
        String world = player.getWorld().getName();
        for (Clickers.Spot spot : spots) {
            if (!spot.world().equals(world)) {
                continue;
            }
            double dx = spot.x() + 0.5 - at.getX();
            double dy = spot.y() + 0.5 - at.getY();
            double dz = spot.z() + 0.5 - at.getZ();
            double distance = dx * dx + dy * dy + dz * dz;
            Shown shown = view.shown.get(spot);
            if (shown != null) {
                if (distance > (double) (radius + HIDE_MARGIN) * (radius + HIDE_MARGIN)) {
                    destroy(player, shown);
                    view.shown.remove(spot);
                    Bonus bonus = view.bonus;
                    if (bonus != null && bonus.spot.equals(spot)) {
                        view.bonus = null;
                        ClickerPackets.destroy(player, bonus.entityId, bonus.hitboxId);
                    }
                } else if (!shown.look.key().equals(wanted.key())) {
                    // Même zone de clic, un autre objet sous le même numéro
                    Shown restyled = shown.restyled(wanted, now);
                    ClickerPackets.destroy(player, shown.entityId);
                    spawnObject(player, spot, shown.entityId, wanted, look, restyled, now);
                    view.shown.put(spot, restyled);
                }
            } else if (distance <= (double) radius * radius) {
                Moving current = moving;
                Places.Offset offset = current == null ? Places.Offset.ZERO
                        : Places.next(current.at(spot), Places.Offset.ZERO, 0, ThreadLocalRandom.current());
                int[] ids = idsOf(player.getUniqueId(), spot);
                // Renvoyées sous les mêmes numéros : une copie restée chez le client est remplacée
                ClickerPackets.destroy(player, ids[0], ids[1]);
                spawnHitbox(player, spot, ids[1], offset, look);
                Shown fresh = new Shown(ids[0], ids[1], wanted);
                fresh.offset = offset;
                spawnObject(player, spot, ids[0], wanted, look, fresh, now);
                view.shown.put(spot, fresh.starting(now));
            }
        }
    }

    private int[] idsOf(UUID uuid, Clickers.Spot spot) {
        return stableIds.computeIfAbsent(uuid, key -> new ConcurrentHashMap<>())
                .computeIfAbsent(spot, key -> new int[]{ClickerPackets.newEntityId(), ClickerPackets.newEntityId()});
    }

    /** Montre l'objet au joueur, à la pose du moment. */
    private void spawnObject(Player player, Clickers.Spot spot, int id, Look wanted, Appearance look, Shown shown, int now) {
        ClickerPackets.spawn(player, id, spot.x() + 0.5, spot.y() + 0.5 + look.height(), spot.z() + 0.5, wanted,
                Pose.at(look, wanted.isBlock(), now, 0, shown.grow).shifted(shown.offset));
    }

    // Taille de la zone de clic : celle du cookie mobile s'il est en cours, sinon celle de l'apparence

    private float hitWidth() {
        return moving != null ? plugin.settings().movingCookie.hitSize() : plugin.appearance().hitWidth();
    }

    private float hitHeight() {
        return moving != null ? plugin.settings().movingCookie.hitSize() : plugin.appearance().hitHeight();
    }

    /** Zone de clic centrée sur l'objet. */
    private void spawnHitbox(Player player, Clickers.Spot spot, int id, Places.Offset offset, Appearance look) {
        float width = hitWidth();
        float height = hitHeight();
        double centerY = spot.y() + 0.5 + look.height() + offset.y();
        ClickerPackets.spawnHitbox(player, id, spot.x() + 0.5 + offset.x(), centerY - height / 2.0, spot.z() + 0.5 + offset.z(),
                width, height);
    }

    /**
     * Envoie la prochaine pose : le changement de place demandé (cookie mobile), sinon le bond demandé puis son retour
     * au repos, sinon le repos.
     */
    private void animate(Player player, Clickers.Spot spot, Shown shown, Appearance look, int now) {
        if (shown.jumpRequested) {
            shown.jumpRequested = false;
            Moving current = moving;
            if (current != null) {
                jump(player, spot, shown, current, look, now);
                return;
            }
        }
        int requested = shown.popRequested;
        if (requested != shown.popPlayed) {
            shown.popPlayed = requested;
            ClickerPackets.move(player, shown.entityId,
                    Pose.at(look, shown.look.isBlock(), now + POP_UP_TICKS, 1, shown.grow).shifted(shown.offset), POP_UP_TICKS);
            shown.phase = 1;
            shown.nextFrame = now + POP_UP_TICKS;
            return;
        }
        if (now < shown.nextFrame) {
            return;
        }
        int ticks = shown.phase == 1 ? POP_DOWN_TICKS : look.stepTicks();
        ClickerPackets.move(player, shown.entityId,
                Pose.at(look, shown.look.isBlock(), now + ticks, 0, shown.grow).shifted(shown.offset), ticks);
        shown.phase = 0;
        shown.nextFrame = now + ticks;
    }

    /** Cookie mobile : l'objet glisse vers une autre place, une zone de clic neuve l'y attend. */
    private void jump(Player player, Clickers.Spot spot, Shown shown, Moving current, Appearance look, int now) {
        MovingCookie settings = plugin.settings().movingCookie;
        shown.offset = Places.next(current.at(spot), shown.offset, settings.minDistance(), ThreadLocalRandom.current());
        int old = shown.hitboxId;
        int fresh = ClickerPackets.newEntityId();
        spawnHitbox(player, spot, fresh, shown.offset, look);
        if (shown.oldHitboxId != Integer.MIN_VALUE) {
            ClickerPackets.destroy(player, shown.oldHitboxId);
        }
        shown.oldHitboxId = old;
        shown.hitboxId = fresh;
        ClickerPackets.destroy(player, old);
        int ticks = settings.slideTicks();
        ClickerPackets.move(player, shown.entityId, Pose.at(look, shown.look.isBlock(), now + ticks, 0, shown.grow).shifted(shown.offset), ticks);
        shown.popPlayed = shown.popRequested;
        shown.phase = 0;
        shown.nextFrame = now + ticks;
    }

    /** Cookie bonus : il tourne vite, clignote sa dernière seconde et disparaît à la fin de son temps. */
    private void animateBonus(View view, Bonus bonus, int now) {
        Player player = view.player;
        if (now >= bonus.until) {
            view.bonus = null;
            ClickerPackets.destroy(player, bonus.entityId, bonus.hitboxId);
            return;
        }
        if (now < bonus.nextFrame) {
            return;
        }
        boolean blinking = bonus.until - now <= BONUS_BLINK_TICKS;
        int ticks = blinking ? 2 : BONUS_STEP_TICKS;
        float size = blinking && (now / 2) % 2 == 0 ? bonus.size * 0.55f : bonus.size;
        ClickerPackets.move(player, bonus.entityId, Pose.spin(now + ticks, BONUS_TURN_TICKS, size, 0), ticks);
        bonus.nextFrame = now + ticks;
    }

    // ---- design du joueur

    private Look lookOf(Player player, Appearance look) {
        Look fallback = Look.ofHead("defaut:" + look.texture(), Heads.texture(look.texture()));
        Profile profile = plugin.profiles().get(player.getUniqueId());
        long id = profile == null ? 0 : profile.selected(ShopKind.BLOCK_DESIGN);
        Designs.Block design = id <= 0 ? null : plugin.settings().block(id);
        if (design == null) {
            return fallback;
        }
        if (design.playerHead()) {
            return Look.ofHead("joueur:" + player.getUniqueId(), Heads.of(player));
        }
        if (design.block() == Material.PLAYER_HEAD) {
            return design.texture() == null ? fallback : Look.ofHead("texture:" + design.texture(), Heads.texture(design.texture()));
        }
        return Look.ofBlock(design.block());
    }
}
