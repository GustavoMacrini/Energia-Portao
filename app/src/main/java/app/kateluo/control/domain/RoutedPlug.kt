package app.kateluo.control.domain

/**
 * Tenta a rede local e, se ela não alcançar a tomada, a nuvem.
 * Após uma falha local, a nuvem vai na frente por um tempo, para não atrasar cada leitura.
 */
class RoutedPlug(
    private val local: suspend () -> SmartPlug?,
    private val cloud: suspend () -> SmartPlug?,
    private val now: () -> Long = System::currentTimeMillis,
) : SmartPlug {
    private var localFailedAt: Long? = null

    override suspend fun read(): PlugReading = firstAvailable { it.read() }

    override suspend fun turnOn(): TurnOnResult {
        // Trocar de rota só é seguro porque PlugException garante que nada foi enviado.
        val result = firstAvailable { it.turnOn() }
        if (result !is TurnOnResult.Unconfirmed) return result
        // Sem confirmação: apenas lê de novo. Nunca reenvia LIGAR.
        val reading = try {
            read()
        } catch (_: PlugException) {
            return result
        }
        return if (reading.state == PowerState.ON) TurnOnResult.Confirmed(reading, result.sentAt) else result
    }

    private suspend fun <T> firstAvailable(action: suspend (SmartPlug) -> T): T {
        val localPlug = local()
        val cloudPlug = cloud()
        val localIsSuspect = localFailedAt?.let { now() - it < LOCAL_RETRY_MS } ?: false
        val order = listOfNotNull(localPlug, cloudPlug).let { if (localIsSuspect) it.reversed() else it }
        if (order.isEmpty()) throw PlugException(Problem.NOT_CONFIGURED)
        var failure: PlugException? = null
        for (plug in order) {
            try {
                val value = action(plug)
                if (plug === localPlug) localFailedAt = null
                return value
            } catch (e: PlugException) {
                if (plug === localPlug) localFailedAt = now()
                // O motivo da nuvem (ex.: plano vencido) diz mais ao usuário que a falha local.
                if (failure == null || plug === cloudPlug) failure = e
            }
        }
        throw failure!!
    }

    private companion object {
        const val LOCAL_RETRY_MS = 30_000L
    }
}
