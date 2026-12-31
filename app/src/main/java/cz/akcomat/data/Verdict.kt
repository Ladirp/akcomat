package cz.akcomat.data

import kotlin.math.roundToInt

/** Hodnocení akce: je to opravdu výhodné, nebo „sleva“ z nafouknuté ceny? */
data class Verdict(val level: Level, val title: String, val lines: List<String>, val short: String = title) {
    enum class Level { TOP, GOOD, OK, BAD, UNKNOWN }
}

fun kc(v: Double): String = if (v % 1.0 == 0.0) "${v.toInt()} Kč" else "%.2f Kč".format(v).replace('.', ',')

/** Krátký název obchodu pro štítky a filtry. */
fun shopLabel(shop: String): String = when (shop) {
    Repository.ALBERT -> "Albert Hyper"
    else -> shop.removeSuffix(" Market")
}

/** „poslední měsíc“, „3 měsíce“, „5 měsíců“ podle počtu dní historie. */
fun periodText(days: Int): String {
    val m = Math.round(days / 30.0).toInt()
    return when {
        m <= 1 -> "poslední měsíc"
        m in 2..4 -> "$m měsíce"
        else -> "$m měsíců"
    }
}

object VerdictEngine {
    fun evaluate(deal: Deal, s: PriceStats?): Verdict {
        if (s == null || (s.lowest == null && s.regular == null)) {
            return Verdict(Verdict.Level.UNKNOWN, "Bez historie cen", listOf("K tomuto výrobku nejsou data o dřívějších cenách."))
        }
        val p = deal.price
        val lines = ArrayList<String>()
        s.regular?.let { lines += "Běžná cena bez akce: ${kc(it)}" }
        s.avgAction?.let { lines += "Průměrná akční cena: ${kc(it)}" }
        s.lowest?.let { lines += "Nejnižší akční cena za posledních ${s.days} dní: ${kc(it)}" }
        val share = (s.actionShare * 100).roundToInt()
        if (s.days >= 14) lines += "V akci (v některém obchodě) byl $share % dní"

        val level = when {
            s.regular != null && p >= s.regular * 0.97 -> Verdict.Level.BAD
            s.lowest != null && p <= s.lowest * 1.02 -> Verdict.Level.TOP
            s.avgAction != null && p <= s.avgAction * 1.01 -> Verdict.Level.GOOD
            s.regular != null && p < s.regular * 0.93 -> Verdict.Level.OK
            s.regular == null && s.avgAction != null && p <= s.avgAction * 1.1 -> Verdict.Level.OK
            else -> Verdict.Level.BAD
        }
        val period = periodText(s.days)
        val title = when (level) {
            Verdict.Level.TOP -> "Nejnižší cena za $period"
            Verdict.Level.GOOD -> "Dobrá akce – pod průměrem akčních cen"
            Verdict.Level.OK -> "Běžná akce – bývá i levněji" + (s.lowest?.let { " (až ${kc(it)})" } ?: "")
            Verdict.Level.BAD -> if (s.regular != null && p >= s.regular * 0.97) "Běžná cena – žádná sleva" else "Nevýhodné – tahle cena není žádná sleva"
            Verdict.Level.UNKNOWN -> "Bez historie cen"
        }
        // Varování na papírové slevy: výrobek je skoro pořád v akci, takže „běžná cena“ je jen do letáku.
        if (share >= 60 && s.days >= 14 && deal.discountPct != null && deal.discountPct >= 20) {
            val real = s.avgAction?.let { ((1 - p / it) * 100).roundToInt() }
            lines += "Pozor: výrobek je v akci skoro pořád, sleva –${deal.discountPct} % se počítá z ceny, za kterou se běžně neprodává." +
                (real?.let { if (it > 0) " Proti obvyklé akční ceně ušetříte jen asi $it %." else " Proti obvyklé akční ceně neušetříte nic." } ?: "")
        }
        val short = when (level) {
            Verdict.Level.TOP -> "Nejlevnější za $period"
            Verdict.Level.GOOD -> "Dobrá cena"
            Verdict.Level.OK -> "Bývá i levněji"
            Verdict.Level.BAD -> "Žádná sleva"
            Verdict.Level.UNKNOWN -> ""
        }
        return Verdict(level, title, lines, short)
    }
}
