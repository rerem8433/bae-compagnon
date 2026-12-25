package app.bae.compagnon

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CodeTest {
    @Test fun quatreOuSixChiffres() {
        for (c in listOf("0123", "012345")) assertTrue(c, MainActivity.CODE.matches(c))
        for (c in listOf("", "123", "12345", "1234567", "12a456")) assertFalse(c, MainActivity.CODE.matches(c))
    }
}
