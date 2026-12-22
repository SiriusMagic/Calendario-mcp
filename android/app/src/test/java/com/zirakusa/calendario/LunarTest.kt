package com.zirakusa.calendario

import com.zirakusa.calendario.data.Hijri
import com.zirakusa.calendario.data.Lunar
import com.zirakusa.calendario.data.LunarDate
import com.zirakusa.calendario.data.LunarFestival
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** The Chinese lunar calendar and the Islamic date, computed on the phone, against well-known dates. */
class LunarTest {
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)

    @Test fun lunarNewYears() {
        listOf(d(1985, 2, 20), d(2000, 2, 5), d(2010, 2, 14), d(2015, 2, 19), d(2019, 2, 5), d(2020, 1, 25), d(2021, 2, 12),
            d(2022, 2, 1), d(2023, 1, 22), d(2024, 2, 10), d(2025, 1, 29), d(2026, 2, 17), d(2027, 2, 6), d(2028, 1, 26),
            d(2029, 2, 13), d(2030, 2, 3)).forEach { day ->
            assertEquals(day.toString(), LunarDate(day.year, 1, false, 1), Lunar.of(day))
            assertEquals(day.toString(), LunarFestival.NEW_YEAR, Lunar.festival(day))
            assertEquals(LunarFestival.NEW_YEARS_EVE, Lunar.festival(day.minusDays(1)))
        }
    }

    @Test fun leapMonthsAndFestivals() {
        assertEquals(LunarDate(2020, 4, true, 1), Lunar.of(d(2020, 5, 23)))    // leap 4th month of 2020
        assertEquals(LunarDate(2023, 2, true, 1), Lunar.of(d(2023, 3, 22)))    // leap 2nd month of 2023
        assertEquals(LunarDate(2025, 6, true, 1), Lunar.of(d(2025, 7, 25)))    // leap 6th month of 2025
        assertEquals(LunarDate(2025, 7, false, 1), Lunar.of(d(2025, 8, 23)))
        assertEquals(LunarDate(1987, 6, true, 1), Lunar.of(d(1987, 7, 26)))    // leap 6th month of 1987
        assertEquals(LunarDate(2018, 10, false, 1), Lunar.of(d(2018, 11, 8)))  // new moon 2 minutes after midnight in Beijing
        assertEquals(LunarDate(1954, 1, false, 1), Lunar.of(d(1954, 2, 3)))
        assertEquals(LunarFestival.MID_AUTUMN, Lunar.festival(d(2024, 9, 17)))
        assertEquals(LunarFestival.MID_AUTUMN, Lunar.festival(d(2025, 10, 6)))
        assertEquals(LunarFestival.DRAGON_BOAT, Lunar.festival(d(2025, 5, 31)))
        assertEquals(LunarFestival.LANTERN, Lunar.festival(d(2026, 3, 3)))
        assertEquals(6, Lunar.of(d(2026, 2, 17))!!.animal)                     // 2026: year of the Horse (branch 6)
        assertEquals(4, Lunar.of(d(2024, 2, 10))!!.animal)                     // 2024: Dragon
        assertNull(Lunar.of(d(1850, 1, 1)))
    }

    @Test fun solarTerms() {
        assertEquals(0, Lunar.solarTerm(d(2026, 2, 4)))     // Inicio de la primavera
        assertEquals(3, Lunar.solarTerm(d(2026, 3, 20)))    // equinox of March
        assertEquals(9, Lunar.solarTerm(d(2025, 6, 21)))   // June solstice
        assertEquals(21, Lunar.solarTerm(d(2025, 12, 21)))  // December solstice
        assertNull(Lunar.solarTerm(d(2026, 2, 5)))
        val terms = (0L until 365L).mapNotNull { Lunar.solarTerm(d(2026, 1, 1).plusDays(it)) }
        assertEquals(24, terms.size); assertEquals((0..23).toSet(), terms.toSet())
    }

    @Test fun islamicDate() {
        assertEquals(Hijri.Date(1446, 9, 1), Hijri.of(d(2025, 3, 1)))         // 1 Ramadan 1446
        assertEquals(Hijri.Date(1446, 9, 2), Hijri.of(d(2025, 3, 1), 1))
        assertEquals(Hijri.Date(1446, 9, 3), Hijri.of(d(2025, 3, 1), 5))       // the adjustment stops at +2
    }
}
