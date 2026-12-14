package app.kateluo.control.domain

/**
 * Chegada automática: liga a tomada quando o celular volta para perto de casa, mas só depois de
 * ter ficado longe por um tempo mínimo. Assim, dormir em casa ou ir à esquina não aciona nada.
 *
 * Usa duas cercas em volta da casa:
 * - "longe" (raio maior): sair dela marca o início do tempo fora;
 * - "perto" (raio menor): entrar nela, depois do tempo mínimo fora, liga a tomada.
 */
data class ArrivalSettings(
    val enabled: Boolean = false,
    /** Null enquanto a casa não foi marcada. */
    val home: HomePlace? = null,
    /** Raio da cerca de chegada: entrar nela liga a tomada. */
    val nearMeters: Int = DEFAULT_NEAR_METERS,
    /** Raio da cerca de saída: sair dela marca o início do tempo fora. Sempre maior que [nearMeters]. */
    val farMeters: Int = DEFAULT_FAR_METERS,
    val minAwayMinutes: Int = DEFAULT_MIN_AWAY_MINUTES,
) {
    val ready: Boolean get() = enabled && home != null

    /** Limites da saída para a chegada atual: precisa ficar bem fora da chegada, por causa do GPS. */
    val farRange: IntRange get() = (nearMeters + MIN_GAP_METERS)..MAX_FAR_METERS

    /** Valores fora dos limites (ex.: gravados por uma versão antiga) são trazidos para dentro. */
    fun normalized(): ArrivalSettings {
        val near = nearMeters.coerceIn(NEAR_RANGE)
        return copy(
            nearMeters = near,
            farMeters = farMeters.coerceIn(near + MIN_GAP_METERS, MAX_FAR_METERS),
            minAwayMinutes = minAwayMinutes.coerceIn(MIN_AWAY_RANGE),
        )
    }

    companion object {
        const val DEFAULT_NEAR_METERS = 250
        const val DEFAULT_FAR_METERS = 750
        const val DEFAULT_MIN_AWAY_MINUTES = 20

        /** Abaixo de 100 m o Android não detecta a cerca com confiança. */
        val NEAR_RANGE = 100..2_000
        const val MIN_GAP_METERS = 100
        const val MAX_FAR_METERS = 20_000
        val MIN_AWAY_RANGE = 1..1_440
    }
}

data class HomePlace(val latitude: Double, val longitude: Double, val accuracyMeters: Float)

/** [awaySince]: quando o celular saiu da cerca "longe". Null: em casa ou sem saída registrada. */
data class ArrivalState(val awaySince: Long? = null)

sealed interface ArrivalDecision {
    /** Nada a fazer. */
    data object Ignore : ArrivalDecision

    /** Voltou antes do tempo mínimo: a saída é esquecida e nada é ligado. */
    data class TooSoon(val awayMillis: Long) : ArrivalDecision

    /** Liga a tomada, uma única vez por chegada. */
    data object TurnOn : ArrivalDecision
}

object ArrivalRules {
    /** Saiu da cerca "longe". Uma segunda saída sem chegada no meio não reinicia a contagem. */
    fun leftFar(state: ArrivalState, now: Long): ArrivalState =
        if (state.awaySince == null) ArrivalState(awaySince = now) else state

    /** Entrou na cerca "perto". Sempre zera a saída: cada chegada decide uma vez só. */
    fun enteredNear(state: ArrivalState, settings: ArrivalSettings, now: Long): Pair<ArrivalState, ArrivalDecision> {
        val since = state.awaySince ?: return ArrivalState() to ArrivalDecision.Ignore
        val away = now - since
        // Relógio do celular voltou no tempo: não dá para saber quanto tempo ficou fora.
        if (away < 0) return ArrivalState() to ArrivalDecision.Ignore
        if (!settings.ready) return ArrivalState() to ArrivalDecision.Ignore
        val decision = if (away >= settings.minAwayMinutes * 60_000L) ArrivalDecision.TurnOn
        else ArrivalDecision.TooSoon(away)
        return ArrivalState() to decision
    }
}
