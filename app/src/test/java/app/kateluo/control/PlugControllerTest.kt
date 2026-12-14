package app.kateluo.control

import app.kateluo.control.domain.AutoOff
import app.kateluo.control.domain.DurationSetting
import app.kateluo.control.domain.PlugController
import app.kateluo.control.domain.PlugException
import app.kateluo.control.domain.PlugReading
import app.kateluo.control.domain.PowerState
import app.kateluo.control.domain.Problem
import app.kateluo.control.domain.RoutedPlug
import app.kateluo.control.domain.Route
import app.kateluo.control.domain.SmartPlug
import app.kateluo.control.domain.TimerStore
import app.kateluo.control.domain.TimerWindow
import app.kateluo.control.domain.TurnOnOutcome
import app.kateluo.control.domain.TurnOnResult
import app.kateluo.control.domain.formatDuration
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

private class FakePlug(val route: Route = Route.LOCAL) : SmartPlug {
    var state = PowerState.OFF
    var autoOff: AutoOff? = AutoOff(true, 120)
    var down: Problem? = null
    var confirm = true
    var sends = 0
    var clock = 0L

    override suspend fun read(): PlugReading {
        down?.let { throw PlugException(it) }
        return PlugReading(state, route, autoOff)
    }

    override suspend fun turnOn(): TurnOnResult {
        val before = read()
        if (before.state == PowerState.ON) return TurnOnResult.AlreadyOn(before)
        delay(10)
        sends++
        if (!confirm) return TurnOnResult.Unconfirmed(clock)
        state = PowerState.ON
        return TurnOnResult.Confirmed(read(), clock)
    }
}

private class FakeTimers(var value: TimerWindow? = null) : TimerStore {
    override suspend fun load() = value
    override suspend fun save(window: TimerWindow?) { value = window }
}

class PlugControllerTest {
    private val plug = FakePlug()
    private val timers = FakeTimers()
    private var now = 1_000_000L
    private var setting = DurationSetting()
    private fun controller() = PlugController(plug, timers, { setting }, { now })

    @Test fun `liga e inicia a contagem com o tempo da tomada`() = runTest {
        plug.clock = now
        val c = controller()
        c.turnOn()
        assertEquals(1, plug.sends)
        assertEquals(PowerState.ON, c.snapshot.value.reading?.state)
        assertEquals(TimerWindow(now, now + 120_000), timers.value)
    }

    @Test fun `tocar com a tomada ligada nao envia nada`() = runTest {
        plug.state = PowerState.ON
        val c = controller()
        c.turnOn()
        assertEquals(0, plug.sends)
        assertNull("nao inventa tempo restante", c.snapshot.value.timer)
    }

    @Test fun `toques repetidos enviam um so comando`() = runTest {
        val c = controller()
        repeat(5) { launch { c.turnOn() } }
        testScheduler.advanceUntilIdle()
        assertEquals(1, plug.sends)
    }

    @Test fun `o resultado diz o que aconteceu, para o aviso`() = runTest {
        plug.clock = now
        val c = controller()
        assertEquals(TurnOnOutcome.TurnedOn(TimerWindow(now, now + 120_000)), c.turnOn())
        assertEquals(TurnOnOutcome.AlreadyOn, c.turnOn())
        plug.state = PowerState.OFF
        plug.down = Problem.NO_CONNECTION
        assertEquals(TurnOnOutcome.Failed(Problem.NO_CONNECTION), c.turnOn())
        plug.down = null
        plug.confirm = false
        assertEquals(TurnOnOutcome.Unconfirmed, c.turnOn())
    }

    @Test fun `pedido durante outro acionamento e ignorado`() = runTest {
        val c = controller()
        val outcomes = mutableListOf<TurnOnOutcome>()
        repeat(3) { launch { outcomes += c.turnOn() } }
        testScheduler.advanceUntilIdle()
        assertEquals(2, outcomes.count { it == TurnOnOutcome.Busy })
        assertEquals(1, plug.sends)
    }

    @Test fun `sem confirmacao nao mostra ligada nem reenvia`() = runTest {
        plug.confirm = false
        val c = controller()
        c.turnOn()
        assertEquals(1, plug.sends)
        assertNull(c.snapshot.value.reading)
        assertEquals(Problem.UNCONFIRMED, c.snapshot.value.problem)
        assertNull(c.snapshot.value.timer)
    }

