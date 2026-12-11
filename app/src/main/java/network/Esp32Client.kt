package com.Inacap.fireguardiot.network

import com.Inacap.fireguardiot.security.SecureChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Cliente TCP persistente hacia el ESP32 (servidor en el puerto 8888), con canal cifrado.
 *
 * Cada línea viaja cifrada con AES-256-GCM (ver SecureChannel). El texto en claro es:
 *     <idSesion>|<secuencia>|<comando>
 *
 * - Al conectarse, el ESP32 envía HELLO con un idSesion aleatorio nuevo.
 * - Cada lado numera sus mensajes; se rechaza cualquier mensaje con otra sesión o con una
 *   secuencia ya vista (protección contra repetición / replay).
 *
 * ESP32 -> app:  HELLO, FIRE_ALERT, SAFE, TEST_ALARM
 * app -> ESP32:  SILENCIAR, PRUEBA, RESET
 */
class Esp32Client {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var trabajo: Job? = null
    @Volatile private var socket: Socket? = null
    @Volatile private var writer: PrintWriter? = null
    @Volatile private var canal: SecureChannel? = null
    @Volatile private var idSesion: String? = null
    private var ultimaSecuenciaRecibida = 0L
    private var secuenciaEnvio = 0L
    private val lock = Any()

    fun conectar(
        ip: String,
        claveCompartida: String,
        puerto: Int = 8888,
        onEstado: (String) -> Unit,
        onMensaje: (String) -> Unit
    ) {
        desconectar()
        canal = SecureChannel(claveCompartida)
        trabajo = scope.launch {
            var espera = ESPERA_MIN_MS
            while (isActive) {
                try {
                    withContext(Dispatchers.Main) { onEstado("Conectando a ESP32 ($ip:$puerto)...") }
                    val s = Socket()
                    s.connect(InetSocketAddress(ip.trim(), puerto), 3000)
                    synchronized(lock) {
                        socket = s
                        writer = PrintWriter(s.getOutputStream(), true)
                        idSesion = null
                        ultimaSecuenciaRecibida = 0
                        secuenciaEnvio = 0
                    }

                    val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                    while (isActive) {
                        val linea = reader.readLine() ?: break // null = el ESP32 cerró la conexión
                        if (linea.isBlank()) continue
                        val comando = validarMensaje(linea)
                        if (comando == null) {
                            withContext(Dispatchers.Main) {
                                onEstado("Mensaje rechazado: clave incorrecta, alterado o repetido")
                            }
                            continue
                        }
                        if (comando == "HELLO") {
                            espera = ESPERA_MIN_MS // conexión sana: reinicia el backoff
                            withContext(Dispatchers.Main) {
                                onEstado("ESP32 conectado ($ip) · canal cifrado AES-256-GCM")
                            }
                        } else {
                            withContext(Dispatchers.Main) { onMensaje(comando) }
                        }
                    }
                } catch (_: Exception) {
                    // Se maneja abajo como desconexión
                } finally {
                    cerrarSocket()
                }
                if (isActive) {
                    // Reconexión automática con espera creciente (2 s, 4 s, 8 s... hasta 30 s)
                    // para no gastar batería ni Wi-Fi si el ESP32 está apagado.
                    val segundos = espera / 1000
                    withContext(Dispatchers.Main) {
                        onEstado("ESP32 desconectado, reintentando en $segundos s...")
                    }
                    delay(espera)
                    espera = (espera * 2).coerceAtMost(ESPERA_MAX_MS)
                }
            }
        }
    }

    /** Descifra, verifica sesión y secuencia. Devuelve el comando o null si se debe descartar. */
    private fun validarMensaje(linea: String): String? {
        val texto = canal?.descifrar(linea) ?: return null
        val partes = texto.split("|", limit = 3)
        if (partes.size != 3) return null
        val sesion = partes[0]
        val secuencia = partes[1].toLongOrNull() ?: return null
        val comando = partes[2]

        synchronized(lock) {
            if (idSesion == null) {
                // El primer mensaje de cada conexión debe ser HELLO: fija la sesión
                if (comando != "HELLO") return null
                idSesion = sesion
                ultimaSecuenciaRecibida = secuencia
                return comando
            }
            if (sesion != idSesion || secuencia <= ultimaSecuenciaRecibida) return null
            ultimaSecuenciaRecibida = secuencia
            return comando
        }
    }

    /** Envía un comando cifrado al ESP32. onResultado(false) si no hay canal establecido. */
    fun enviar(comando: String, onResultado: (Boolean) -> Unit = {}) {
        scope.launch {
            val ok = synchronized(lock) {
                val w = writer
                val sesion = idSesion
                val c = canal
                if (w == null || sesion == null || c == null) {
                    false
                } else {
                    secuenciaEnvio += 1
                    w.println(c.cifrar("$sesion|$secuenciaEnvio|$comando"))
                    !w.checkError()
                }
            }
            withContext(Dispatchers.Main) { onResultado(ok) }
        }
    }

    companion object {
        private const val ESPERA_MIN_MS = 2_000L
        private const val ESPERA_MAX_MS = 30_000L
    }

    fun desconectar() {
        trabajo?.cancel()
        trabajo = null
        cerrarSocket()
    }

    private fun cerrarSocket() {
        synchronized(lock) {
            try { socket?.close() } catch (_: Exception) { }
            socket = null
            writer = null
            idSesion = null
        }
    }
}
