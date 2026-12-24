package org.Cry_Legende.sHCookieClicker.game;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Distance des yeux du joueur à la zone de clic : c'est elle qui dit si un clic est à portée. */
class ReachTest {
    /** Portée d'un joueur (3) et marge du jeu (3). */
    private static final double MAX = 6.0;

    @Test
    void distanceFromThePointToTheBox() {
        assertEquals(0, ClickerDisplay.boxDistance(0, 0, 0, 1.6, 1.6), 1e-9);
        assertEquals(0, ClickerDisplay.boxDistance(0.8, -0.8, 0.8, 1.6, 1.6), 1e-9);
        // À 3,8 blocs du centre d'une zone large de 1,6 : 3 blocs du bord
        assertEquals(3, ClickerDisplay.boxDistance(3.8, 0, 0, 1.6, 1.6), 1e-9);
        assertEquals(3, ClickerDisplay.boxDistance(0, -3.8, 0, 1.6, 1.6), 1e-9);
        // En coin : 3 de côté et 4 de haut depuis le bord, 5 en diagonale
        assertEquals(5, ClickerDisplay.boxDistance(3.8, 4.8, 0, 1.6, 1.6), 1e-9);
    }

    @Test
    void aClickFromFarAwayIsOutOfReach() {
        // Le clicker se voit jusqu'à 40 blocs : un client modifié peut cliquer dessus sans s'approcher
        assertTrue(ClickerDisplay.boxDistance(40, 0, 0, 1.6, 1.6) > MAX);
        assertTrue(ClickerDisplay.boxDistance(7, 0, 0, 1.6, 1.6) > MAX);
        // Un joueur au bout de sa portée, avec le retard de sa connexion
        assertTrue(ClickerDisplay.boxDistance(4.5, 0.5, 1, 1.6, 1.6) < MAX);
    }
}
