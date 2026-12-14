package app.kateluo.control.location

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import app.kateluo.control.domain.ArrivalSettings
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofenceStatusCodes
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.gms.tasks.Task
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

enum class RegisterResult { ACTIVE, REMOVED, NO_PERMISSION, LOCATION_OFF, FAILED }

/**
 * Cercas virtuais em volta da casa. Quem vigia é o Google Play Services: o app pode estar
 * fechado, e é acordado em segundo plano só quando o celular cruza uma cerca.
 */
class Geofences(private val context: Context) {
    private val client = LocationServices.getGeofencingClient(context)

    /** Localização precisa e "permitir o tempo todo". */
    fun hasPermission(): Boolean = hasForegroundPermission() && hasBackgroundPermission()

    fun hasForegroundPermission() = granted(Manifest.permission.ACCESS_FINE_LOCATION)

    fun hasBackgroundPermission() =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION)

    private fun granted(permission: String) =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private val intent: PendingIntent by lazy {
        // MUTABLE: o Play Services preenche o evento dentro do Intent.
        PendingIntent.getBroadcast(
            context, 0, Intent(context, GeofenceReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
    }

    /** Registra (ou remove) as cercas de acordo com os ajustes. Pode ser chamado de novo sem problema. */
    @SuppressLint("MissingPermission") // conferida em hasPermission()
    suspend fun sync(settings: ArrivalSettings): RegisterResult {
        val home = settings.home
        if (!settings.ready || home == null) {
            remove()
            return RegisterResult.REMOVED
        }
        if (!hasPermission()) return RegisterResult.NO_PERMISSION
        val far = Geofence.Builder()
            .setRequestId(FAR_ID)
            .setCircularRegion(home.latitude, home.longitude, settings.farMeters.toFloat())
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_EXIT)
            .build()
        val near = Geofence.Builder()
            .setRequestId(NEAR_ID)
            .setCircularRegion(home.latitude, home.longitude, settings.nearMeters.toFloat())
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER)
            .build()
        return try {
            // "Longe" avisa logo se o celular já está fora, para a contagem começar agora.
            client.addGeofences(
                GeofencingRequest.Builder().setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_EXIT)
                    .addGeofence(far).build(),
                intent,
            ).await()
            // "Perto" sem aviso inicial: registrar estando em casa não pode ligar nada.
            client.addGeofences(
                GeofencingRequest.Builder().setInitialTrigger(0).addGeofence(near).build(), intent,
            ).await()
            RegisterResult.ACTIVE
        } catch (e: ApiException) {
            if (e.statusCode == GeofenceStatusCodes.GEOFENCE_NOT_AVAILABLE) RegisterResult.LOCATION_OFF
            else RegisterResult.FAILED
        } catch (_: SecurityException) {
            RegisterResult.NO_PERMISSION
        }
    }

    suspend fun remove() {
        try {
            client.removeGeofences(intent).await()
        } catch (_: Exception) {
            // Nada registrado, ou o Play Services indisponível: não há o que remover.
        }
    }

    /** Posição atual, para marcar a casa. Null se não for possível obter uma posição agora. */
    @SuppressLint("MissingPermission")
    suspend fun currentLocation(): Location? {
        if (!hasForegroundPermission()) return null
        val request = CurrentLocationRequest.Builder()
            .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
            .setMaxUpdateAgeMillis(0)
            .setDurationMillis(30_000)
            .build()
        val cancel = CancellationTokenSource()
        return try {
            LocationServices.getFusedLocationProviderClient(context)
                .getCurrentLocation(request, cancel.token).await()
        } catch (_: Exception) {
            null
        } finally {
            cancel.cancel()
        }
    }

    companion object {
        const val NEAR_ID = "perto"
        const val FAR_ID = "longe"
    }
}

/** Espera uma Task do Play Services sem depender de outra biblioteca. */
internal suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnCompleteListener { task ->
        val error = task.exception
        when {
            error != null -> cont.resumeWithException(error)
            task.isCanceled -> cont.cancel()
            else -> cont.resume(task.result)
        }
    }
}
