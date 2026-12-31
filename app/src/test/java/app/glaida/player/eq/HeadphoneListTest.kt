package app.glaida.player.eq

import app.glaida.R
import app.glaida.data.UiText
import app.glaida.data.db.EqPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.pow
import kotlin.math.sqrt

class HeadphoneListTest {
    private val text = """
        |# About the file
        |>AKG K371
        |oratory1990	Harman Target	L105,5.5,0.71 P180,-1,1.1
        |>Röde Ø 1
        |AutoEQ	Measured by crinacle	H10000,-2,0.7
        |>Samsung Galaxy Buds2 Pro
        |AutoEQ	Measured by crinacle	P100,1,1
        |>Samsung Galaxy Buds2
        |AutoEQ	Measured by oratory1990	P100,1,1
        |AutoEQ	Measured by Rtings	P100,2,1
    """.trimMargin()
    private val list = HeadphoneList.read(text.byteInputStream())
    private val shipped = File("src/main/assets/${HeadphoneList.FILE}").inputStream().use(HeadphoneList::read)

    private fun names(query: String) = list.search(query).map { it.name }

    @Test fun `the file is read into headphones and their presets`() {
        assertEquals(listOf(1, 1, 1, 2), list.all.map { it.presets.size })
        val preset = list.all[0].presets.single()
        assertEquals("oratory1990 · Harman Target", preset.source)
        assertEquals(EqProfile(listOf(EqBand(EqBandType.LOW_SHELF, 105.0, 5.5, 0.71), EqBand(EqBandType.PEAK, 180.0, -1.0, 1.1))), preset.profile)
    }

    @Test fun `spaces, signs, capitals and accents don't matter, and the closest name comes first`() {
        for (query in listOf("galaxy buds 2", "BUDS-2", "samsung buds2 ")) assertEquals(query, listOf("Samsung Galaxy Buds2", "Samsung Galaxy Buds2 Pro"), names(query))
        assertEquals(listOf("Röde Ø 1"), names("rode o1"))
        assertEquals(4, names(" ").size)
        assertEquals(emptyList<String>(), names("buds 3"))
    }

    @Test fun `the source can be searched too`() {
        val found = list.search("buds2 oratory").single()
        assertEquals(listOf("Measured by oratory1990"), found.presets.map { it.details })
        assertEquals(listOf("AKG K371", "Samsung Galaxy Buds2"), names("oratory1990"))
    }

    @Test fun `signs, spaces and accents in the source don't matter either`() {
        val list = HeadphoneList.read(">One\nAutoEQ\tMeasured by Headphone.com Legacy\tP100,1,1\n>Two\nRenée\tRtings com target\tP100,1,1".byteInputStream())
        for (query in listOf("headphone.com", "Headphonecom", "headphone com")) assertEquals(query, listOf("One"), list.search(query).map { it.name })
        for (query in listOf("rtings.com", "renee")) assertEquals(query, listOf("Two"), list.search(query).map { it.name })
        assertTrue(shipped.search("headphone.com").sumOf { it.presets.size } >= 300)
    }

    @Test fun `only the chosen preset is marked, also when another has the same source`() {
        val headphone = HeadphoneList.read(">One\nAutoEQ\tMeasured by Rtings\tP100,1,1\nAutoEQ\tMeasured by Rtings\tP100,1.01,1".byteInputStream()).all.single()
        val sliders = headphone.presets.map { SimpleEq.closest(it.profile) }
        assertEquals("they can even have the same sliders", sliders[0], sliders[1])
        for (advanced in listOf(false, true)) for (chosen in headphone.presets) {
            val setup = EqSetup.decode(EqSetup(advanced).with(headphone, chosen).encode())
            assertEquals(listOf(chosen), headphone.presets.filter { setup.heardHeadphone!!.isFrom(headphone, it) })
        }
    }

    @Test fun `every preset in the app can be read and used`() {
        assertTrue("${shipped.all.size}", shipped.all.size > 6000)
        for (h in shipped.all) for (p in h.presets) {
            assertTrue(h.name, h.name.isNotBlank() && p.author.isNotBlank() && p.details.isNotBlank())
            assertTrue(h.name, p.profile.bands.isNotEmpty())
        }
        assertEquals("Samsung Galaxy Buds2 Pro", shipped.search("galaxy buds 2 pro").first().name)
    }

    @Test fun `the sliders come close to the presets`() {
        val points = List(200) { 20 * 800.0.pow(it / 199.0) }
        fun distance(a: EqProfile, b: EqProfile): Double {
            val (x, y) = EqCurve(a) to EqCurve(b)
            return sqrt(points.sumOf { (x.db(it) - y.db(it)).pow(2) } / points.size)
        }
        val presets = shipped.all.flatMap { it.presets }.filterIndexed { i, _ -> i % 100 == 0 }.map { it.profile }
        val off = presets.map { distance(it, SimpleEq.closest(it)) }.sorted()
        val flat = presets.map { distance(it, SimpleEq.FLAT) }.sorted()
        // In dB. It was 0.93 for the one in the middle and 1.6 for the last one, against 2.6 and more without an equalizer.
        assertTrue("${off[off.size / 2]}", off[off.size / 2] < 1.1)
        assertTrue("${off.last()}", off.last() < 2.0)
        assertTrue("${flat[flat.size / 2]}", off[off.size / 2] < flat[flat.size / 2] / 2)
    }

    @Test fun `sliders are found again, and always fit`() {
        for ((_, profile) in SimpleEq.PRESETS) assertEquals(profile, SimpleEq.closest(profile))
        val loud = SimpleEq.closest(EqProfile(listOf(EqBand(EqBandType.LOW_SHELF, 200.0, 30.0, 0.7))))
        assertEquals(loud, SimpleEq.fit(loud))
    }

    @Test fun `a chosen headphone is named until something changes, on its own tab`() {
        val headphone = list.all[0]
        val simple = EqSetup().with(headphone, headphone.presets[0])
        assertEquals(UiText.Plain("AKG K371"), simple.presetName(emptyList()))
        assertEquals(simple, EqSetup.decode(simple.encode()))
        assertEquals(UiText(R.string.preset_flat), simple.copy(advanced = true).presetName(emptyList()))
        val advanced = EqSetup(advanced = true).with(headphone, headphone.presets[0])
        assertEquals(headphone.presets[0].profile, advanced.own)
        assertNotNull(EqSetup.decode(advanced.encode()).heardHeadphone)
        val saved = listOf(EqPreset(1, "Mine", advanced = true, profile = advanced.own))
        assertEquals("the own name", UiText.Plain("Mine"), advanced.presetName(saved))
        assertNull(advanced.unsavedHeadphone(saved))
        assertNotNull("the other tab", simple.unsavedHeadphone(saved))
        val changed = advanced.with(EqProfile())
        assertNull(changed.heardHeadphone)
        assertEquals("it can be chosen again", "AKG K371", changed.headphone?.name)
    }
}
