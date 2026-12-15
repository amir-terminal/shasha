package app.shasha.core.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class CommunityLogosTest {
    private fun res(name: String) = javaClass.getResourceAsStream("/logos/$name")!!

    @Test
    fun `provider names match database names and alternative names`() {
        val ours = listOf("UK: SKY SPORTS NEWS ᴴᴰ", "AR: MBC FM ᴿᴬᵂ", "News 24", "FR: OLD CHANNEL", "Unknown TV")
        val wanted = ours.mapTo(HashSet()) { CommunityLogos.key(it) }
        val found = res("channels.json").use { CommunityLogos.candidates(it, wanted) }
        assertEquals(listOf("SkySportsNews.uk"), found[CommunityLogos.key("UK: SKY SPORTS NEWS ᴴᴰ")]?.map { it.id })
        assertEquals(2, found[CommunityLogos.key("News 24")]?.size)
        assertNull(found[CommunityLogos.key("FR: OLD CHANNEL")], "closed channels are skipped")
    }

    @Test
    fun `the best logo is a wide main-feed bitmap over https`() {
        val logos = res("logos.json").use { CommunityLogos.best(it, setOf("SkySportsNews.uk", "MBCFM.sa", "News24.za")) }
        assertEquals("https://example.org/ssn.png", logos["SkySportsNews.uk"]?.url)
        assertEquals("https://example.org/mbc.webp", logos["MBCFM.sa"]?.url)
        assertNull(logos["News24.za"], "plain http is skipped")
    }

    @Test
    fun `same name in several countries needs the provider's region`() {
        val both = listOf(CommunityLogos.Candidate("News24.za", "ZA"), CommunityLogos.Candidate("News24.in", "IN"))
        assertNull(CommunityLogos.pick(both, null))
        assertEquals("News24.in", CommunityLogos.pick(both, "IN")?.id)
        assertEquals("MBCFM.sa", CommunityLogos.pick(listOf(CommunityLogos.Candidate("MBCFM.sa", "SA"), CommunityLogos.Candidate("MBCFM.eg", "EG")), "AR")?.id)
    }
}
