package app.kateluo.control.domain

enum class PowerState { ON, OFF }

/** Por onde a tomada respondeu. */
enum class Route { LOCAL, CLOUD }

/** Desligamento automático configurado na própria tomada. */
data class AutoOff(val enabled: Boolean, val seconds: Int)

/** Uma leitura confirmada pelo dispositivo. "Desconhecido" é a ausência de leitura. */
data class PlugReading(val state: PowerState, val route: Route, val autoOff: AutoOff?)

enum class Problem {
    NOT_CONFIGURED, NO_CONNECTION, PLUG_OFFLINE, UNCONFIRMED, BAD_CREDENTIALS, CLOUD_EXPIRED, PHONE_CLOCK, OTHER
}

/** Falha em que é GARANTIDO que nenhum comando LIGAR foi executado. */
class PlugException(val problem: Problem, cause: Throwable? = null) : Exception(problem.name, cause)

sealed interface TurnOnResult {
    /** [sentAt] é o instante do envio, e não o da confirmação. */
    data class Confirmed(val reading: PlugReading, val sentAt: Long) : TurnOnResult

    data class AlreadyOn(val reading: PlugReading) : TurnOnResult

    /** O comando pode ter sido executado, mas não houve confirmação. Nunca reenviar. */
    data class Unconfirmed(val sentAt: Long) : TurnOnResult
}

/**
 * Um meio de falar com a tomada. Não existe operação de desligar, por decisão de projeto.
 * Os dois métodos lançam [PlugException] somente quando nada foi enviado.
 */
interface SmartPlug {
    suspend fun read(): PlugReading
    suspend fun turnOn(): TurnOnResult
}
