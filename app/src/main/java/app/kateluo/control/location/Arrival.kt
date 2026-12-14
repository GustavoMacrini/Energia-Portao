package app.kateluo.control.location

import android.content.Intent
import app.kateluo.control.data.ArrivalRepository
import app.kateluo.control.domain.ArrivalDecision
import app.kateluo.control.domain.ArrivalRules
import app.kateluo.control.domain.ArrivalSettings
import app.kateluo.control.domain.ArrivalState
import app.kateluo.control.domain.TurnOnOutcome
import app.kateluo.control.notify.Notifier
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofenceStatusCodes
import com.google.android.gms.location.GeofencingEvent
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Liga a chegada automática ao resto do app: cercas, estado salvo, acionamento e avisos. */
class Arrival(
    val repository: ArrivalRepository,
    val geofences: Geofences,
    private val notifier: Notifier,
    /** O mesmo acionamento do botão, com aviso de origem "chegada". */
    private val turnOn: suspend () -> TurnOnOutcome,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()

    /** Registra ou remove as cercas conforme os ajustes atuais. */
    suspend fun sync(): RegisterResult = mutex.withLock {
        val settings = repository.currentSettings()
        if (!settings.ready) repository.updateState { _, _ -> ArrivalState() }
        val result = geofences.sync(settings)
        if (result == RegisterResult.ACTIVE || result == RegisterResult.REMOVED) notifier.clearArrivalPaused()
        result
    }

    suspend fun save(settings: ArrivalSettings): RegisterResult {
        repository.saveSettings(settings)
        return sync()
    }

    suspend fun onGeofenceEvent(intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) {
            if (event.errorCode == GeofenceStatusCodes.GEOFENCE_NOT_AVAILABLE && repository.currentSettings().ready) {
                notifier.arrivalPaused(
                    "A localização do celular foi desligada e o Android apagou as cercas. " +
                        "Ligue a localização e abra o Energia Portão para reativar."
                )
            }
            return
        }
        val ids = event.triggeringGeofences?.map { it.requestId }.orEmpty()
        val time = event.triggeringLocation?.time?.takeIf { it > 0 } ?: now()
        when (event.geofenceTransition) {
            Geofence.GEOFENCE_TRANSITION_EXIT -> if (Geofences.FAR_ID in ids) leftFar(time)
            Geofence.GEOFENCE_TRANSITION_ENTER -> if (Geofences.NEAR_ID in ids) enteredNear(now())
        }
    }

    suspend fun leftFar(time: Long) = mutex.withLock {
        repository.updateState { state, settings ->
            if (settings.ready) ArrivalRules.leftFar(state, time) else ArrivalState()
        }
    }

    suspend fun enteredNear(time: Long) {
        val decision = mutex.withLock {
            var decision: ArrivalDecision = ArrivalDecision.Ignore
            repository.updateState { state, settings ->
                val (next, d) = ArrivalRules.enteredNear(state, settings, time)
                decision = d
                next
            }
            decision
        }
        // Fora do mutex: o acionamento pode levar alguns segundos.
        if (decision == ArrivalDecision.TurnOn) turnOn()
    }
}
