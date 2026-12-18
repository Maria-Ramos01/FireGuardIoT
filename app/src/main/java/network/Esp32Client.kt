package com.Inacap.fireguardiot.network

import com.Inacap.fireguardiot.security.SecureChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException

/** Estado de la conexión con el ESP32, para mostrarlo con detalle en pantalla. */
sealed class EstadoConexion {
    object Desconectado : EstadoConexion()
    data class Conectando(val ip: String, val intento: Int) : EstadoConexion()
    data class Conectado(val ip: String, val desdeMs: Long) : EstadoConexion()
    data class Reintentando(val intento: Int, val segundosRestantes: Int, val motivo: String) : EstadoConexion()
    /** La clave no coincide con la del ESP32: no se reintenta solo, porque fallaría siempre. */
    object ClaveRechazada : EstadoConexion()
}

/** Resultado de probar una clave contra el ESP32 sin quedarse conectado. */
enum class ResultadoPruebaClave { OK, CLAVE_INCORRECTA, SIN_CONEXION }

/**
 * Cliente TCP persistente hacia el ESP32 (servidor en el puerto 8888), con canal cifrado.
 *
 * Cada línea viaja cifrada con AES-256-GCM (ver SecureChannel). El texto en claro es:
 *     <idSesion>|<secuencia>|<comando>
 *
 * - Al conectarse, el ESP32 envía HELLO con un idSesion aleatorio nuevo.
 * - Cada lado numera sus mensajes; se rechaza cualquier mensaje con otra sesión o con una
 *   secuencia ya vista (protección contra repetición / replay).
 * - Si la conexión se cae, reintenta con espera creciente (2, 4, 8, 16, 30 s) e informa
 *   el número de intento y la cuenta regresiva; reintentarAhora() salta la espera.
 *
 * ESP32 -> app:  HELLO, FIRE_ALERT, SAFE, TEST_ALARM, LOG:<evento>:<segundos>
 * app -> ESP32:  SILENCIAR, PRUEBA, RESET
 */
class Esp32Client {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var trabajo: Job? = null
    private val senalReintento = Channel<Unit>(Channel.CONFLATED)
    @Volatile private var socket: Socket? = null
    @Volatile private var writer: PrintWriter? = null
    @Volatile private var canal: SecureChannel? = null
    @Volatile private var idSesion: String? = null
    private var ultimaSecuenciaRecibida = 0L
    private var secuenciaEnvio = 0L
    private val lock = Any()

    /**
     * @param onEstado cambios de estado de la conexión (para la tarjeta "Nodo ESP32")
     * @param onMensaje comandos válidos recibidos del ESP32
     * @param onAviso avisos puntuales, por ejemplo un mensaje rechazado por repetido o alterado
     */
    fun conectar(
        ip: String,
        claveCompartida: String,
        puerto: Int = 8888,
        onEstado: (EstadoConexion) -> Unit,
        onMensaje: (String) -> Unit,
        onAviso: (String) -> Unit = {}
    ) {
        desconectar()
        canal = SecureChannel(claveCompartida)
        while (senalReintento.tryReceive().isSuccess) { /* descarta señales viejas */ }
        trabajo = scope.launch {
            var espera = ESPERA_MIN_MS
            var intento = 0
            while (isActive) {
                intento++
                var motivo = "No se pudo conectar"
                try {
                    withContext(Dispatchers.Main) { onEstado(EstadoConexion.Conectando(ip, intento)) }
                    val s = Socket()
                    s.connect(InetSocketAddress(ip.trim(), puerto), 3000)
                    s.keepAlive = true
                    s.soTimeout = 5000 // el HELLO debe llegar en 5 s
                    synchronized(lock) {
                        socket = s
                        writer = PrintWriter(s.getOutputStream(), true)
                        idSesion = null
                        ultimaSecuenciaRecibida = 0
                        secuenciaEnvio = 0
                    }

                    val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                    val primera = reader.readLine() ?: throw IllegalStateException("El ESP32 cerró la conexión")
                    if (validarMensaje(primera) != "HELLO") {
                        // No se pudo descifrar el saludo: la clave de la app no es la del ESP32
                        cerrarSocket()
                        withContext(Dispatchers.Main) { onEstado(EstadoConexion.ClaveRechazada) }
                        return@launch
                    }
                    s.soTimeout = 0 // ya autenticado: el ESP32 solo envía cuando cambia el estado
                    espera = ESPERA_MIN_MS
                    intento = 0
                    withContext(Dispatchers.Main) {
                        onEstado(EstadoConexion.Conectado(ip, System.currentTimeMillis()))
                    }

                    while (isActive) {
                        val linea = reader.readLine() ?: break
                        if (linea.isBlank()) continue
                        val comando = validarMensaje(linea)
                        if (comando == null) {
                            withContext(Dispatchers.Main) {
                                onAviso("Mensaje rechazado: alterado, repetido o de otra sesión")
                            }
                            continue
                        }
                        withContext(Dispatchers.Main) { onMensaje(comando) }
                    }
                    motivo = "El ESP32 cerró la conexión"
                } catch (_: SocketTimeoutException) {
                    motivo = "El ESP32 no respondió a tiempo"
                } catch (e: Exception) {
                    motivo = if (e is java.net.ConnectException || e is java.net.NoRouteToHostException) {
                        "ESP32 apagado o fuera de la red"
                    } else {
                        "Conexión perdida"
                    }
                } finally {
                    cerrarSocket()
                }

                if (!isActive) break
                // Espera creciente con cuenta regresiva visible; "Reintentar ahora" la interrumpe
                val proximoIntento = intento + 1
                var restantes = (espera / 1000).toInt()
                while (restantes > 0 && isActive) {
                    withContext(Dispatchers.Main) {
                        onEstado(EstadoConexion.Reintentando(proximoIntento, restantes, motivo))
                    }
                    val interrumpido = withTimeoutOrNull(1000) { senalReintento.receive() } != null
                    if (interrumpido) break
                    restantes--
                }
                espera = (espera * 2).coerceAtMost(ESPERA_MAX_MS)
            }
        }
    }

    /** Salta la cuenta regresiva y reintenta de inmediato. */
    fun reintentarAhora() {
        senalReintento.trySend(Unit)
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

    companion object {
        private const val ESPERA_MIN_MS = 2_000L
        private const val ESPERA_MAX_MS = 30_000L

        /**
         * Prueba una clave contra el ESP32 antes de guardarla (rotación segura de la clave):
         * se conecta, espera el HELLO cifrado y desconecta. No altera la conexión activa.
         */
        suspend fun probarClave(ip: String, clave: String, puerto: Int = 8888): ResultadoPruebaClave =
            withContext(Dispatchers.IO) {
                try {
                    Socket().use { s ->
                        s.connect(InetSocketAddress(ip.trim(), puerto), 3000)
                        s.soTimeout = 5000
                        val linea = BufferedReader(InputStreamReader(s.getInputStream())).readLine()
                            ?: return@withContext ResultadoPruebaClave.SIN_CONEXION
                        val texto = SecureChannel(clave).descifrar(linea)
                            ?: return@withContext ResultadoPruebaClave.CLAVE_INCORRECTA
                        val partes = texto.split("|", limit = 3)
                        if (partes.size == 3 && partes[2] == "HELLO") ResultadoPruebaClave.OK
                        else ResultadoPruebaClave.CLAVE_INCORRECTA
                    }
                } catch (_: Exception) {
                    ResultadoPruebaClave.SIN_CONEXION
                }
            }
    }
}
