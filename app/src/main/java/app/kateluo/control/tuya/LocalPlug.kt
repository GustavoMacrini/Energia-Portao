package app.kateluo.control.tuya

import app.kateluo.control.domain.PlugException
import app.kateluo.control.domain.PlugReading
import app.kateluo.control.domain.PowerState
import app.kateluo.control.domain.Problem
import app.kateluo.control.domain.Route
import app.kateluo.control.domain.SmartPlug
import app.kateluo.control.domain.TurnOnResult
import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

/** Comunicação direta com a tomada pela rede local, protocolo 3.5. */
class LocalPlug(
    private val host: String,
    private val localKey: String,
    private val port: Int = 6668,
    private val newSocket: () -> Socket = { Socket() },
) : SmartPlug {

    override suspend fun read(): PlugReading = withContext(Dispatchers.IO) {
        notSent { Session(newSocket()).use { it.query() } }
    }

    // NonCancellable: depois de começar, é preciso chegar a uma conclusão sobre o envio.
    override suspend fun turnOn(): TurnOnResult = withContext(NonCancellable + Dispatchers.IO) {
        notSent { Session(newSocket()) }.use { session ->
            val before = notSent { session.query() }
            if (before.state == PowerState.ON) {
                TurnOnResult.AlreadyOn(before)
            } else {
                val sentAt = System.currentTimeMillis()
                try {
                    session.sendTurnOn() // único envio
                    if (session.waitUntilOn()) {
                        TurnOnResult.Confirmed(before.copy(state = PowerState.ON), sentAt)
                    } else {
                        TurnOnResult.Unconfirmed(sentAt)
                    }
                } catch (_: IOException) {
                    TurnOnResult.Unconfirmed(sentAt)
                }
            }
        }
    }

    private inline fun <T> notSent(block: () -> T): T = try {
        block()
    } catch (e: IOException) {
        throw PlugException(Problem.NO_CONNECTION, e)
    }

    private inner class Session(private val socket: Socket) : Closeable {
        private var sequence = 1
        private var key = localKey.toByteArray(Charsets.ISO_8859_1)
        private lateinit var input: DataInputStream

        init {
            try {
                if (key.size != 16) throw IOException("chave invalida")
                socket.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
                socket.soTimeout = READ_TIMEOUT_MS
                socket.tcpNoDelay = true
                input = DataInputStream(socket.getInputStream().buffered())
                negotiate()
            } catch (e: Exception) {
                close()
                throw if (e is IOException) e else IOException(e)
            }
        }

        private fun negotiate() {
            val mine = randomBytes(16)
            send(TuyaV35Codec.CMD_NEG_START, mine)
            val reply = TuyaV35Codec.read(input, key)
            // Nonce (16) + HMAC (32), às vezes precedidos de 4 bytes de código de retorno.
            val body = if (reply.payload.size >= 52) reply.payload.copyOfRange(4, 52) else reply.payload
            if (reply.command != TuyaV35Codec.CMD_NEG_RESP || body.size < 48) throw IOException("negociacao recusada")
            val theirs = body.copyOf(16)
            if (!MessageDigest.isEqual(body.copyOfRange(16, 48), TuyaV35Codec.hmac(key, mine))) {
                throw IOException("dispositivo nao autenticado")
            }
            send(TuyaV35Codec.CMD_NEG_FINISH, TuyaV35Codec.hmac(key, theirs))
            key = TuyaV35Codec.sessionKey(key, mine, theirs)
        }

        fun query(): PlugReading {
            send(TuyaV35Codec.CMD_QUERY, "{}".toByteArray())
            repeat(MAX_FRAMES) {
                val dps = readDps()
                val on = dps?.opt(TuyaDps.SWITCH) as? Boolean
                if (on != null) {
                    return PlugReading(
                        if (on) PowerState.ON else PowerState.OFF, Route.LOCAL,
                        TuyaDps.parseInching(dps.opt(TuyaDps.INCHING) as? String),
                    )
                }
            }
            throw IOException("resposta sem estado")
        }

        fun sendTurnOn() {
            val time = System.currentTimeMillis() / 1000
            val json = """{"protocol":5,"t":$time,"data":{"dps":{"${TuyaDps.SWITCH}":true}}}"""
            send(TuyaV35Codec.CMD_CONTROL, VERSION_HEADER + json.toByteArray())
        }

        /** Só a própria tomada informando o DP como ligado conta como confirmação. */
        fun waitUntilOn(): Boolean {
            socket.soTimeout = POLL_MS
            val deadline = System.nanoTime() + CONFIRM_MS * 1_000_000L
            while (System.nanoTime() < deadline) {
                try {
                    if (readDps()?.opt(TuyaDps.SWITCH) == true) return true
                } catch (_: SocketTimeoutException) {
                    send(TuyaV35Codec.CMD_QUERY, "{}".toByteArray())
                }
            }
            return false
        }

        private fun readDps(): JSONObject? {
            val payload = TuyaV35Codec.read(input, key).payload
            // Antes do JSON pode haver código de retorno (4 bytes) e cabeçalho de versão (15 bytes).
            val start = payload.take(20).indexOf('{'.code.toByte())
            if (start < 0) return null
            return try {
                val json = JSONObject(String(payload, start, payload.size - start, Charsets.UTF_8))
                json.optJSONObject("dps") ?: json.optJSONObject("data")?.optJSONObject("dps")
            } catch (_: JSONException) {
                null
            }
        }

        private fun send(command: Int, payload: ByteArray) {
            val output = socket.getOutputStream()
            output.write(TuyaV35Codec.encode(sequence++, command, payload, key, randomBytes(12)))
            output.flush()
        }

        override fun close() {
            try {
                socket.close()
            } catch (_: IOException) {
            }
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 1_500
        const val READ_TIMEOUT_MS = 3_000
        const val POLL_MS = 700
        const val CONFIRM_MS = 4_000
        const val MAX_FRAMES = 5
        val VERSION_HEADER = "3.5".toByteArray() + ByteArray(12)
        val random = SecureRandom()
        fun randomBytes(size: Int) = ByteArray(size).also(random::nextBytes)
    }
}
