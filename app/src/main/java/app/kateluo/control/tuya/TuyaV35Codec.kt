package app.kateluo.control.tuya

import java.io.DataInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Quadros do protocolo Tuya local 3.5, validados com a tomada real:
 * prefixo 00006699 | 2 bytes zero | sequência | comando | tamanho | IV 12 | AES-GCM | tag 16 | 00009966
 */
internal object TuyaV35Codec {
    const val CMD_NEG_START = 3
    const val CMD_NEG_RESP = 4
    const val CMD_NEG_FINISH = 5
    const val CMD_CONTROL = 13
    const val CMD_QUERY = 16

    private const val PREFIX = 0x00006699
    private const val SUFFIX = 0x00009966
    private const val HEADER = 18
    private const val IV = 12
    private const val TAG = 16
    private const val MAX_BODY = 8192

    class Frame(val command: Int, val payload: ByteArray)

    fun encode(sequence: Int, command: Int, payload: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        val header = ByteBuffer.allocate(HEADER)
            .putInt(PREFIX).putShort(0).putInt(sequence).putInt(command)
            .putInt(IV + payload.size + TAG).array()
        val sealed = gcm(Cipher.ENCRYPT_MODE, key, iv, header).doFinal(payload)
        return ByteBuffer.allocate(HEADER + IV + sealed.size + 4)
            .put(header).put(iv).put(sealed).putInt(SUFFIX).array()
    }

    fun read(input: DataInputStream, key: ByteArray): Frame {
        val header = ByteArray(HEADER).also(input::readFully)
        val fields = ByteBuffer.wrap(header)
        if (fields.getInt(0) != PREFIX) throw IOException("prefixo inesperado")
        val command = fields.getInt(10)
        val length = fields.getInt(14)
        if (length < IV + TAG || length > MAX_BODY) throw IOException("tamanho invalido")
        val body = ByteArray(length).also(input::readFully)
        if (input.readInt() != SUFFIX) throw IOException("sufixo inesperado")
        try {
            val plain = gcm(Cipher.DECRYPT_MODE, key, body.copyOf(IV), header).doFinal(body, IV, length - IV)
            return Frame(command, plain)
        } catch (e: GeneralSecurityException) {
            throw IOException("autenticacao do quadro falhou", e)
        }
    }

    fun sessionKey(localKey: ByteArray, localNonce: ByteArray, remoteNonce: ByteArray): ByteArray {
        val mixed = ByteArray(16) { (localNonce[it].toInt() xor remoteNonce[it].toInt()).toByte() }
        return gcm(Cipher.ENCRYPT_MODE, localKey, localNonce.copyOf(IV), null).doFinal(mixed).copyOf(16)
    }

    fun hmac(key: ByteArray, data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(data)

    private fun gcm(mode: Int, key: ByteArray, iv: ByteArray, header: ByteArray?): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG * 8, iv))
            // Os 4 bytes do prefixo ficam fora dos dados autenticados.
            if (header != null) updateAAD(header, 4, HEADER - 4)
        }
}
