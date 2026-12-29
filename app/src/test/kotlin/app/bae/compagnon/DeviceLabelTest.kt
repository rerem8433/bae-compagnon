package app.bae.compagnon

import org.junit.Assert.assertEquals
import org.junit.Test

/** Le nom envoyé à l'appairage doit être reconnu par Bae (règle recopiée de Pairing.deviceName, Bae 1.8.0). */
class DeviceLabelTest {
    private fun shownByBae(label: String): String? =
        Regex("Android [^;)]*;\\s*([^;)]+?)(?:\\s+Build/[^;)]*)?\\)").find(label)?.groupValues?.get(1)?.trim()?.take(30)

    @Test fun nomLisible() = assertEquals("Compagnon Pixel 8", shownByBae(MainActivity.deviceLabel("16", "Pixel 8")))
    @Test fun caracteresGenants() = assertEquals("Compagnon Tél de Léa 2", shownByBae(MainActivity.deviceLabel("16", "Tél de Léa (2);")))
    @Test fun nomLong() = assertEquals("Compagnon Un très long nom de", shownByBae(MainActivity.deviceLabel("6.0", "Un très long nom de téléphone")))
    @Test fun nomVide() = assertEquals("Compagnon", shownByBae(MainActivity.deviceLabel("16", " ")))
}
