package com.Inacap.fireguardiot.security

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Hashing de credenciales con PBKDF2-HMAC-SHA256 + sal aleatoria por usuario.
 *
 * Formato almacenado en SQLite:  pbkdf2$<iteraciones>$<sal Base64>$<hash Base64>
 *
 * Se implementa PBKDF2 sobre javax.crypto.Mac("HmacSHA256") para funcionar
 * igual desde minSdk 24 (el algoritmo "PBKDF2WithHmacSHA256" recién existe en API 26).
 */
object PasswordHasher {
    private const val ITERACIONES = 60_000
    private const val LARGO_SAL = 16
    private const val PREFIJO = "pbkdf2"

    fun hash(secreto: String): String {
        require(secreto.isNotEmpty()) { "No se puede aplicar hash a un valor vacío" }
        val sal = ByteArray(LARGO_SAL).also { SecureRandom().nextBytes(it) }
        val derivada = pbkdf2HmacSha256(secreto.toByteArray(Charsets.UTF_8), sal, ITERACIONES)
        return listOf(PREFIJO, ITERACIONES.toString(), b64(sal), b64(derivada)).joinToString("$")
    }

    fun verificar(secreto: String, almacenado: String?): Boolean {
        if (secreto.isEmpty()) return false // HMAC no acepta claves vacías
        val partes = almacenado?.split("$") ?: return false
        if (partes.size != 4 || partes[0] != PREFIJO) return false
        val iteraciones = partes[1].toIntOrNull() ?: return false
        val sal = Base64.decode(partes[2], Base64.NO_WRAP)
        val esperado = Base64.decode(partes[3], Base64.NO_WRAP)
        val calculado = pbkdf2HmacSha256(secreto.toByteArray(Charsets.UTF_8), sal, iteraciones)
        // Comparación en tiempo constante para no filtrar información por tiempos de respuesta
        return MessageDigest.isEqual(esperado, calculado)
    }

    /** Normaliza respuestas secretas para que "Santiago " y "santiago" coincidan. */
    fun normalizarRespuesta(respuesta: String): String = respuesta.trim().lowercase()

    // PBKDF2 (RFC 8018) con un solo bloque de salida de 32 bytes
    private fun pbkdf2HmacSha256(password: ByteArray, sal: ByteArray, iteraciones: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(password, "HmacSHA256"))
        mac.update(sal)
        mac.update(byteArrayOf(0, 0, 0, 1))
        var u = mac.doFinal()
        val resultado = u.copyOf()
        repeat(iteraciones - 1) {
            u = mac.doFinal(u)
            for (i in resultado.indices) {
                resultado[i] = (resultado[i].toInt() xor u[i].toInt()).toByte()
            }
        }
        return resultado
    }

    private fun b64(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)
}
