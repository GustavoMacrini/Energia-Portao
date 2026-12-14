package app.kateluo.control

import app.kateluo.control.domain.ArrivalDecision
import app.kateluo.control.domain.ArrivalRules
import app.kateluo.control.domain.ArrivalSettings
import app.kateluo.control.domain.ArrivalState
import app.kateluo.control.domain.HomePlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArrivalRulesTest {
    private val settings = ArrivalSettings(
        enabled = true, home = HomePlace(-23.5, -46.6, 8f), nearMeters = 250, minAwayMinutes = 20,
    )
    private val minute = 60_000L
    private val start = 1_000_000_000L

    @Test fun `saiu, ficou fora o tempo minimo e voltou - liga uma vez`() {
        val away = ArrivalRules.leftFar(ArrivalState(), start)
        val (after, decision) = ArrivalRules.enteredNear(away, settings, start + 20 * minute)
        assertEquals(ArrivalDecision.TurnOn, decision)
        assertNull("a chegada consome a saida", after.awaySince)
        // Um segundo aviso de chegada (GPS oscilando no portao) nao liga de novo.
        assertEquals(ArrivalDecision.Ignore, ArrivalRules.enteredNear(after, settings, start + 21 * minute).second)
    }

    @Test fun `saida rapida nao liga e e esquecida`() {
        val away = ArrivalRules.leftFar(ArrivalState(), start)
        val (after, decision) = ArrivalRules.enteredNear(away, settings, start + 5 * minute)
        assertEquals(ArrivalDecision.TooSoon(5 * minute), decision)
        assertNull(after.awaySince)
    }

    @Test fun `em casa a noite toda nao liga`() {
        // Sem saida registrada, entrar na cerca (por exemplo, ao registrar) nao faz nada.
        val (after, decision) = ArrivalRules.enteredNear(ArrivalState(), settings, start + 600 * minute)
        assertEquals(ArrivalDecision.Ignore, decision)
        assertNull(after.awaySince)
    }

    @Test fun `segunda saida sem chegada mantem o inicio da primeira`() {
        val first = ArrivalRules.leftFar(ArrivalState(), start)
        val second = ArrivalRules.leftFar(first, start + 30 * minute)
        assertEquals(start, second.awaySince)
    }

    @Test fun `funcao desligada nao liga`() {
        val away = ArrivalRules.leftFar(ArrivalState(), start)
        val (_, decision) = ArrivalRules.enteredNear(away, settings.copy(enabled = false), start + 60 * minute)
        assertEquals(ArrivalDecision.Ignore, decision)
    }

    @Test fun `casa nao marcada nao liga`() {
        val away = ArrivalRules.leftFar(ArrivalState(), start)
        val (_, decision) = ArrivalRules.enteredNear(away, settings.copy(home = null), start + 60 * minute)
        assertEquals(ArrivalDecision.Ignore, decision)
    }

    @Test fun `relogio do celular voltou no tempo - nao liga`() {
        val away = ArrivalRules.leftFar(ArrivalState(), start)
        val (after, decision) = ArrivalRules.enteredNear(away, settings, start - 5 * minute)
        assertEquals(ArrivalDecision.Ignore, decision)
        assertNull(after.awaySince)
    }

    @Test fun `padroes - chegada 250 m, saida 750 m, 20 min fora`() {
        val d = ArrivalSettings()
        assertEquals(250, d.nearMeters)
        assertEquals(750, d.farMeters)
        assertEquals(20, d.minAwayMinutes)
    }

    @Test fun `valores fora dos limites sao corrigidos`() {
        val fixed = ArrivalSettings(nearMeters = 50, farMeters = 120, minAwayMinutes = 0).normalized()
        assertEquals(100, fixed.nearMeters)
        assertEquals("saida sempre 100 m alem da chegada", 200, fixed.farMeters)
        assertEquals(1, fixed.minAwayMinutes)
        val big = ArrivalSettings(nearMeters = 5_000, farMeters = 99_999, minAwayMinutes = 9_999).normalized()
        assertEquals(2_000, big.nearMeters)
        assertEquals(20_000, big.farMeters)
        assertEquals(1_440, big.minAwayMinutes)
    }

    @Test fun `saida configurada valida e mantida`() {
        val custom = ArrivalSettings(nearMeters = 300, farMeters = 1_500, minAwayMinutes = 45)
        assertEquals(custom, custom.normalized())
    }
}
