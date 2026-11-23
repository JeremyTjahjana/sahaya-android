package id.sahaya.app

internal data class MoneyInput(val currency: String?, val units: Long?, val nanos: Int?)
internal data class RupiahRange(val from: Long, val toExclusive: Long?)
internal fun rupiahRange(low: MoneyInput?, high: MoneyInput?): RupiahRange? {
    fun idr(m: MoneyInput?): Long? {
        if (m == null || m.currency != "IDR" || (m.nanos ?: 0) != 0) return null
        return m.units?.takeIf { it >= 0 }
    }
    val from = idr(low) ?: return null
    val end = if (high == null) null else idr(high) ?: return null
    return if (end != null && end <= from) null else RupiahRange(from, end)
}
internal data class RankedPlace(val id: String, val meters: Double, val range: RupiahRange?, val level: Int?)
internal fun rankedPlaces(items: List<RankedPlace>, cheapest: Boolean): List<RankedPlace> {
    val distance = compareBy<RankedPlace> { it.meters }.thenBy { it.id }
    return items.filter { it.id.isNotBlank() && it.meters.isFinite() && it.meters >= 0 }
        .distinctBy { it.id }
        .sortedWith(if (!cheapest) distance else compareBy<RankedPlace> {
            when { it.range != null -> 0; it.level?.let { n -> n in 0..4 } == true -> 1; else -> 2 }
        }.thenBy { it.range?.from ?: Long.MAX_VALUE }
         .thenBy { it.range?.toExclusive ?: Long.MAX_VALUE }
         .thenBy { if (it.range == null) it.level?.takeIf { n -> n in 0..4 } ?: 5 else 0 }
         .then(distance))
}

internal fun restSuggestions(items: List<RankedPlace>): List<RankedPlace> {
    val nearby = rankedPlaces(items, false)
    val priced = nearby.filter { it.range != null }.ifEmpty {
        nearby.filter { it.level?.let { n -> n in 0..4 } == true }
    }
    val cheap = rankedPlaces(priced, true).firstOrNull()
    return (listOfNotNull(nearby.firstOrNull(), cheap) + nearby).distinctBy { it.id }.take(3)
}
