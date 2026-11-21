package id.sahaya.app

data class ProfileDraft(
    val name: String = "", val age: Int = -1, val apps: Int = 0, val tenure: Int = -1,
    val area: String = "Kota Bogor", val days: Int = 31, val start: String = "07:00", val end: String = "17:00"
) {
    fun canAdvance(step: Int): Boolean = when (step) {
        1 -> name.isNotBlank()
        3 -> apps != 0
        4 -> tenure >= 0
        5 -> area.isNotBlank()
        6 -> days != 0 && clock(start) != null && clock(end) != null && clock(start) != clock(end)
        else -> true
    }
    fun toggleApp(bit: Int): ProfileDraft = copy(apps = apps xor bit)
}
private fun clock(value: String) = runCatching { java.time.LocalTime.parse(value) }.getOrNull()
fun localHeadline(enabled: Boolean, area: String): String? =
    "Perbaikan jalan di Pajajaran".takeIf { enabled && area.trim().equals("Kota Bogor", ignoreCase = true) }
