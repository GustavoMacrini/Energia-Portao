package app.kateluo.control.tuya

import app.kateluo.control.domain.AutoOff
import java.util.Base64

/** Pontos de dados (DPs) confirmados nesta tomada (Smart plug+ / LN CB2S). */
internal object TuyaDps {
    const val SWITCH = "1"
    const val INCHING = "43"
    const val SWITCH_CODE = "switch_1"
    const val INCHING_CODE = "switch_inching"

    /** Formato observado: 1 byte de ativação + 2 bytes com os segundos (01 00 05 = 5 s). */
    fun parseInching(value: String?): AutoOff? {
        if (value == null) return null
        val bytes = try {
            Base64.getDecoder().decode(value)
        } catch (_: IllegalArgumentException) {
            return null
        }
        if (bytes.size != 3) return null
        val seconds = ((bytes[1].toInt() and 0xff) shl 8) or (bytes[2].toInt() and 0xff)
        return when {
            bytes[0].toInt() == 0 -> AutoOff(false, seconds)
            bytes[0].toInt() == 1 && seconds > 0 -> AutoOff(true, seconds)
            else -> null // formato desconhecido: não adivinhar
        }
    }
}
