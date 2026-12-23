package org.Cry_Legende.sHCookieClicker.data;

import org.Cry_Legende.sHCookieClicker.config.Upgrade;
import org.Cry_Legende.sHCookieClicker.util.Numbers;

import java.util.ArrayList;
import java.util.List;

/**
 * « Tout dépenser » : quoi acheter avec tous ses cookies, en prenant à chaque fois l'amélioration qui rend le plus de cookies
 * par clic pour son prix. Le prix d'une amélioration monte à chaque achat, sa rentabilité ne fait donc que baisser : tout ce
 * qui est plus rentable qu'un certain seuil s'achète, et ce seuil se cherche par dichotomie, sans compter les achats un à un.
 */
public final class Depense {

    /** Au plus tant d'achats d'une même amélioration en une fois : au-delà, le total des prix ne tient plus dans un nombre. */
    private static final long MAX = 1_000_000_000L;

    /** Une amélioration qu'on peut acheter, et combien de fois elle l'a déjà été. */
    public record Choix(ShopKind kind, Upgrade upgrade, long done) {
    }

    /** {@code count} achats d'une amélioration, pour {@code cout} cookies. */
    public record Ligne(ShopKind kind, Upgrade upgrade, long done, long count, long cout) {
    }

    private Depense() {
    }

    /** Ce qui s'achète avec {@code cookies} cookies ; vide quand rien n'est à portée. */
    public static List<Ligne> calculer(long cookies, List<Choix> choix) {
        List<Choix> utiles = choix.stream()
                .filter(c -> c.upgrade().gain() > 0 && c.upgrade().step() >= 0 && c.upgrade().priceAt(c.done()) > 0)
                .toList();
        long[] nombre = new long[utiles.size()];
        // loin sous la limite d'un nombre : un total saturé ne doit jamais passer pour « assez »
        cookies = Math.min(cookies, Long.MAX_VALUE / 4);
        // le plus haut « prix d'un cookie par clic » dont tous les achats tiennent ensemble dans les cookies
        double bas = 0;
        double haut = cookies;
        for (int tour = 0; tour < 200; tour++) {
            double seuil = bas + (haut - bas) / 2;
            long total = 0;
            for (Choix c : utiles) {
                total = Numbers.add(total, cout(c, jusqua(c, seuil)));
            }
            if (total <= cookies) {
                bas = seuil;
            } else {
                haut = seuil;
            }
        }
        long reste = cookies;
        for (int i = 0; i < nombre.length; i++) {
            nombre[i] = jusqua(utiles.get(i), bas);
            reste -= cout(utiles.get(i), nombre[i]);
        }
        // ce qui reste : un achat à la fois, le plus rentable encore à portée (quelques achats au plus)
        for (int tour = 0; tour < 10_000; tour++) {
            int choisi = -1;
            double meilleur = Double.MAX_VALUE;
            for (int i = 0; i < nombre.length; i++) {
                Choix c = utiles.get(i);
                long prix = c.upgrade().priceAt(c.done() + nombre[i]);
                double parCookie = (double) prix / c.upgrade().gain();
                if (prix <= reste && parCookie < meilleur && nombre[i] < MAX) {
                    choisi = i;
                    meilleur = parCookie;
                }
            }
            if (choisi < 0) {
                break;
            }
            Upgrade u = utiles.get(choisi).upgrade();
            long prix = u.priceAt(utiles.get(choisi).done() + nombre[choisi]);
            // à prix fixe, elle reste la plus rentable : tout ce qui est à portée d'un coup
            long fois = u.step() == 0 ? Math.min(reste / prix, MAX - nombre[choisi]) : 1;
            nombre[choisi] += fois;
            reste -= prix * fois;
        }
        List<Ligne> lignes = new ArrayList<>();
        for (int i = 0; i < nombre.length; i++) {
            if (nombre[i] > 0) {
                Choix c = utiles.get(i);
                lignes.add(new Ligne(c.kind(), c.upgrade(), c.done(), nombre[i], cout(c, nombre[i])));
            }
        }
        return lignes;
    }

    /** Combien d'achats de suite coûtent chacun au plus {@code seuil} cookies par cookie par clic gagné. */
    private static long jusqua(Choix c, double seuil) {
        Upgrade u = c.upgrade();
        double prixMax = seuil * u.gain();
        long premier = u.priceAt(c.done());
        if (prixMax < premier) {
            return 0;
        }
        if (u.step() == 0) {
            return MAX;
        }
        return Math.min(MAX, (long) Math.floor((prixMax - premier) / u.step()) + 1);
    }

    /** Le prix de {@code n} achats à la suite, saturé. */
    static long cout(Choix c, long n) {
        if (n <= 0) {
            return 0;
        }
        long premiers = Numbers.multiply(n, c.upgrade().priceAt(c.done()));
        long paires = n % 2 == 0 ? Numbers.multiply(n / 2, n - 1) : Numbers.multiply(n, (n - 1) / 2);
        return Numbers.add(premiers, Numbers.multiply(c.upgrade().step(), paires));
    }
}
