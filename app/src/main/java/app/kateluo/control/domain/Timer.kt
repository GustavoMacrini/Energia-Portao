package app.kateluo.control.domain

/** Contagem apenas informativa. Quem desliga é a tomada. */
data class TimerWindow(val start: Long, val end: Long) {
    fun remainingSeconds(now: Long): Long =
        ((end - now + 999) / 1000).coerceIn(0, ((end - start + 999) / 1000).coerceAtLeast(0))

    fun fraction(now: Long): Float =
        if (end <= start) 0f else ((end - now).toFloat() / (end - start)).coerceIn(0f, 1f)

    /** Falso se o relógio do celular foi atrasado: a contagem salva deixa de fazer sentido. */
    fun isPlausible(now: Long) = now >= start - 2_000
}

interface TimerStore {
    suspend fun load(): TimerWindow?
    suspend fun save(window: TimerWindow?)
}

fun formatDuration(seconds: Long): String {
    val h = seconds / 3600
    val m = seconds % 3600 / 60
    val s = seconds % 60
    return if (h > 0) "%02d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

data class DurationSetting(val followPlug: Boolean = true, val manualSeconds: Int = 120) {
    /** Duração a mostrar, ou null se a tomada informou que NÃO vai desligar sozinha. */
    fun resolve(autoOff: AutoOff?): Int? = when {
        autoOff?.enabled == false -> null
        followPlug && autoOff != null -> autoOff.seconds
        else -> manualSeconds
    }
}
