package app.shasha.core.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class KidsPolicyTest {
    @Test
    fun `reads common rating systems`() {
        mapOf("G" to 0, "PG" to 8, "PG-13" to 13, "R" to 17, "TV-Y7" to 7, "TV-MA" to 17, "tv_14" to 14,
            "12+" to 12, "FSK 16" to 16, "18" to 18, "U" to 0, "Y7" to 7).forEach { (r, age) -> assertEquals(age, KidsPolicy.minimumAge(r), r) }
        listOf(null, "", "Unrated", "NR").forEach { assertNull(KidsPolicy.minimumAge(it), it.toString()) }
    }

    @Test
    fun `limit allows ratings up to its age and hides unknown ones`() {
        assertTrue(KidsPolicy.allows("PG", AgeLimit.AGE_12))
        assertTrue(KidsPolicy.allows("12", AgeLimit.AGE_12))
        assertFalse(KidsPolicy.allows("PG-13", AgeLimit.AGE_12))
        assertFalse(KidsPolicy.allows(null, AgeLimit.AGE_18))
        assertTrue(KidsPolicy.allows("R", AgeLimit.AGE_18))
    }

    @Test
    fun `recognises kids groups in several languages`() {
        listOf("Kids Zone", "CHILDREN", "Cartoons HD", "أطفال", "Kinder TV").forEach { assertTrue(KidsPolicy.isKidsGroup(it), it) }
        listOf("News", "Sports", "Movies").forEach { assertFalse(KidsPolicy.isKidsGroup(it), it) }
    }
}