    @Test fun `falha de rede vira desconhecido e guarda a ultima leitura`() = runTest {
        val c = controller()
        c.refresh()
        plug.down = Problem.NO_CONNECTION
        c.refresh()
        assertNull(c.snapshot.value.reading)
        assertEquals(PowerState.OFF, c.snapshot.value.lastSeen?.state)
    }

    @Test fun `botao fisico observado inicia a contagem`() = runTest {
        val c = controller()
        c.refresh()
        val lastOff = now
        now += 3_000
        plug.state = PowerState.ON
        c.refresh()
        assertEquals(TimerWindow(lastOff, lastOff + 120_000), timers.value)
    }

    @Test fun `ligada em momento desconhecido nao inicia a contagem`() = runTest {
        val c = controller()
        c.refresh()
        now += 60_000
        plug.state = PowerState.ON
        c.refresh()
        assertNull(c.snapshot.value.timer)
    }

    @Test fun `recupera a contagem ao reabrir e encerra ao desligar`() = runTest {
        timers.value = TimerWindow(now - 20_000, now + 100_000)
        plug.state = PowerState.ON
        val c = controller()
        c.refresh()
        assertEquals(100L, c.snapshot.value.timer?.remainingSeconds(now))
        plug.state = PowerState.OFF
        c.refresh()
        assertNull(timers.value)
    }

    @Test fun `contagem salva e descartada se o relogio voltou`() = runTest {
        timers.value = TimerWindow(now + 60_000, now + 180_000)
        plug.state = PowerState.ON
        val c = controller()
        c.refresh()
        assertNull(c.snapshot.value.timer)
    }

    @Test fun `sem desligamento automatico nao ha contagem`() = runTest {
        plug.autoOff = AutoOff(false, 120)
        val c = controller()
        c.turnOn()
        assertNull(c.snapshot.value.timer)
    }

    @Test fun `duracao manual vale quando escolhida ou quando a tomada nao informa`() {
        assertEquals(30, DurationSetting(false, 30).resolve(AutoOff(true, 5)))
        assertEquals(5, DurationSetting(true, 30).resolve(AutoOff(true, 5)))
        assertEquals(30, DurationSetting(true, 30).resolve(null))
    }

    @Test fun `formata o tempo`() {
        assertEquals("02:00", formatDuration(120))
        assertEquals("01:00:05", formatDuration(3605))
    }
}

class RoutedPlugTest {
    private val local = FakePlug(Route.LOCAL)
    private val cloud = FakePlug(Route.CLOUD)
    private var now = 0L
    private fun routed() = RoutedPlug({ local }, { cloud }, { now })

    @Test fun `prefere a rede local`() = runTest {
        assertEquals(Route.LOCAL, routed().read().route)
    }

    @Test fun `usa a nuvem quando a local nao alcanca`() = runTest {
        local.down = Problem.NO_CONNECTION
        routed().turnOn()
        assertEquals(0, local.sends)
        assertEquals(1, cloud.sends)
    }

    @Test fun `envio local sem confirmacao nunca e repetido pela nuvem`() = runTest {
        local.confirm = false
        assertTrue(routed().turnOn() is TurnOnResult.Unconfirmed)
        assertEquals(1, local.sends)
        assertEquals(0, cloud.sends)
    }

    @Test fun `volta a usar a local depois de um tempo`() = runTest {
        val plug = routed()
        local.down = Problem.NO_CONNECTION
        assertEquals(Route.CLOUD, plug.read().route)
        local.down = null
        assertEquals(Route.CLOUD, plug.read().route)
        now += 31_000
        assertEquals(Route.LOCAL, plug.read().route)
    }

    @Test fun `informa o motivo da nuvem quando as duas falham`() = runTest {
        local.down = Problem.NO_CONNECTION
        cloud.down = Problem.CLOUD_EXPIRED
        try {
            routed().read()
            fail()
        } catch (e: PlugException) {
            assertEquals(Problem.CLOUD_EXPIRED, e.problem)
        }
    }
}
