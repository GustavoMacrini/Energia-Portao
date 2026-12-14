package app.kateluo.control.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.kateluo.control.KateluoApp
import app.kateluo.control.data.PlugConfig
import app.kateluo.control.domain.ArrivalSettings
import app.kateluo.control.domain.ArrivalState
import app.kateluo.control.domain.DurationSetting
import app.kateluo.control.domain.HomePlace
import app.kateluo.control.domain.PlugException
import app.kateluo.control.domain.Problem
import app.kateluo.control.domain.Route
import app.kateluo.control.location.RegisterResult
import app.kateluo.control.notify.Origin
import app.kateluo.control.tuya.CloudCredentials
import app.kateluo.control.tuya.CloudDevice
import app.kateluo.control.tuya.TuyaCloud
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface ConfigState {
    data object Loading : ConfigState
    data object Missing : ConfigState
    class Ready(val config: PlugConfig) : ConfigState
}

data class SetupState(
    val busy: Boolean = false,
    val error: Problem? = null,
    /** Preenchido quando a conta tem mais de uma tomada. Vazio: nenhuma encontrada. */
    val choices: List<CloudDevice>? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as KateluoApp
    private val controller = app.controller

    val snapshot = controller.snapshot
    val config: StateFlow<ConfigState> = app.settings.config
        .map { if (it == null) ConfigState.Missing else ConfigState.Ready(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ConfigState.Loading)
    val duration: StateFlow<DurationSetting> = app.settings.duration
        .stateIn(viewModelScope, SharingStarted.Eagerly, DurationSetting())

    val notifyOnTurnOn: StateFlow<Boolean> = app.settings.notifyOnTurnOn
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun saveNotifyOnTurnOn(value: Boolean) = viewModelScope.launch { app.settings.saveNotifyOnTurnOn(value) }

    val arrivalSettings: StateFlow<ArrivalSettings> = app.arrival.repository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, ArrivalSettings())
    val arrivalState: StateFlow<ArrivalState> = app.arrival.repository.state
        .stateIn(viewModelScope, SharingStarted.Eagerly, ArrivalState())
    private val _arrivalStatus = MutableStateFlow<RegisterResult?>(null)
    val arrivalStatus: StateFlow<RegisterResult?> = _arrivalStatus.asStateFlow()
    private val _locating = MutableStateFlow(false)
    val locating: StateFlow<Boolean> = _locating.asStateFlow()
    private val _locateFailed = MutableStateFlow(false)
    val locateFailed: StateFlow<Boolean> = _locateFailed.asStateFlow()
    val geofences get() = app.arrival.geofences
    val notifier get() = app.notifier

    private val _setup = MutableStateFlow(SetupState())
    val setup: StateFlow<SetupState> = _setup.asStateFlow()
    private var pendingCredentials: CloudCredentials? = null

    /** Consulta enquanto a tela está visível. Quem chama cancela ao sair do primeiro plano. */
    suspend fun poll() {
        while (true) {
            controller.refresh()
            val now = System.currentTimeMillis()
            val state = snapshot.value
            val interval = if (state.reading?.route == Route.LOCAL) LOCAL_POLL_MS else REMOTE_POLL_MS
            // Ao fim da contagem, confere logo se a tomada desligou.
            val untilEnd = state.timer?.let { it.end - now + 1_000 }?.takeIf { it > 0 } ?: interval
            delay(minOf(interval, untilEnd).coerceAtLeast(1_000))
        }
    }

    fun turnOn() = viewModelScope.launch { app.turnOn(Origin.BUTTON) }

    /** Confere as cercas: ao abrir o app e ao voltar das telas de permissão do Android. */
    fun syncArrival() = viewModelScope.launch { _arrivalStatus.value = app.arrival.sync() }

    fun saveArrival(value: ArrivalSettings) = viewModelScope.launch {
        _arrivalStatus.value = app.arrival.save(value)
    }

    /** Marca a posição atual como a casa. Feito parado em frente ao portão. */
    fun markHome() {
        if (_locating.value) return
        _locating.value = true
        _locateFailed.value = false
        viewModelScope.launch {
            try {
                val location = app.arrival.geofences.currentLocation()
                if (location == null) {
                    _locateFailed.value = true
                } else {
                    val home = HomePlace(location.latitude, location.longitude, location.accuracy)
                    val current = app.arrival.repository.currentSettings()
                    _arrivalStatus.value = app.arrival.save(current.copy(home = home))
                }
            } finally {
                _locating.value = false
            }
        }
    }

    fun refresh() = viewModelScope.launch { controller.refresh() }

    fun connect(credentials: CloudCredentials) {
        if (_setup.value.busy) return
        _setup.value = SetupState(busy = true)
        viewModelScope.launch {
            try {
                val plugs = TuyaCloud(credentials).listPlugs()
                pendingCredentials = credentials
                _setup.value = SetupState(choices = plugs)
                if (plugs.size == 1) choose(plugs.single())
            } catch (e: PlugException) {
                _setup.value = SetupState(error = e.problem)
            }
        }
    }

    fun choose(device: CloudDevice) {
        val credentials = pendingCredentials ?: return
        pendingCredentials = null
        viewModelScope.launch {
            val old = (config.value as? ConfigState.Ready)?.config
            // Ao refazer a conexão da mesma tomada, o IP local continua valendo.
            val ip = old?.takeIf { it.deviceId == device.id }?.localIp.orEmpty()
            app.settings.saveConfig(PlugConfig(credentials, device.id, device.name, device.localKey, ip))
            controller.reset()
            _setup.value = SetupState()
            controller.refresh()
        }
    }

    fun saveLocalIp(ip: String) {
        val current = (config.value as? ConfigState.Ready)?.config ?: return
        viewModelScope.launch {
            app.settings.saveConfig(current.withLocalIp(ip))
            controller.refresh()
        }
    }

    fun saveDuration(value: DurationSetting) = viewModelScope.launch { app.settings.saveDuration(value) }

    private companion object {
        const val LOCAL_POLL_MS = 3_000L
        const val REMOTE_POLL_MS = 10_000L // o plano gratuito da Tuya tem limite mensal de chamadas
    }
}
