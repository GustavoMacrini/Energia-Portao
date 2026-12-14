package app.kateluo.control.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.kateluo.control.domain.DurationSetting
import app.kateluo.control.domain.TimerStore
import app.kateluo.control.domain.TimerWindow
import app.kateluo.control.tuya.CloudCredentials
import app.kateluo.control.tuya.TuyaRegion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import org.json.JSONException
import org.json.JSONObject

/** Um único DataStore por arquivo: todos os repositórios usam este. */
internal val Context.store by preferencesDataStore("config")

/** Dados da tomada. Não é data class para que os segredos não apareçam em toString(). */
class PlugConfig(
    val credentials: CloudCredentials,
    val deviceId: String,
    val name: String,
    val localKey: String,
    /** IP na rede de casa. Vazio: usa somente a nuvem. */
    val localIp: String = "",
) {
    fun withLocalIp(ip: String) = PlugConfig(credentials, deviceId, name, localKey, ip)
}

/** Aceita só endereços de rede privada: o app nunca envia comandos para IPs públicos. */
fun isPrivateIpv4(text: String): Boolean {
    val parts = text.split(".")
    if (parts.size != 4 || parts.any { it.isEmpty() || it.length > 3 || !it.all { c -> c in '0'..'9' } }) return false
    val n = parts.map(String::toInt)
    if (n.any { it > 255 }) return false
    return n[0] == 10 || (n[0] == 172 && n[1] in 16..31) || (n[0] == 192 && n[1] == 168)
}

class SettingsRepository(context: Context, private val box: SecretBox = SecretBox()) {
    private val store = context.store

    val config: Flow<PlugConfig?> = store.data.map { it[CONFIG] }.distinctUntilChanged()
        .map { sealed -> sealed?.let(box::open)?.let(::parse) }
        .flowOn(Dispatchers.IO)

    val duration: Flow<DurationSetting> = store.data.map {
        DurationSetting(it[FOLLOW] ?: true, it[SECONDS] ?: DurationSetting().manualSeconds)
    }.distinctUntilChanged()

    suspend fun saveConfig(config: PlugConfig) {
        val json = JSONObject()
            .put("region", config.credentials.region.name)
            .put("accessId", config.credentials.accessId)
            .put("accessSecret", config.credentials.accessSecret)
            .put("deviceId", config.deviceId)
            .put("name", config.name)
            .put("localKey", config.localKey)
            .put("localIp", config.localIp)
        val sealed = box.seal(json.toString())
        store.edit { it[CONFIG] = sealed }
    }

    /** Avisar por notificação quando a tomada liga. Ligado por padrão. */
    val notifyOnTurnOn: Flow<Boolean> = store.data.map { it[NOTIFY] ?: true }.distinctUntilChanged()

    suspend fun saveNotifyOnTurnOn(value: Boolean) {
        store.edit { it[NOTIFY] = value }
    }

    suspend fun saveDuration(value: DurationSetting) {
        store.edit {
            it[FOLLOW] = value.followPlug
            it[SECONDS] = value.manualSeconds
        }
    }

    private fun parse(text: String): PlugConfig? = try {
        val json = JSONObject(text)
        PlugConfig(
            CloudCredentials(
                TuyaRegion.valueOf(json.getString("region")),
                json.getString("accessId"), json.getString("accessSecret"),
            ),
            json.getString("deviceId"), json.getString("name"),
            json.getString("localKey"), json.optString("localIp"),
        )
    } catch (_: JSONException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private companion object {
        val CONFIG = stringPreferencesKey("config")
        val FOLLOW = booleanPreferencesKey("duration_follow_plug")
        val SECONDS = intPreferencesKey("duration_seconds")
        val NOTIFY = booleanPreferencesKey("notify_on_turn_on")
    }
}

/** Guarda horários absolutos: a contagem sobrevive ao fechamento do app e ao reinício do celular. */
class TimerRepository(context: Context) : TimerStore {
    private val store = context.store

    override suspend fun load(): TimerWindow? {
        val data = store.data.first()
        return TimerWindow(data[START] ?: return null, data[END] ?: return null)
    }

    override suspend fun save(window: TimerWindow?) {
        store.edit {
            if (window == null) {
                it.remove(START)
                it.remove(END)
            } else {
                it[START] = window.start
                it[END] = window.end
            }
        }
    }

    private companion object {
        val START = longPreferencesKey("timer_start")
        val END = longPreferencesKey("timer_end")
    }
}
