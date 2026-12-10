package app.kateluo.control.tuya

import app.kateluo.control.data.isPrivateIpv4
import app.kateluo.control.domain.AutoOff
import app.kateluo.control.domain.PlugException
import app.kateluo.control.domain.PowerState
import app.kateluo.control.domain.Problem
import app.kateluo.control.domain.TurnOnResult
import java.io.DataInputStream
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

private fun String.unhex() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()
private const val KEY = "0123456789abcdef" // chave fictícia

class TuyaV35CodecTest {
    // Vetores gerados pelo TinyTuya, que foi validado com a tomada real.
    private val frame = ("00006699000000000001000000100000001e6162636465666768696a6b6c" +
        "9eafa4b6c59a5fb0bdf4cedc1e53347108a200009966").unhex()

    @Test fun `codifica igual a referencia`() = assertArrayEquals(
        frame, TuyaV35Codec.encode(1, 16, "{}".toByteArray(), KEY.toByteArray(), "abcdefghijkl".toByteArray()),
    )

    @Test fun `decodifica o quadro`() {
        val read = TuyaV35Codec.read(DataInputStream(frame.inputStream()), KEY.toByteArray())
        assertEquals(16, read.command)
        assertEquals("{}", String(read.payload))
    }

    @Test(expected = IOException::class) fun `recusa quadro adulterado`() {
        val bad = frame.copyOf().also { it[31] = (it[31] + 1).toByte() }
        TuyaV35Codec.read(DataInputStream(bad.inputStream()), KEY.toByteArray())
    }

    @Test fun `chave de sessao igual a referencia`() = assertArrayEquals(
        "995ba0797218575a8c42637ebce7cc51".unhex(),
        TuyaV35Codec.sessionKey(
            KEY.toByteArray(), ByteArray(16) { it.toByte() }, ByteArray(16) { (100 + it).toByte() },
        ),
    )

    @Test fun `le o desligamento automatico`() {
        assertEquals(AutoOff(true, 5), TuyaDps.parseInching("AQAF"))
        assertEquals(AutoOff(true, 120), TuyaDps.parseInching("AQB4"))
        assertEquals(AutoOff(true, 300), TuyaDps.parseInching("AQEs")) // lido da tomada com 5 min
        assertEquals(AutoOff(false, 5), TuyaDps.parseInching("AAAF"))
        assertNull(TuyaDps.parseInching("lixo!"))
        assertNull(TuyaDps.parseInching(null))
    }

    @Test fun `aceita so ip privado`() {
        assertTrue(isPrivateIpv4("192.168.0.50"))
        assertFalse(isPrivateIpv4("8.8.8.8"))
        assertFalse(isPrivateIpv4("192.168.0"))
        assertFalse(isPrivateIpv4("tomada.example.com"))
    }
}

/** Tomada falsa que fala o protocolo 3.5 por TCP em 127.0.0.1. */
private class FakeDevice(private val mute: Boolean = false) : AutoCloseable {
    private val server = ServerSocket(0)
    val port get() = server.localPort
    @Volatile var on = false
    @Volatile var controls = 0

    init {
        thread(isDaemon = true) {
            while (!server.isClosed) try { serve(server.accept()) } catch (_: IOException) { }
        }
    }

    private fun serve(socket: Socket) = socket.use {
        val input = DataInputStream(it.getInputStream())
        var key = KEY.toByteArray()
        var seq = 1
        fun send(cmd: Int, body: ByteArray) =
            it.getOutputStream().write(TuyaV35Codec.encode(seq++, cmd, body, key, ByteArray(12) { seq.toByte() }))
        val client = TuyaV35Codec.read(input, key).payload
        val mine = ByteArray(16) { 7 }
        send(4, ByteArray(4) + mine + TuyaV35Codec.hmac(key, client))
        assertArrayEquals(TuyaV35Codec.hmac(key, mine), TuyaV35Codec.read(input, key).payload)
        key = TuyaV35Codec.sessionKey(key, client, mine)
        while (true) {
            val frame = TuyaV35Codec.read(input, key)
            if (frame.command == 13) {
                controls++
                if (mute) return
                assertTrue(String(frame.payload).startsWith("3.5"))
                on = true
                send(13, ByteArray(4))
            } else {
                send(16, ByteArray(4) + """{"dps":{"1":$on,"43":"AQB4"}}""".toByteArray())
            }
        }
    }

