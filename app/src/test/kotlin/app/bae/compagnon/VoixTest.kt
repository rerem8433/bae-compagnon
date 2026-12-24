package app.bae.compagnon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoixTest {
    @Test fun autreInterpretationSeulementPourSeDeplacer() {
        assertEquals("suivant", Voix.choose(listOf("suis vent", "suivent", "suivant")))
        assertEquals("Précédent", Voix.choose(listOf("président", "Précédent")))
        // la première est déjà une commande : on la garde
        assertEquals("pause", Voix.choose(listOf("pause", "suivant")))
        assertEquals("minuteur 10 minutes", Voix.choose(listOf("minuteur 10 minutes", "suivant")))
        // jamais une commande du moteur devinée dans les autres interprétations
        assertEquals("répond", Voix.choose(listOf("répond", "reprends", "stop")))
        // une conversation reste une conversation
        val longue = "on va voir ce soir avec les enfants"
        assertEquals(longue, Voix.choose(listOf(longue, "suivant")))
        assertEquals("", Voix.choose(emptyList()))
    }

    @Test fun reponseRapide() {
        for (s in listOf("suivant", "Suivante", "précédent", "répète", "étape suivante", "next")) assertTrue(s, Voix.isMove(s))
        for (s in listOf("suivant la recette", "pause", "stop", "reprends", "c'est ajouté", "")) assertFalse(s, Voix.isMove(s))
    }
}
