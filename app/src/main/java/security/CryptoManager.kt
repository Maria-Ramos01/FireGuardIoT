package com.Inacap.fireguardiot.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Cifrado en reposo con AES-256-GCM.
 * La clave se genera y queda guardada dentro del Android Keystore: nunca sale del
 * almacén seguro del teléfono y no puede copiarse junto con la base de datos.
 *
 * Formato de un valor cifrado:  enc:<Base64(IV de 12 bytes || texto cifrado || tag)>
 */
object CryptoManager {
    private const val KEYSTORE = "AndroidKeyStore"
    private const val ALIAS = "fireguard_reposo_aes256"
    private const val TRANSFORMACION = "AES/GCM/NoPadding"
    private const val PREFIJO = "enc:"

    private fun obtenerClave(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }

        val generador = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generador.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generador.generateKey()
    }

    fun cifrar(texto: String): String {
        val cipher = Cipher.getInstance(TRANSFORMACION)
        cipher.init(Cipher.ENCRYPT_MODE, obtenerClave()) // el Keystore genera un IV aleatorio
        val cifrado = cipher.doFinal(texto.toByteArray(Charsets.UTF_8))
        return PREFIJO + Base64.encodeToString(cipher.iv + cifrado, Base64.NO_WRAP)
    }

    fun descifrar(valor: String): String {
        if (!valor.startsWith(PREFIJO)) return valor // datos antiguos sin cifrar
        return try {
            val datos = Base64.decode(valor.removePrefix(PREFIJO), Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMACION)
            cipher.init(Cipher.DECRYPT_MODE, obtenerClave(), GCMParameterSpec(128, datos, 0, 12))
            String(cipher.doFinal(datos, 12, datos.size - 12), Charsets.UTF_8)
        } catch (_: Exception) {
            "[dato cifrado no legible]"
        }
    }
}

/**
 * Configuración sensible de la app (clave compartida con el ESP32),
 * guardada cifrada con el Keystore.
 */
object ConfigSegura {
    private const val PREFS = "fireguard_config"
    private const val KEY_CLAVE_DISPOSITIVO = "clave_dispositivo"

    /** Debe coincidir con CLAVE_DISPOSITIVO del código del ESP32. Cámbiala en ambos lados. */
    const val CLAVE_POR_DEFECTO = "FireGuard-Inacap-2026"

    fun obtenerClaveDispositivo(context: Context): String {
        val guardada = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_CLAVE_DISPOSITIVO, null) ?: return CLAVE_POR_DEFECTO
        return CryptoManager.descifrar(guardada)
    }

    fun guardarClaveDispositivo(context: Context, clave: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CLAVE_DISPOSITIVO, CryptoManager.cifrar(clave))
            .apply()
    }
}