    override fun close() = server.close()
}

class LocalPlugTest {
    @Test fun `le e liga com um so envio`() = runTest {
        FakeDevice().use { device ->
            val plug = LocalPlug("127.0.0.1", KEY, device.port)
            assertEquals(PowerState.OFF, plug.read().state)
            val result = plug.turnOn() as TurnOnResult.Confirmed
            assertEquals(AutoOff(true, 120), result.reading.autoOff)
            assertEquals(1, device.controls)
            assertTrue(plug.turnOn() is TurnOnResult.AlreadyOn)
            assertEquals(1, device.controls)
        }
    }

    @Test fun `queda apos o envio fica sem confirmacao e nao repete`() = runTest {
        FakeDevice(mute = true).use { device ->
            assertTrue(LocalPlug("127.0.0.1", KEY, device.port).turnOn() is TurnOnResult.Unconfirmed)
            assertEquals(1, device.controls)
        }
    }

    @Test fun `chave errada falha sem enviar`() = runTest {
        FakeDevice().use { device ->
            try {
                LocalPlug("127.0.0.1", "fedcba9876543210", device.port).turnOn()
                fail()
            } catch (e: PlugException) {
                assertEquals(Problem.NO_CONNECTION, e.problem)
            }
            assertEquals(0, device.controls)
        }
    }
}

class TuyaCloudTest {
    private val credentials = CloudCredentials(TuyaRegion.US_WEST, "id", "segredo")
    private var posts = 0
    private var tokens = 0
    private var online = true
    private var on = false
    private var onPost: () -> String = { on = true; """{"success":true,"result":true}""" }

    private val cloud = TuyaCloud(credentials, http = { method, url, _, _ ->
        when {
            "/token" in url -> { tokens++; """{"success":true,"result":{"access_token":"t$tokens","expire_time":7200}}""" }
            method == "POST" -> { posts++; onPost() }
            else -> """{"success":true,"result":{"online":$online,"status":[
                {"code":"switch_1","value":$on},{"code":"switch_inching","value":"AQAF"}]}}"""
        }
    })

    @Test fun `liga e confirma por nova leitura`() = runTest {
        assertTrue(cloud.plug("d").turnOn() is TurnOnResult.Confirmed)
        assertEquals(1, posts)
        assertEquals(1, tokens)
    }

    @Test fun `tomada offline nao e tratada como estado valido`() = runTest {
        online = false
        try {
            cloud.plug("d").turnOn()
            fail()
        } catch (e: PlugException) {
            assertEquals(Problem.PLUG_OFFLINE, e.problem)
        }
        assertEquals(0, posts)
    }

    @Test fun `queda durante o envio nao repete`() = runTest {
        onPost = { throw IOException() }
        assertTrue(cloud.plug("d").turnOn() is TurnOnResult.Unconfirmed)
        assertEquals(1, posts)
    }

    @Test fun `plano vencido e informado`() = runTest {
        onPost = { """{"success":false,"code":28841002,"msg":"x"}""" }
        try {
            cloud.plug("d").turnOn()
            fail()
        } catch (e: PlugException) {
            assertEquals(Problem.CLOUD_EXPIRED, e.problem)
        }
    }

    @Test fun `token recusado e renovado`() = runTest {
        onPost = {
            if (posts == 1) """{"success":false,"code":1010,"msg":"token invalid"}"""
            else { on = true; """{"success":true,"result":true}""" }
        }
        assertTrue(cloud.plug("d").turnOn() is TurnOnResult.Confirmed)
        assertEquals(2, tokens)
    }
}
