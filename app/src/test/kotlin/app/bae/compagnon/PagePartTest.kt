package app.bae.compagnon

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PagePartTest {
    @Test fun scriptsEtStylesSeulement() {
        for (p in listOf("/guide.js", "/app.js", "/app.css")) assertTrue(p, MainActivity.isPagePart(p))
        for (p in listOf("/", "/api/state", "/api/image/a.js", "/manifest.webmanifest", "/icone.png")) assertFalse(p, MainActivity.isPagePart(p))
    }
}
