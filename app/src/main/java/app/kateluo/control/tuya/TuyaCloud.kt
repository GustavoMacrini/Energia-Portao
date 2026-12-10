package app.kateluo.control.tuya

import app.kateluo.control.domain.PlugException
import app.kateluo.control.domain.PlugReading
import app.kateluo.control.domain.PowerState
import app.kateluo.control.domain.Problem
import app.kateluo.control.domain.Route
import app.kateluo.control.domain.SmartPlug
import app.kateluo.control.domain.TurnOnResult
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

enum class TuyaRegion(val label: String, val host: String) {
    US_WEST("Western America", "openapi.tuyaus.com"),
    US_EAST("Eastern America", "openapi-ueaz.tuyaus.com"),
    EU_CENTRAL("Central Europe", "openapi.tuyaeu.com"),
    EU_WEST("Western Europe", "openapi-weaz.tuyaeu.com"),
}

class CloudCredentials(val region: TuyaRegion, val accessId: String, val accessSecret: String)

class CloudDevice(val id: String, val name: String, val localKey: String)

typealias HttpCall = (method: String, url: String, headers: Map<String, String>, body: String?) -> String

/** API oficial da Tuya, com assinatura HMAC-SHA256. */
class TuyaCloud(
    private val credentials: CloudCredentials,
    private val http: HttpCall = ::httpsCall,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private class Token(val value: String, val expiresAt: Long)

    private var token: Token? = null

    /** Tomadas (categoria "cz") vinculadas ao projeto. */
    suspend fun listPlugs(): List<CloudDevice> = withContext(Dispatchers.IO) {
        val result = notSent { request("GET", "/v1.0/iot-01/associated-users/devices?size=100") } as? JSONObject
        val devices = result?.optJSONArray("devices") ?: return@withContext emptyList()
        (0 until devices.length()).map(devices::getJSONObject)
            .filter { it.optString("category") == "cz" }
            .map { CloudDevice(it.getString("id"), it.optString("name", "Tomada"), it.optString("local_key")) }
    }

    fun plug(deviceId: String): SmartPlug = CloudPlug(deviceId)

    private inner class CloudPlug(private val id: String) : SmartPlug {
        override suspend fun read() = withContext(Dispatchers.IO) { notSent { readNow() } }

        override suspend fun turnOn(): TurnOnResult = withContext(NonCancellable + Dispatchers.IO) {
            val before = notSent { readNow() }
            if (before.state == PowerState.ON) return@withContext TurnOnResult.AlreadyOn(before)
            val sentAt = now()
            try {
                request(
                    "POST", "/v1.0/iot-03/devices/$id/commands",
                    """{"commands":[{"code":"${TuyaDps.SWITCH_CODE}","value":true}]}""",
                ) // único envio
            } catch (_: IOException) {
                return@withContext TurnOnResult.Unconfirmed(sentAt)
            } catch (e: PlugException) {
                // Recusa conhecida: nada foi executado. Erro genérico do servidor: não dá para saber.
                if (e.problem == Problem.OTHER) return@withContext TurnOnResult.Unconfirmed(sentAt)
                throw e
            }
            repeat(CONFIRM_READS) {
                delay(CONFIRM_INTERVAL_MS)
                try {
                    val after = readNow()
                    if (after.state == PowerState.ON) return@withContext TurnOnResult.Confirmed(after, sentAt)
                } catch (_: IOException) {
                } catch (_: PlugException) {
                }
            }
            TurnOnResult.Unconfirmed(sentAt)
        }

        private fun readNow(): PlugReading {
            val device = request("GET", "/v1.0/devices/$id") as? JSONObject ?: throw PlugException(Problem.OTHER)
            // Com a tomada offline, a nuvem devolve o último estado conhecido. Não serve de confirmação.
            if (!device.optBoolean("online")) throw PlugException(Problem.PLUG_OFFLINE)
            val status = device.optJSONArray("status") ?: throw PlugException(Problem.OTHER)
            val values = (0 until status.length()).map(status::getJSONObject)
                .associate { it.optString("code") to it.opt("value") }
            val on = values[TuyaDps.SWITCH_CODE] as? Boolean ?: throw PlugException(Problem.OTHER)
            return PlugReading(
                if (on) PowerState.ON else PowerState.OFF, Route.CLOUD,
                TuyaDps.parseInching(values[TuyaDps.INCHING_CODE] as? String),
            )
        }
    }

    private inline fun <T> notSent(block: () -> T): T = try {
        block()
    } catch (e: IOException) {
        throw PlugException(Problem.NO_CONNECTION, e)
    }

    /** Lança IOException só se o pedido em si pode ter chegado; falha de token vira PlugException. */
    @Synchronized
    private fun request(method: String, path: String, body: String? = null): Any? {
        var reply = call(method, path, body, notSent { validToken() })
        if (!reply.optBoolean("success") && reply.optInt("code") in TOKEN_REJECTED) {
            // Token recusado: a Tuya não executou o pedido, então repetir é seguro.
            token = null
            reply = call(method, path, body, notSent { validToken() })
        }
        if (!reply.optBoolean("success")) throw problem(reply)
        return reply.opt("result")
    }

    private fun validToken(): String {
        token?.takeIf { it.expiresAt - now() > 60_000 }?.let { return it.value }
        val reply = call("GET", "/v1.0/token?grant_type=1", null, null)
        val result = reply.optJSONObject("result")
        if (!reply.optBoolean("success") || result == null) throw problem(reply)
        return Token(result.getString("access_token"), now() + result.getLong("expire_time") * 1000)
            .also { token = it }.value
    }

    private fun call(method: String, path: String, body: String?, accessToken: String?): JSONObject {
        val time = now().toString()
        val toSign = "$method\n${sha256(body.orEmpty())}\n\n$path"
        val signature = TuyaV35Codec.hmac(
            credentials.accessSecret.toByteArray(),
            (credentials.accessId + accessToken.orEmpty() + time + toSign).toByteArray(),
        ).hex().uppercase()
        val headers = buildMap {
            put("client_id", credentials.accessId)
            put("sign", signature)
            put("t", time)
            put("sign_method", "HMAC-SHA256")
            if (accessToken != null) put("access_token", accessToken)
            if (body != null) put("Content-Type", "application/json")
        }
        try {
            return JSONObject(http(method, "https://${credentials.region.host}$path", headers, body))
        } catch (e: JSONException) {
            throw IOException("resposta invalida", e)
        }
    }

    private fun problem(reply: JSONObject): PlugException {
        val code = reply.optInt("code")
        val problem = when (code) {
            1004, 1005, 1106, 2009, 28841101, 28841105 -> Problem.BAD_CREDENTIALS
            28841002, 28841004 -> Problem.CLOUD_EXPIRED
            1013 -> Problem.PHONE_CLOCK
            2001 -> Problem.PLUG_OFFLINE
            else -> Problem.OTHER
        }
        // Só o código: a mensagem da Tuya pode trazer identificadores.
        return PlugException(problem, IllegalStateException("codigo Tuya $code"))
    }

    private companion object {
        val TOKEN_REJECTED = setOf(1010, 1011, 1012)
        const val CONFIRM_READS = 8
        const val CONFIRM_INTERVAL_MS = 800L
        fun sha256(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).hex()
        fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
    }
}

private fun httpsCall(method: String, url: String, headers: Map<String, String>, body: String?): String {
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.requestMethod = method
        connection.connectTimeout = 6_000
        connection.readTimeout = 8_000
        connection.instanceFollowRedirects = false
        headers.forEach(connection::setRequestProperty)
        if (body != null) {
            val bytes = body.toByteArray()
            connection.doOutput = true
            // Sem isto, o Android guarda o corpo e pode reenviar o POST sozinho após uma queda.
            connection.setFixedLengthStreamingMode(bytes.size)
            connection.outputStream.use { it.write(bytes) }
        }
        val code = connection.responseCode
        val stream = if (code < 400) connection.inputStream else connection.errorStream
        return stream?.bufferedReader()?.use { it.readText() } ?: throw IOException("HTTP $code")
    } finally {
        connection.disconnect()
    }
}
