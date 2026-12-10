package app.kateluo.control

import app.kateluo.control.data.PlugConfig
import app.kateluo.control.domain.AutoOff
import app.kateluo.control.domain.PlugException
import app.kateluo.control.domain.PlugReading
import app.kateluo.control.domain.PowerState
import app.kateluo.control.domain.Problem
import app.kateluo.control.domain.Route
import app.kateluo.control.domain.SmartPlug
import app.kateluo.control.domain.TurnOnResult
import app.kateluo.control.tuya.CloudCredentials
import app.kateluo.control.tuya.TuyaRegion
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * SIMULAÇÃO. Não fala com nenhuma tomada e só existe na variante "demo", que não é distribuída.
 * Modo avião simula falta de conexão.
 */
class DemoApp : KateluoApp() {
    override fun onCreate() {
        super.onCreate()
        runBlocking {
            if (settings.config.first() == null) {
                settings.saveConfig(
                    PlugConfig(CloudCredentials(TuyaRegion.US_WEST, "demo", "demo"), "demo", "SIMULAÇÃO", "")
                )
            }
        }
    }

    override fun createPlug(): SmartPlug = object : SmartPlug {
        // Persistido: como a tomada real, continua ligada quando o app é fechado.
        private val memory = getSharedPreferences("demo", MODE_PRIVATE)
        private var offAt
            get() = memory.getLong("offAt", 0)
            set(value) { memory.edit().putLong("offAt", value).commit() }
        private val autoOff = AutoOff(true, 20)

        override suspend fun read(): PlugReading {
            delay(300)
            val airplane = android.provider.Settings.Global.getInt(contentResolver, "airplane_mode_on", 0) == 1
            if (airplane) throw PlugException(Problem.NO_CONNECTION)
            val on = System.currentTimeMillis() < offAt
            return PlugReading(if (on) PowerState.ON else PowerState.OFF, Route.LOCAL, autoOff)
        }

        override suspend fun turnOn(): TurnOnResult {
            val before = read()
            if (before.state == PowerState.ON) return TurnOnResult.AlreadyOn(before)
            val sentAt = System.currentTimeMillis()
            offAt = sentAt + autoOff.seconds * 1000L
            delay(1200)
            return TurnOnResult.Confirmed(before.copy(state = PowerState.ON), sentAt)
        }
    }
}
