package tech.tarhun.glass.kaspi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TengeTest {
    @Test
    fun convertsTengeToTiynExactly() {
        assertEquals(12_345_670L, Tenge.parse("123 456,70"))
        assertEquals(-1_015L, Tenge.parse("−10.15"))
        assertEquals(1_205L, Tenge.parse("12,05"))
        assertEquals(0L, Tenge.parse("0"))
        assertEquals(999_999_999_999L, Tenge.parse("9 999 999 999,99"))
    }

    @Test
    fun rejectsMalformedAndOutOfRangeAmounts() {
        listOf("", "1,001", "1e3", "10,20.30", "12 34", "10000000000", "10 000 000 000", "100₸")
            .forEach { assertNull(it, Tenge.parse(it)) }
    }

    @Test
    fun formatsAmountsWithoutLosingMinorUnits() {
        assertEquals("126\u202F450\u00A0₸", Tenge.format(12_645_000L))
        assertEquals("−12,05\u00A0₸", Tenge.format(-1_205L))
        assertEquals("0\u00A0₸", Tenge.format(0))
        assertEquals(-1_205L, Tenge.parse(Tenge.inputText(-1_205L)))
    }
}
