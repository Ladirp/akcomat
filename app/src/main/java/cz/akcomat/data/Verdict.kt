package cz.akcomat.data

import kotlin.math.roundToInt

/** Hodnocení akce: je to opravdu výhodné, nebo „sleva“ z nafouknuté ceny? */
data class Verdict(val level: Level, val title: String, val lines: List<String>) {
    enum class Level { TOP, GOOD, OK, BAD, UNKNOWN }
}

fun kc(v: Double): String = if (v % 1.0 == 0.0) "${v.toInt()} Kč" else "%.2f Kč".format(v).replace('.', ',')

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
            s.lowest != null && p <= s.lowest * 1.02 -> Verdict.Level.TOP
            s.avgAction != null && p <= s.avgAction * 1.01 -> Verdict.Level.GOOD
            s.regular != null && p < s.regular * 0.93 -> Verdict.Level.OK
            s.regular == null && s.avgAction != null && p <= s.avgAction * 1.1 -> Verdict.Level.OK
            else -> Verdict.Level.BAD
        }
        val title = when (level) {
            Verdict.Level.TOP -> "Výborná cena – nejníž za poslední dobu"
            Verdict.Level.GOOD -> "Dobrá akce – pod průměrem akčních cen"
            Verdict.Level.OK -> "Běžná akce – bývá i levněji" + (s.lowest?.let { " (až ${kc(it)})" } ?: "")
            Verdict.Level.BAD -> "Nevýhodné – tahle cena není žádná sleva"
            Verdict.Level.UNKNOWN -> "Bez historie cen"
        }
        // Varování na papírové slevy: výrobek je skoro pořád v akci, takže „běžná cena“ je jen do letáku.
        if (share >= 60 && s.days >= 14 && deal.discountPct != null && deal.discountPct >= 20) {
            val real = s.avgAction?.let { ((1 - p / it) * 100).roundToInt() }
            lines += "Pozor: výrobek je v akci skoro pořád, sleva –${deal.discountPct} % se počítá z ceny, za kterou se běžně neprodává." +
                (real?.let { if (it > 0) " Proti obvyklé akční ceně ušetříte jen asi $it %." else " Proti obvyklé akční ceně neušetříte nic." } ?: "")
        }
        return Verdict(level, title, lines)
    }
}
