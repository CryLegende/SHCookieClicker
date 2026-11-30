<div align="center">

<img src="assets/logo.png" alt="SkyHand" width="140">

# SHCookieClicker

*Cookie Clicker de SkyHand : clicker du spawn, améliorations, designs, cookie doré, explosion de cookies et classement.*

<img src="https://img.shields.io/badge/Paper-26.3-f2a900?style=for-the-badge" alt="Paper 26.3"> <img src="https://img.shields.io/badge/Java-25-e76f00?style=for-the-badge" alt="Java 25"> <img src="https://img.shields.io/badge/SkyHand-Opale-3aa655?style=for-the-badge" alt="SkyHand Opale">

</div>

---

## Présentation

Cookie Clicker de SkyHand : clicker du spawn, améliorations, designs, cookie doré, explosion de cookies et classement.

Utilisé sur : **Opale**.

## Fonctionnement

- **Clic gauche** sur un clicker : des cookies, autant que les cookies par clic du joueur.
- **Clic droit** : le menu, avec la boutique d'améliorations (des cookies par clic en plus, prix qui monte à chaque
  achat ; shift-clic pour dix achats d'un coup), la boutique **VipElite** et les **designs** : bloc ou tête qui flotte
  au-dessus du clicker, et effet de coup. Un design s'achète une fois, puis se sélectionne ou se retire. Les menus gardent la mise
  en page de SkyHand (cadre noir) pour tout le monde.
- Au hasard d'un clic : le **cookie doré** (les clics rapportent le double pendant une minute) ou l'**explosion de
  cookies** (vingt cookies à ramasser, vus du seul joueur, dix fois les cookies par clic chacun).
- Des **évènements** pour que quelque chose arrive souvent : série, cookie bonus, frénésie, cookie géant, fournée
  commune (voir plus bas).
- **Anti-autoclic** : au-delà de 12 clics par seconde, les clics ne rapportent plus rien jusqu'à ce que le joueur
  ralentisse. **Anti-AFK** : un joueur qui n'a pas changé de bloc depuis 15 secondes ne gagne plus rien.
- Les réglages, les boutiques et les sons sont dans `config.yml` (son en-tête décrit tout), les textes dans
  `messages.yml`, les menus dans `menus.yml`, les clickers dans `locations.yml`.

## Le clicker : un objet qui flotte et sa zone de clic

Un clicker n'a **aucun bloc**. `locations.yml` donne seulement sa case ; au-dessus de son centre (`apparence.hauteur`)
flotte une **tête de cookie** (le design de tous les joueurs qui n'en ont pas choisi) ou le bloc ou la tête choisis
dans la boutique des designs. C'est une entité d'affichage (item display pour une tête, block display pour un bloc), et
autour d'elle une **zone de clic** invisible, plus large que l'objet (1,6 x 1,6 blocs par défaut) : une entité
interaction. Les deux sont **envoyées en paquets** à chaque joueur, qui voit les siennes : le serveur n'en garde aucune
et rien n'est écrit dans le monde. Les clics sur la zone sont lus dans les paquets (clic gauche : un cookie ; clic
droit : le menu) et joués au tick suivant sur le fil principal.

- Au repos, l'objet tourne sur lui-même (un tour en 8 secondes) en montant et en descendant doucement. Un paquet de
  quelques dizaines d'octets toutes les 5 ticks et par joueur : le client lisse le mouvement entre deux envois.
- À chaque clic qui compte, il fait un bond (plus grand et plus haut un instant), au plus un tous les 3 ticks, vu du
  seul joueur qui clique. Un clic refusé (trop rapide, immobile) ne le fait pas bondir.
- Un joueur le voit à moins de `apparence.rayon` blocs (jamais plus loin que sa distance de vue), le perd un peu plus
  loin (pas de clignotement), et le retrouve en revenant. Il est remonté après un changement de monde, une
  réapparition, un rechargement (`/shcookieclicker reload`) ; au déchargement du plugin il disparaît chez tout le monde.
