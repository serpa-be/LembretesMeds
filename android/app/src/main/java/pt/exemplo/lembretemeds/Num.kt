package pt.exemplo.lembretemeds

import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

object Num {
    fun arredondar(v: Double): Double = Math.round(v * 100.0) / 100.0

    fun formatar(v: Double): String {
        val r = arredondar(v)
        if (r == floor(r)) return r.toLong().toString()
        return String.format(Locale.forLanguageTag("pt-PT"), "%.2f", r).trimEnd('0').trimEnd(',')
    }

    fun comprimidosTexto(v: Double): String =
        if (abs(v - 1.0) < 0.0001) "1 comprimido" else "${formatar(v)} comprimidos"

    /** Aceita "0,5" e "0.5". Devolve null se vazio, inválido ou negativo. */
    fun parse(s: String): Double? {
        val t = s.trim().replace(',', '.')
        if (t.isEmpty()) return null
        val v = t.toDoubleOrNull() ?: return null
        return if (v.isFinite() && v >= 0.0) v else null
    }
}
