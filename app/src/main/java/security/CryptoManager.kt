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

/** Datos visibles de la clave compartida actual (nunca la clave misma). */
data class InfoClave(
    val version: Int,
    val fecha: String,
    val huella: String,
    val esDeFabrica: Boolean,
    val hayAnterior: Boolean
)

/**
 * Configuración sensible de la app: la clave compartida con el ESP32, guardada cifrada con
 * el Keystore, junto con su versión, fecha de cambio y huella. Se conserva la clave anterior
 * (también cifrada) para poder volver atrás si el ESP32 todavía no se actualizó.
 */
object ConfigSegura {
    private const val PREFS = "fireguard_config"
    private const val KEY_CLAVE = "clave_dispositivo"
    private const val KEY_ANTERIOR = "clave_anterior"
    private const val KEY_VERSION = "clave_version"
    private const val KEY_FECHA = "clave_fecha"

    /** Debe coincidir con CLAVE_DISPOSITIVO del código del ESP32. Cámbiala en ambos lados. */
    const val CLAVE_POR_DEFECTO = "FireGuard-Inacap-2026"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun obtenerClaveDispositivo(context: Context): String {
        val guardada = prefs(context).getString(KEY_CLAVE, null) ?: return CLAVE_POR_DEFECTO
        return CryptoManager.descifrar(guardada)
    }

    /** Guarda una clave nueva: la actual pasa a ser la anterior y la versión sube en 1. */
    fun guardarClaveDispositivo(context: Context, clave: String) {
        val p = prefs(context)
        val actual = p.getString(KEY_CLAVE, null) ?: CryptoManager.cifrar(CLAVE_POR_DEFECTO)
        p.edit()
            .putString(KEY_ANTERIOR, actual)
            .putString(KEY_CLAVE, CryptoManager.cifrar(clave))
            .putInt(KEY_VERSION, p.getInt(KEY_VERSION, 1) + 1)
            .putString(KEY_FECHA, java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date()))
            .apply()
    }

    /** Vuelve a la clave anterior (por ejemplo, si el ESP32 aún no tiene la nueva). */
    fun restaurarClaveAnterior(context: Context): Boolean {
        val p = prefs(context)
        val anterior = p.getString(KEY_ANTERIOR, null) ?: return false
        guardarClaveDispositivo(context, CryptoManager.descifrar(anterior))
        p.edit().remove(KEY_ANTERIOR).apply()
        return true
    }

    fun info(context: Context): InfoClave {
        val p = prefs(context)
        val clave = obtenerClaveDispositivo(context)
        return InfoClave(
            version = p.getInt(KEY_VERSION, 1),
            fecha = p.getString(KEY_FECHA, null) ?: "de fábrica",
            huella = huella(clave),
            esDeFabrica = clave == CLAVE_POR_DEFECTO,
            hayAnterior = p.contains(KEY_ANTERIOR)
        )
    }

    /**
     * Huella de la clave para compararla sin mostrarla: los primeros 4 bytes de
     * SHA-256(SHA-256(clave)), en hexadecimal (por ejemplo 3FA2-91C0).
     */
    fun huella(clave: String): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        val h = md.digest(md.digest(clave.toByteArray(Charsets.UTF_8)))
        val hex = h.take(4).joinToString("") { "%02X".format(it) }
        return hex.substring(0, 4) + "-" + hex.substring(4, 8)
    }
}
