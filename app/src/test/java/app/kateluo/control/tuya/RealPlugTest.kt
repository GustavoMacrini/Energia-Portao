package app.kateluo.control.tuya

import app.kateluo.control.domain.PowerState
import app.kateluo.control.domain.SmartPlug
import app.kateluo.control.domain.TurnOnResult
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * Exercita o código do app contra a tomada REAL, a partir do PC. Ignorado por padrão.
 *   KATELUO_REAL_IP=<ip da tomada>   habilita as leituras
 *   KATELUO_REAL_TURN_ON=sim         também LIGA a tomada (uma vez por rota)
 * As credenciais vêm de %LOCALAPPDATA%\KateluoControl e nunca são impressas.
 */
class RealPlugTest {
    private val ip = System.getenv("KATELUO_REAL_IP").orEmpty()
    private lateinit var local: SmartPlug
    private lateinit var cloud: SmartPlug
    private lateinit var account: TuyaCloud

    @Before fun setUp() {
        assumeTrue("sem tomada real", ip.isNotEmpty())
        val dir = File(System.getenv("LOCALAPPDATA"), "KateluoControl")
        val device = JSONArray(File(dir, "devices.json").readText()).getJSONObject(0)
        val api = JSONObject(File(dir, "tinytuya.json").readText())
        assertEquals("us", api.getString("apiRegion"))
        account = TuyaCloud(CloudCredentials(TuyaRegion.US_WEST, api.getString("apiKey"), api.getString("apiSecret")))
        local = LocalPlug(ip, device.getString("key"))
        cloud = account.plug(device.getString("id"))
    }

    @Test fun `le pelas duas rotas`() = runBlocking {
        for (plug in listOf(local, cloud)) println("REAL leitura: ${plug.read()}")
    }

    @Test fun `lista a tomada da conta com a chave local`() = runBlocking {
        val plugs = account.listPlugs()
        println("REAL tomadas na conta: ${plugs.size}, com chave: ${plugs.count { it.localKey.length == 16 }}")
        assertTrue(plugs.isNotEmpty() && plugs.all { it.localKey.length == 16 })
    }

    @Test fun `liga pelas duas rotas`() = runBlocking {
        assumeTrue("acionamento nao autorizado", System.getenv("KATELUO_REAL_TURN_ON") == "sim")
        for (plug in listOf(local, cloud)) {
            waitOff()
            val start = System.currentTimeMillis()
            val result = plug.turnOn()
            println("REAL ligar: $result em ${System.currentTimeMillis() - start} ms")
            assertTrue(result is TurnOnResult.Confirmed)
            assertTrue(local.turnOn() is TurnOnResult.AlreadyOn)
        }
        waitOff()
    }

    private suspend fun waitOff() {
        val start = System.currentTimeMillis()
        while (local.read().state == PowerState.ON) {
            assertTrue("nao desligou sozinha", System.currentTimeMillis() - start < 180_000)
            Thread.sleep(500)
        }
        println("REAL desligada apos ${System.currentTimeMillis() - start} ms de espera")
    }
}
