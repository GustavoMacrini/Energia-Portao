package app.kateluo.control

import android.app.Application
import app.kateluo.control.data.LanNetwork
import app.kateluo.control.data.PlugConfig
import app.kateluo.control.data.SettingsRepository
import app.kateluo.control.data.TimerRepository
import app.kateluo.control.domain.PlugController
import app.kateluo.control.domain.RoutedPlug
import app.kateluo.control.domain.SmartPlug
import app.kateluo.control.tuya.LocalPlug
import app.kateluo.control.tuya.TuyaCloud
import kotlinx.coroutines.flow.first

/**
 * Guarda os objetos compartilhados. [controller] vive no Application, e não na tela, para que
 * outra origem (uma futura Mi Band) possa usar o mesmo acionamento.
 */
open class KateluoApp : Application() {
    val settings by lazy { SettingsRepository(this) }
    val controller by lazy {
        PlugController(createPlug(), TimerRepository(this), duration = { settings.duration.first() })
    }

    private var cloudFor: Pair<PlugConfig, TuyaCloud>? = null

    protected open fun createPlug(): SmartPlug {
        val lan = LanNetwork(this)
        // config emite o mesmo objeto enquanto nada muda; assim o token da nuvem é reaproveitado.
        var cached: Pair<String, PlugConfig>? = null
        suspend fun config(): PlugConfig? {
            val fresh = settings.config.first() ?: return null
            val id = listOf(
                fresh.credentials.region, fresh.credentials.accessId, fresh.credentials.accessSecret,
                fresh.deviceId, fresh.localKey, fresh.localIp,
            ).joinToString("|")
            cached?.takeIf { it.first == id }?.let { return it.second }
            cached = id to fresh
            return fresh
        }
        return RoutedPlug(
            local = {
                val config = config()
                val network = lan.find()
                if (config == null || network == null || config.localIp.isEmpty() || config.localKey.isEmpty()) null
                else LocalPlug(config.localIp, config.localKey) { network.socketFactory.createSocket() }
            },
            cloud = { config()?.let { cloud(it).plug(it.deviceId) } },
        )
    }

    private fun cloud(config: PlugConfig): TuyaCloud =
        cloudFor?.takeIf { it.first === config }?.second
            ?: TuyaCloud(config.credentials).also { cloudFor = config to it }
}
