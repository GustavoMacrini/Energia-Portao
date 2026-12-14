package app.kateluo.control.domain

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class LastSeen(val state: PowerState, val at: Long)

data class PlugSnapshot(
    /** Null enquanto não houver leitura atual: estado desconhecido. */
    val reading: PlugReading? = null,
    val lastSeen: LastSeen? = null,
    val problem: Problem? = null,
    val timer: TimerWindow? = null,
    val turningOn: Boolean = false,
    /** Falso até a primeira tentativa de leitura terminar. */
    val loaded: Boolean = false,
)

/** O que aconteceu em um pedido de ligar. */
sealed interface TurnOnOutcome {
    /** Ligou agora. [timer] é a contagem prevista, se a duração for conhecida. */
    data class TurnedOn(val timer: TimerWindow?) : TurnOnOutcome

    data object AlreadyOn : TurnOnOutcome

    /** Pode ter ligado, mas não houve confirmação. Nada foi reenviado. */
    data object Unconfirmed : TurnOnOutcome

    /** Nada foi enviado. */
    data class Failed(val problem: Problem) : TurnOnOutcome

    /** Outro acionamento já estava em andamento; este pedido foi ignorado. */
    data object Busy : TurnOnOutcome
}

/**
 * Caso de uso único do acionamento, sem dependência de interface.
 * O botão da tela e a chegada automática usam o mesmo [turnOn], por meio de KateluoApp.turnOn.
 */
class PlugController(
    private val plug: SmartPlug,
    private val timers: TimerStore,
    private val duration: suspend () -> DurationSetting,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()
    private val turningOn = AtomicBoolean(false)
    private val _snapshot = MutableStateFlow(PlugSnapshot())
    val snapshot: StateFlow<PlugSnapshot> = _snapshot.asStateFlow()

    suspend fun refresh() = mutex.withLock {
        try {
            accept(plug.read(), sentAt = null)
        } catch (e: PlugException) {
            fail(e.problem)
        }
    }

    /**
     * Liga a tomada, se estiver desligada. O resultado aparece em [snapshot].
     * Um toque durante outro acionamento é ignorado.
     */
    suspend fun turnOn(): TurnOnOutcome {
        if (!turningOn.compareAndSet(false, true)) return TurnOnOutcome.Busy
        _snapshot.update { it.copy(turningOn = true) }
        try {
            return mutex.withLock {
                try {
                    when (val result = plug.turnOn()) {
                        is TurnOnResult.Confirmed -> {
                            accept(result.reading, result.sentAt)
                            TurnOnOutcome.TurnedOn(_snapshot.value.timer)
                        }
                        is TurnOnResult.AlreadyOn -> {
                            accept(result.reading, null)
                            TurnOnOutcome.AlreadyOn
                        }
                        is TurnOnResult.Unconfirmed -> {
                            fail(Problem.UNCONFIRMED)
                            TurnOnOutcome.Unconfirmed
                        }
                    }
                } catch (e: PlugException) {
                    fail(e.problem)
                    TurnOnOutcome.Failed(e.problem)
                }
            }
        } finally {
            _snapshot.update { it.copy(turningOn = false) }
            turningOn.set(false)
        }
    }

    /** Esquece leituras antigas ao trocar a configuração da tomada. */
    suspend fun reset() = mutex.withLock {
        timers.save(null)
        _snapshot.value = PlugSnapshot()
    }

    private suspend fun accept(reading: PlugReading, sentAt: Long?) {
        val time = now()
        val old = _snapshot.value
        val stored = if (old.loaded) old.timer else timers.load()
        val timer = nextTimer(reading, old.lastSeen, stored, sentAt, time)
        if (timer != stored) timers.save(timer)
        _snapshot.update {
            it.copy(
                reading = reading, lastSeen = LastSeen(reading.state, time),
                problem = null, timer = timer, loaded = true,
            )
        }
    }

    private suspend fun nextTimer(
        reading: PlugReading, seen: LastSeen?, stored: TimerWindow?, sentAt: Long?, time: Long,
    ): TimerWindow? {
        if (reading.state == PowerState.OFF) return null
        val justSeenOff = seen?.takeIf { it.state == PowerState.OFF && time - it.at in 0..MAX_OBSERVED_GAP_MS }
        // Usa o início mais cedo possível: é melhor a contagem acabar antes da energia do que
        // prometer um tempo que não existe.
        val start = sentAt ?: justSeenOff?.at
        if (start != null) {
            val seconds = duration().resolve(reading.autoOff) ?: return null
            return TimerWindow(start, start + seconds * 1000L)
        }
        // Ligou em um momento desconhecido: não inventa tempo restante.
        if (seen?.state == PowerState.OFF) return null
        return stored?.takeIf { it.isPlausible(time) }
    }

    private suspend fun fail(problem: Problem) {
        val old = _snapshot.value
        val timer = if (old.loaded) old.timer else timers.load()
        _snapshot.update { it.copy(reading = null, problem = problem, timer = timer, loaded = true) }
    }

    private companion object {
        const val MAX_OBSERVED_GAP_MS = 15_000L
    }
}
