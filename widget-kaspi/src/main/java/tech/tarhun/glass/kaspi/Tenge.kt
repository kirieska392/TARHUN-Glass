package tech.tarhun.glass.kaspi

import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

object Tenge {
    private val inputPattern =
        Regex("""[+\-−]?(?:[0-9]{1,10}|[0-9]{1,3}(?: [0-9]{3}){1,3})(?:[,.][0-9]{1,2})?""")
    private val maxMinorUnits = 999_999_999_999L
    private val symbols = DecimalFormatSymbols(Locale.ROOT).apply {
        groupingSeparator = '\u202F'
        decimalSeparator = ','
        minusSign = '−'
    }

    fun parse(input: String): Long? {
        val normalized = input.trim()
            .replace('\u00A0', ' ')
            .replace('\u202F', ' ')
        if (!inputPattern.matches(normalized)) return null
        val decimal = normalized.replace(" ", "").replace(',', '.').replace('−', '-')
        return decimal.toBigDecimalOrNull()?.movePointRight(2)?.longValueExact()
            ?.takeIf { it in -maxMinorUnits..maxMinorUnits }
    }

    fun format(minorUnits: Long): String {
        val amount = DecimalFormat("#,##0.##", symbols).format(BigDecimal.valueOf(minorUnits, 2))
        return "$amount\u00A0₸"
    }

    fun inputText(minorUnits: Long?): String =
        minorUnits?.let { BigDecimal.valueOf(it, 2).stripTrailingZeros().toPlainString().replace('.', ',') }
            .orEmpty()
}
