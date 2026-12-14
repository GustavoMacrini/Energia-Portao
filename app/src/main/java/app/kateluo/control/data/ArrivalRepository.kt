package app.kateluo.control.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import app.kateluo.control.domain.ArrivalSettings
import app.kateluo.control.domain.ArrivalState
import app.kateluo.control.domain.HomePlace
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Ajustes e estado da chegada automática. A posição da casa fica só neste aparelho (sem backup). */
class ArrivalRepository(context: Context) {
    private val store = context.store

    val settings: Flow<ArrivalSettings> = store.data.map(::readSettings).distinctUntilChanged()
    val state: Flow<ArrivalState> = store.data.map { ArrivalState(it[AWAY_SINCE]) }.distinctUntilChanged()

    suspend fun currentSettings(): ArrivalSettings = settings.first()

    suspend fun saveSettings(settings: ArrivalSettings) {
        val value = settings.normalized()
        store.edit {
            it[ENABLED] = value.enabled
            it[NEAR] = value.nearMeters
            it[FAR] = value.farMeters
            it[MIN_AWAY] = value.minAwayMinutes
            val home = value.home
            if (home == null) {
                it.remove(LAT); it.remove(LON); it.remove(ACCURACY)
            } else {
                it[LAT] = home.latitude; it[LON] = home.longitude; it[ACCURACY] = home.accuracyMeters
            }
        }
    }

    /** Lê e grava o estado de uma vez só, para dois eventos seguidos não se atropelarem. */
    suspend fun updateState(change: (ArrivalState, ArrivalSettings) -> ArrivalState): Pair<ArrivalState, ArrivalSettings> {
        var result: Pair<ArrivalState, ArrivalSettings>? = null
        store.edit {
            val settings = readSettings(it)
            val next = change(ArrivalState(it[AWAY_SINCE]), settings)
            if (next.awaySince == null) it.remove(AWAY_SINCE) else it[AWAY_SINCE] = next.awaySince
            result = next to settings
        }
        return result!!
    }

    private fun readSettings(it: Preferences): ArrivalSettings {
        val lat = it[LAT]
        val lon = it[LON]
        return ArrivalSettings(
            enabled = it[ENABLED] ?: false,
            home = if (lat != null && lon != null) HomePlace(lat, lon, it[ACCURACY] ?: 0f) else null,
            nearMeters = it[NEAR] ?: ArrivalSettings.DEFAULT_NEAR_METERS,
            farMeters = it[FAR] ?: ArrivalSettings.DEFAULT_FAR_METERS,
            minAwayMinutes = it[MIN_AWAY] ?: ArrivalSettings.DEFAULT_MIN_AWAY_MINUTES,
        ).normalized()
    }

    private companion object {
        val ENABLED = booleanPreferencesKey("arrival_enabled")
        val LAT = doublePreferencesKey("arrival_home_lat")
        val LON = doublePreferencesKey("arrival_home_lon")
        val ACCURACY = floatPreferencesKey("arrival_home_accuracy")
        val NEAR = intPreferencesKey("arrival_near_meters")
        val FAR = intPreferencesKey("arrival_far_meters")
        val MIN_AWAY = intPreferencesKey("arrival_min_away_minutes")
        val AWAY_SINCE = longPreferencesKey("arrival_away_since")
    }
}
