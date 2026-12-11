package com.Inacap.fireguardiot.security

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cifrado en tránsito con AES-256-GCM para la red local (app ↔ ESP32 y app ↔ app).
 *
 * - Clave de 256 bits = SHA-256(clave compartida). El ESP32 deriva la misma clave.
 * - Cada mensaje lleva un IV aleatorio de 12 bytes.
 * - GCM agrega un tag de autenticación de 16 bytes: si alguien modifica el mensaje
 *   o no conoce la clave, descifrar() devuelve null y el mensaje se descarta.
 *
 * Formato en la red (una línea por mensaje):  Base64(IV || texto cifrado || tag)
 */
class SecureChannel(claveCompartida: String) {
    private val clave = SecretKeySpec(
        MessageDigest.getInstance("SHA-256").digest(claveCompartida.toByteArray(Charsets.UTF_8)),
        "AES"
    )
    private val random = SecureRandom()

    fun cifrar(texto: String): String {
        val iv = ByteArray(IV_LEN).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, clave, GCMParameterSpec(TAG_BITS, iv))
        val cifrado = cipher.doFinal(texto.toByteArray(Charsets.UTF_8)) // incluye el tag al final
        return Base64.encodeToString(iv + cifrado, Base64.NO_WRAP)
    }

    fun descifrar(linea: String): String? = try {
        val datos = Base64.decode(linea.trim(), Base64.NO_WRAP)
        if (datos.size < IV_LEN + TAG_BITS / 8) {
            null
        } else {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, clave, GCMParameterSpec(TAG_BITS, datos, 0, IV_LEN))
            String(cipher.doFinal(datos, IV_LEN, datos.size - IV_LEN), Charsets.UTF_8)
        }
    } catch (_: Exception) {
        null // clave incorrecta, mensaje alterado o no cifrado
    }

    companion object {
        private const val IV_LEN = 12
        private const val TAG_BITS = 128
    }
}
