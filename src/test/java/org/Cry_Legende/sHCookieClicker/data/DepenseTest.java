package org.Cry_Legende.sHCookieClicker.data;

import org.Cry_Legende.sHCookieClicker.config.Upgrade;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** « Tout dépenser » achète comme quelqu'un qui prendrait un achat à la fois, le plus rentable à portée. */
class DepenseTest {

    private static Depense.Choix choix(int id, long prix, long hausse, long gain, long done) {
        return new Depense.Choix(ShopKind.DEFAULT, new Upgrade(id, null, prix, hausse, gain), done);
    }

    /** Le même résultat, un achat à la fois. */
    private static long[] unParUn(long cookies, List<Depense.Choix> choix) {
        long[] n = new long[choix.size()];
        while (true) {
            int meilleur = -1;
            double ratio = Double.MAX_VALUE;
            for (int i = 0; i < n.length; i++) {
                Upgrade u = choix.get(i).upgrade();
                long prix = u.priceAt(choix.get(i).done() + n[i]);
                if (prix <= cookies && (double) prix / u.gain() < ratio) {
                    meilleur = i;
                    ratio = (double) prix / u.gain();
                }
            }
            if (meilleur < 0) {
                return n;
            }
            cookies -= choix.get(meilleur).upgrade().priceAt(choix.get(meilleur).done() + n[meilleur]);
            n[meilleur]++;
        }
    }

    @Test
    void commeUnAchatALaFois() {
        Random hasard = new Random(1);
        for (int essai = 0; essai < 300; essai++) {
            List<Depense.Choix> choix = new ArrayList<>();
            for (int i = 0; i < 7; i++) {
                choix.add(choix(i, 30 + i * 330, 230 + i * 230, 2 + i * 2, hasard.nextInt(30)));
            }
            long cookies = hasard.nextInt(3_000_000);
            long[] attendu = unParUn(cookies, choix);
            long[] obtenu = new long[choix.size()];
            for (Depense.Ligne ligne : Depense.calculer(cookies, choix)) {
                obtenu[ligne.upgrade().id()] = ligne.count();
            }
            for (int i = 0; i < 7; i++) {
                assertEquals(attendu[i], obtenu[i], "essai " + essai + ", amélioration " + i + ", " + cookies + " cookies");
            }
        }
    }

    @Test
    void desMilliardsDeCookiesSansDepasser() {
        List<Depense.Choix> choix = List.of(choix(1, 30, 230, 2, 0), choix(2, 360, 460, 4, 5), choix(3, 500, 0, 1, 0));
        for (long cookies : new long[]{5_000_000_000L, 900_000_000_000_000L, Long.MAX_VALUE}) {
            long total = 0;
            for (Depense.Ligne ligne : Depense.calculer(cookies, choix)) {
                total += ligne.cout();
                assertTrue(total >= 0 && total <= cookies, "total " + total + " pour " + cookies);
            }
            assertTrue(total > 0);
        }
    }

    @Test
    void rienAPorteeRienAAcheter() {
        assertTrue(Depense.calculer(29, List.of(choix(1, 30, 230, 2, 0))).isEmpty());
    }
}