- **Jamais de copie figée chez le client** : une réapparition dans le même monde laisse au client les entités qu'il
  avait. Les vues ne changent que sur le fil principal, une vue n'est jamais oubliée sans que ses entités soient
  retirées chez le joueur (retirer une entité que le client a déjà oubliée ne lui coûte rien), et l'objet comme la zone
  de clic gardent le même numéro d'entité pour un joueur jusqu'à son départ : un objet renvoyé remplace toujours celui
  que le client aurait encore.
- Il demande le plugin **packetevents**, sans lequel le plugin ne démarre pas. Réglages : `apparence` dans `config.yml`.
- `/shcookieclicker set clicker <n>` prend toujours le bloc cliqué comme repère : le clicker est sa case, l'objet
  flotte à `hauteur` au-dessus de son centre ; le bloc lui-même peut être de l'air.

## Cookie mobile (tournois)

`/shcookieclicker moving <secondes>` : pendant ce temps, la zone de clic rétrécit (`cookie-mobile.zone-de-clic`,
0,8 bloc) et l'objet de chaque joueur change de place tous les `clics-par-place` clics qui comptent (3). Un autoclic,
qui clique toujours au même endroit, ne touche plus rien : il faut viser. Le nombre de clics sur le clicker devient
une mesure d'adresse, la même pour tous, quelles que soient les améliorations.

- Places : une grille au quart de bloc autour de la place habituelle (`ecart-cote` 2, `ecart-bas` 1,25, `ecart-haut`
  1,75 blocs), calculée au lancement d'après les blocs du monde ; une place où la zone toucherait un bloc plein est
  écartée. Deux
  places de suite sont à au moins `distance-minimale` (1 bloc). L'objet glisse vers la nouvelle place en
  `deplacement-ticks` (2).
- À chaque changement de place, la zone de clic est remplacée par une neuve : un clic envoyé avant que le joueur ait vu
  la nouvelle place vise l'ancienne zone et ne compte pas (il est bloqué, sans cookie ni bond).
- **Joueurs transparents entre eux** : les joueurs à moins de `masquer-joueurs-rayon` blocs (12) d'un clicker se
  voient en fantômes entre eux (une quinzaine de joueurs sur un cookie qui bouge se gênaient). Tout passe par des
  paquets propres à chacun (`GhostView`) : chez lui seul, les autres sont invisibles (drapeau des métadonnées), sans
  armure ni objet en main, et rangés avec lui dans une équipe qui voit ses invisibles ; l'équipe que leur donnait TAB
  est notée au passage et rendue à la fin. Les joueurs plus loin les voient normalement ; le pseudo flottant
  d'UnlimitedNametags reste. Un clic sur un fantôme ne va pas plus loin : il compte s'il passe par la zone de clic du
  cookie (rayon tiré des yeux du joueur, 3,6 blocs au plus). S'éloigner, la fin du mode, un départ ou l'arrêt du plugin
  rendent tout le monde visible. 0 : personne n'est transparent.
- Ni cookie doré, ni explosion, ni évènement pendant le mode : le cookie qui bouge est déjà l'évènement. Le reste ne
  change pas : 12 clics par seconde au plus, anti-AFK, designs.
- Le mode s'arrête seul au bout du temps donné, ou par `/shcookieclicker moving off`. Il ne survit pas à un
  rechargement du plugin.
- SHFastTournament le lance avec le tournoi `Cookie-mobile` (type `PLACEHOLDER` sur `%cookieclicker_clickerclicks%`) :
  `start-commands: shcookieclicker moving %seconds%`, `end-commands: shcookieclicker moving off`.

## Évènements

