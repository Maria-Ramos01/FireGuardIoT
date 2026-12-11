package com.Inacap.fireguardiot.network

import com.Inacap.fireguardiot.security.SecureChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import kotlin.math.abs

/**
 * Sincronización entre dispositivos Android por TCP (puerto 8888), cifrada con AES-256-GCM.
 *
 * Texto en claro de cada mensaje:  <timestamp ms>|<nonce>|<mensaje>
 * El receptor rechaza mensajes con más de 2 minutos de diferencia o con un nonce ya visto
 * (protección contra repetición). Los mensajes que no se pueden enviar quedan en la cola
 * de pendientes (SQLite) y se reintentan cuando vuelve la conexión.
 */
class WifiSyncManager(claveCompartida: String) {
    private val canal = SecureChannel(claveCompartida)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    @Volatile private var escuchando = false
    private val noncesVistos = LinkedHashSet<String>()

    fun iniciarServidor(
        puerto: Int = 8888,
        onRechazado: () -> Unit = {},
        onMensajeRecibido: (String) -> Unit
    ) {
        if (escuchando) return
        escuchando = true
        scope.launch {
            try {
                serverSocket = ServerSocket(puerto)
                while (escuchando) {
                    val cliente = serverSocket?.accept() ?: break
                    cliente.use {
                        it.soTimeout = 5000
                        val linea = BufferedReader(InputStreamReader(it.getInputStream())).readLine()
                        val mensaje = linea?.let { l -> validar(l) }
                        withContext(Dispatchers.Main) {
                            if (mensaje != null) onMensajeRecibido(mensaje) else onRechazado()
                        }
                    }
                }
            } catch (_: Exception) {
                escuchando = false
            }
        }
    }

    private fun validar(linea: String): String? {
        val texto = canal.descifrar(linea) ?: return null
        val partes = texto.split("|", limit = 3)
        if (partes.size != 3) return null
        val timestamp = partes[0].toLongOrNull() ?: return null
        val nonce = partes[1]
        if (abs(System.currentTimeMillis() - timestamp) > VENTANA_MS) return null
        synchronized(noncesVistos) {
            if (!noncesVistos.add(nonce)) return null // repetido
            if (noncesVistos.size > 500) noncesVistos.remove(noncesVistos.first())
        }
        return partes[2]
    }

    /** Envía un mensaje cifrado y espera el resultado (true = entregado). */
    suspend fun enviar(ipDestino: String, puerto: Int = 8888, mensaje: String): Boolean =
        withContext(Dispatchers.IO) {
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(ipDestino.trim(), puerto), 3000)
                    val texto = "${System.currentTimeMillis()}|${UUID.randomUUID()}|$mensaje"
                    val writer = PrintWriter(socket.getOutputStream(), true)
                    writer.println(canal.cifrar(texto))
                    !writer.checkError()
                }
            } catch (_: Exception) {
                false
            }
        }

    fun detenerServidor() {
        escuchando = false
        try { serverSocket?.close() } catch (_: Exception) { }
    }

    companion object {
        private const val VENTANA_MS = 2 * 60 * 1000L
    }
}