Section `evenements` de `config.yml` (`actif: false` : seulement le cookie doré et l'explosion) ;
textes dans `messages.yml` (`serie`, `cookie-bonus`, `frenesie`, `cookie-geant`, `fournee`), un son par évènement dans
`sons`. Un seul évènement par clic, et un clic qui a déjà donné un palier, un cookie géant réussi ou une fournée n'en
tire pas d'autre.

- **Série** : des clics qui comptent à moins de 1,5 s l'un de l'autre. Affichée au bout de la barre d'action à partir
  de 10 ; tous les 100 clics de série, un bonus de cookies par clic × 3 × numéro du palier (au plus 5), son plus aigu à
  chaque palier. Un clic refusé ou une pause l'arrête (« Série terminée » si un palier a été atteint).
- **Cookie bonus** : un petit cookie doré lumineux apparaît 3 s près du clicker, à portée de clic du joueur, vu de lui
  seul (paquets, comme l'objet du clicker ; il clignote sa dernière seconde). Le toucher rapporte les cookies par clic
  × un multiplicateur tiré au sort (×10 55 %, ×25 27 %, ×50 12 %, ×150 5 %, ×500 1 % = jackpot, avec titre).
  Un clic sur 250 ; **garantie** : après 400 clics qui comptent sans aucun évènement, il arrive à coup sûr.
- **Frénésie** : 8 s où les clics rapportent ×5 (×10 avec le cookie doré), un clic sur 2 000.
- **Cookie géant** : l'objet grossit (×1,8), barre de boss « 12/40 · 5 s » : 40 touches en 8 s rapportent les cookies
  par clic × 100 ; raté, la barre d'action dit combien (« raté de peu » à partir des trois quarts). Un clic sur 1 500.
- **Fournée commune** : les clics qui comptent de tous les joueurs remplissent une jauge de 2 500 (barre de boss
  montrée à qui a cliqué depuis moins de 30 s près d'un clicker) ; pleine, le cookie doré pendant 20 s pour chaque
  joueur qui a cliqué dans la dernière minute.

Ordre de grandeur pour un joueur actif (7 clics/s, sans fournée) : environ +35 % de cookies par rapport aux seuls
cookie doré et explosion, et un évènement toutes les 25 s en moyenne en plus des paliers de série.

## Placeholders

`%cookieclicker_cookies%`, `%cookieclicker_perclick%`, `%cookieclicker_clickerclicks%` et `%cookieclicker_place%`
(place au classement des cookies, `N/A` sans cookie). La casse du nom ne compte pas. Les nombres sont écrits
`1,234,567` : ajLeaderboards, QuestCreator (`%shraw_...%`) et les scripts de PlaceholderAPI les relisent tels
quels. Dans les textes du plugin, ils sont écrits `1 234 567`.

## Données

La base est `cookieclicker.db` (SQLite) ou MySQL, tables `cookieclicker_players`, `cookieclicker_shops` et
`cookieclicker_migrations`. `cookieclicker_shops.ITEMS_PURCHASED` est le nombre d'achats d'une amélioration (1 pour
un design) et `SHOP_ID` vaut `DEFAULT`, `PREMIUM`, `BLOCK_DESIGN`, `HIT_PARTICLE_DESIGN` ou `MENU_DESIGN`.

- Toute la base est lue au démarrage ; ensuite la mémoire fait foi. Un joueur n'a de profil qu'à partir de sa première
  action au clicker.
- Les profils modifiés partent par lots, en une transaction, sur un fil à part : toutes les 60 secondes, au départ
  d'un joueur et à l'arrêt. Un clic ne touche jamais la base.
- Les clics arrivent sur le fil du monde du clicker (mondes en parallèle de DivineMC) : chaque profil a son verrou,
  les commandes et ce qui touche à d'autres mondes passent par le fil principal.
- Il n'y a pas de fonds de menu à acheter : la colonne `MENU_DESIGN` et les lignes du même nom sont conservées en
  base, sans effet.

## Mode réseau

Avec **SHNetwork** installé (et `reseau.actif: true`), plusieurs serveurs partagent la progression : elle est dans la
base de la section `reseau`, relue à l'arrivée d'un joueur une fois que l'autre serveur a fini de l'écrire (barrière de
SHNetwork), écrite à son départ. `modify` et `reset` visant un joueur connecté ailleurs lui sont transmis. Le fichier
SQLite se copie une fois avec `/shcookieclicker import`. Sans SHNetwork, rien de tout cela n'est chargé. Tables à créer à
la main (droits limités) : `sql/schema.sql`.

## Têtes

Le design « Votre tête » prend le skin du joueur dans **SHSkins** (facultatif) ; sans lui, le profil reçu à la connexion.
Aucune requête à Mojang.

## Dépendances

- Obligatoires : `packetevents`
- Optionnelles : `Multiverse-Core`, `PlaceholderAPI`, `SHNetwork`, `SHSkins`

## Commandes

| Commande | Alias | Description | Permission |
|---|---|---|---|
| `/cookies [joueur]` | `/cookie` | Statistiques du Cookie Clicker du joueur, ou d'un autre joueur. | `shcookieclicker.use` |
| `/shcookieclicker reload` | `/cookieclicker` | Relit les fichiers ; un fichier illisible ne change rien. `base-de-donnees` et `reseau` demandent un redémarrage. | `shcookieclicker.admin.reload` |
| `/shcookieclicker list` | `/cookieclicker` | Liste des clickers (clic : téléportation). | `shcookieclicker.admin.list` |
| `/shcookieclicker set clicker <n>` | `/cookieclicker` | Puis clic droit sur un bloc. | `shcookieclicker.admin.set` |
| `/shcookieclicker remove clicker <n>` | `/cookieclicker` | Retire le clicker. | `shcookieclicker.admin.remove` |
| `/shcookieclicker modify <joueur> <add\|set\|remove> <COOKIES\|PER_CLICK\|CLICKER_CLICKS> <n>` | `/cookieclicker` | Modifie la progression d'un joueur. | `shcookieclicker.admin.modify` |
| `/shcookieclicker reset <joueur>` | `/cookieclicker` | Remet à zéro la progression d'un joueur. | `shcookieclicker.admin.reset` |
| `/shcookieclicker moving <secondes\|off>` | `/cookieclicker` | Cookie mobile pendant ce nombre de secondes ; `off` : arrêt. | `shcookieclicker.admin.moving` |
| `/shcookieclicker import` | `/cookieclicker` | Mode réseau : copie le fichier SQLite dans la base du réseau, sans rien écraser. | `shcookieclicker.admin.import` |

`/shcookieclicker stats [joueur]` marche aussi. Toutes les sous-commandes marchent depuis la console, sauf `set`.

## Permissions

| Permission | Description | Par défaut |
|---|---|---|
| `shcookieclicker.use` | /cookies, statistiques du Cookie Clicker | `true` |
| `shcookieclicker.premium` | Boutique VipElite du Cookie Clicker | `op` |
| `shcookieclicker.admin` | Toute l'administration du Cookie Clicker | `op` |
| `shcookieclicker.admin.reload` | /shcookieclicker reload | `op` |
| `shcookieclicker.admin.list` | /shcookieclicker list | `op` |
| `shcookieclicker.admin.set` | /shcookieclicker set clicker | `op` |
| `shcookieclicker.admin.remove` | /shcookieclicker remove clicker | `op` |
| `shcookieclicker.admin.modify` | /shcookieclicker modify | `op` |
| `shcookieclicker.admin.reset` | /shcookieclicker reset | `op` |
| `shcookieclicker.admin.moving` | /shcookieclicker moving (cookie mobile) | `op` |
| `shcookieclicker.admin.import` | /shcookieclicker import (mode réseau) | `op` |

## Configuration

Fichiers par défaut, avec des valeurs d'exemple. Cliquez sur un fichier pour l'ouvrir :

<pre>
plugins/SHCookieClicker/
├── <a href="src/main/resources/config.yml">config.yml</a>   réglages, boutiques, sons (l'en-tête décrit tout)
├── <a href="src/main/resources/menus.yml">menus.yml</a>   mise en page des menus
└── <a href="src/main/resources/messages.yml">messages.yml</a>   textes du plugin
</pre>

Les clickers posés sont gardés dans `locations.yml`, créé par le plugin.

## Compilation

Java 25 et Maven :

```bash
mvn clean package
```

Le jar est généré dans `target/`.

SHSkins et SHNetwork doivent être dans le dépôt Maven local (`mvn install` dans `SHSkins-Velocity` et `SHNetwork`). packetevents vient du dépôt CodeMC.

Le test `ServerDatabaseTest` relit et réécrit la copie d'une vraie base : `mvn test -Dcookieclicker.db=chemin/vers/cookieclicker.db` (jamais versionnée).

---

<div align="center">

<sub>Développé par <b>Cry_Legende</b> pour le serveur <b>SkyHand</b> · Tous droits réservés</sub>

</div>
