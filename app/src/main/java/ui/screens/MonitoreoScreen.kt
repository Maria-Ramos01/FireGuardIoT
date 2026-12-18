package com.Inacap.fireguardiot.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.Inacap.fireguardiot.data.FireGuardDbHelper
import com.Inacap.fireguardiot.network.Esp32Client
import com.Inacap.fireguardiot.network.EstadoConexion
import com.Inacap.fireguardiot.network.WifiSyncManager
import com.Inacap.fireguardiot.security.ConfigSegura
import com.Inacap.fireguardiot.utils.NotificationHelper
import com.Inacap.fireguardiot.utils.Validaciones
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonitoreoScreen(
    usuarioActual: String,
    onNavigateToContactos: () -> Unit,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dbHelper = remember { FireGuardDbHelper(context) }
    val claveDispositivo = remember { ConfigSegura.obtenerClaveDispositivo(context) }
    val syncManager = remember { WifiSyncManager(claveDispositivo) }
    val esp32 = remember { Esp32Client() }

    var fuegoDetectado by remember { mutableStateOf(false) }
    var alarmaSilenciada by remember { mutableStateOf(false) }
    var temperaturaActual by remember { mutableStateOf(24.0) }
    var umbralAlerta by remember { mutableStateOf(60f) }
    var ipOtroDispositivo by remember { mutableStateOf("192.168.1.100") }
    var estadoRed by remember { mutableStateOf("Escuchando en puerto 8888 (Operador: $usuarioActual)") }
    var notificacionesActivas by remember { mutableStateOf(true) }
    var resultadoPrueba by remember { mutableStateOf("") }
    var ipEsp32 by remember { mutableStateOf("192.168.1.50") }
    var estadoConexion by remember { mutableStateOf<EstadoConexion>(EstadoConexion.Desconectado) }
    var estadoEsp32 by remember { mutableStateOf("") }          // último evento recibido del ESP32
    var mensajesRechazados by remember { mutableStateOf(0) }
    var pendientes by remember { mutableStateOf(dbHelper.obtenerPendientes().size) }
    var reintentando by remember { mutableStateOf(false) }
    var segundosParaSync by remember { mutableStateOf(INTERVALO_SYNC_S) }
    var ultimoIntentoSync by remember { mutableStateOf("") }

    // El cliente está activo (conectado o intentando) salvo que esté detenido o con la clave rechazada
    val esp32Activo = estadoConexion !is EstadoConexion.Desconectado && estadoConexion !is EstadoConexion.ClaveRechazada
    val canalSeguro = estadoConexion is EstadoConexion.Conectado
    val errorIpEsp32 = Validaciones.ip(ipEsp32)
    val errorIpOtro = Validaciones.ip(ipOtroDispositivo)
    fun hora(): String = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())


    // Reenvía en orden los mensajes guardados mientras no había conexión con el 2do dispositivo
    suspend fun reintentarPendientes() {
        if (reintentando) return
        reintentando = true
        val lista = dbHelper.obtenerPendientes()
        var enviados = 0
        // Si el operador corrigió la IP del 2do dispositivo, la cola se reenvía a la IP nueva
        val ipActual = ipOtroDispositivo.trim().takeIf { Validaciones.ip(it) == null }
        try {
            for (p in lista) {
                if (!syncManager.enviar(ipActual ?: p.ipDestino, 8888, p.mensaje)) break // sigue sin red
                dbHelper.eliminarPendiente(p.id)
                enviados++
            }
        } finally {
            pendientes = dbHelper.obtenerPendientes().size
            reintentando = false
            segundosParaSync = INTERVALO_SYNC_S
            ultimoIntentoSync = when {
                lista.isEmpty() -> ultimoIntentoSync
                enviados == lista.size -> "${hora()}: ${lista.size} mensaje(s) sincronizado(s)"
                else -> "${hora()}: enviados $enviados de ${lista.size}; el 2do dispositivo no responde"
            }
        }
    }

    // Envía al 2do dispositivo; si falla, lo deja en la cola local (almacenamiento temporal)
    fun sincronizar(mensaje: String) {
        scope.launch {
            val destino = ipOtroDispositivo.trim()
            if (Validaciones.ip(destino) != null) {
                // IP mal escrita: no se intenta enviar, pero la alerta no se pierde
                dbHelper.guardarPendiente(destino, mensaje)
                pendientes = dbHelper.obtenerPendientes().size
                estadoRed = "IP del 2do dispositivo inválida: alerta guardada en cola hasta corregirla"
            } else if (syncManager.enviar(destino, 8888, mensaje)) {
                estadoRed = "Sincronizado (cifrado) con $destino"
                reintentarPendientes()
            } else {
                dbHelper.guardarPendiente(destino, mensaje)
                pendientes = dbHelper.obtenerPendientes().size
                estadoRed = "Sin conexión con $destino: guardado para reenviar"
            }
        }
    }

    fun registrarYNotificarFuego(detalle: String, origen: String) {
        dbHelper.registrarAlerta(
            temperatura = temperaturaActual,
            detalle = detalle,
            usuarioOrigen = origen,
            esPrueba = false
        )
        if (notificacionesActivas) {
            NotificationHelper.mostrarNotificacion(
                context = context,
                titulo = "¡ALERTA DE FUEGO DETECTADA!",
                mensaje = detalle
            )
        }
    }

    // Procesa los mensajes (ya descifrados y validados) que llegan desde el ESP32
    fun procesarMensajeEsp32(mensaje: String) {
        when {
            mensaje == "FIRE_ALERT" -> {
                if (!fuegoDetectado) {
                    fuegoDetectado = true
                    alarmaSilenciada = false
                    estadoEsp32 = "¡Llama detectada por el ESP32!"
                    registrarYNotificarFuego("Llama detectada por sensor ESP32 (Wi-Fi cifrado)", "ESP32")
                    sincronizar("FUEGO:$temperaturaActual|ESP32")
                }
            }
            mensaje == "SAFE" -> {
                if (fuegoDetectado) sincronizar("NORMAL")
                fuegoDetectado = false
                alarmaSilenciada = false
                estadoEsp32 = "Área segura (sin llama)"
            }
            mensaje == "TEST_ALARM" -> {
                resultadoPrueba = "El ESP32 confirmó la prueba: el buzzer sonó 0,5 s."
            }
            // Evento guardado por el ESP32 mientras ningún celular estaba conectado
            // Formato: LOG:<FIRE_ALERT|SAFE>:<segundos transcurridos>
            mensaje.startsWith("LOG:") -> {
                val partes = mensaje.split(":")
                val evento = partes.getOrNull(1)
                val hace = partes.getOrNull(2)?.toLongOrNull() ?: 0
                if (evento == "FIRE_ALERT") {
                    dbHelper.registrarAlerta(
                        temperatura = temperaturaActual,
                        detalle = "Llama detectada por ESP32 sin conexión (hace $hace s), sincronizada al reconectar",
                        usuarioOrigen = "ESP32",
                        esPrueba = false
                    )
                    estadoEsp32 = "Se recuperaron eventos guardados en el ESP32"
                }
            }
        }
    }

    fun conectarEsp32() {
        mensajesRechazados = 0
        esp32.conectar(
            ip = ipEsp32.trim(),
            claveCompartida = claveDispositivo,
            puerto = 8888,
            onEstado = { estadoConexion = it },
            onMensaje = { procesarMensajeEsp32(it) },
            onAviso = { mensajesRechazados += 1 }
        )
    }

    // Solicitar permiso de notificaciones en Android 13+
    val permisoNotificacionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { }
    )

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permisoNotificacionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // Reintento periódico de la cola cada 30 s, solo si hay pendientes (ahorra batería);
    // la cuenta regresiva se muestra en la tarjeta de conectividad
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            if (pendientes > 0 && !reintentando) {
                segundosParaSync -= 1
                if (segundosParaSync <= 0) reintentarPendientes()
            } else if (pendientes == 0) {
                segundosParaSync = INTERVALO_SYNC_S
            }
        }
    }

    // Escuchar alertas cifradas desde otro dispositivo Android
    DisposableEffect(Unit) {
        syncManager.iniciarServidor(
            puerto = 8888,
            onRechazado = { estadoRed = "Mensaje rechazado: no autenticado o repetido" }
        ) { mensajeRecibido ->
            if (mensajeRecibido.startsWith("FUEGO:")) {
                val partes = mensajeRecibido.removePrefix("FUEGO:").split("|")
                val tempRecibida = partes.getOrNull(0)?.toDoubleOrNull() ?: 85.0
                val remitente = partes.getOrNull(1) ?: "Nodo Remoto"

                fuegoDetectado = true
                alarmaSilenciada = false
                temperaturaActual = tempRecibida
                estadoRed = "Alerta recibida desde $remitente ($tempRecibida °C)"
                registrarYNotificarFuego("Alerta remota recibida desde $remitente por Wi-Fi cifrado", remitente)
            } else if (mensajeRecibido == "SILENCIAR") {
                alarmaSilenciada = true
                estadoRed = "Alarma silenciada remotamente"
            } else if (mensajeRecibido == "NORMAL") {
                fuegoDetectado = false
                alarmaSilenciada = false
                temperaturaActual = 24.0
                estadoRed = "Sistema restablecido remotamente"
            }
        }
        onDispose {
            syncManager.detenerServidor()
            esp32.desconectar()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Monitoreo IoT ($usuarioActual)") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Tarjeta Celeste: Estado de Conexión
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = Color(0xFFD6EAF8),
                    contentColor = Color(0xFF0D47A1)
                )
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Conectividad Wi-Fi local (TCP + AES-256-GCM)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF0D47A1)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(text = estadoRed, style = MaterialTheme.typography.bodySmall, color = Color(0xFF15293E))
                    Spacer(modifier = Modifier.height(6.dp))
                    when {
                        reintentando -> {
                            Text("Sincronizando cola con el 2do dispositivo…", style = MaterialTheme.typography.bodySmall, color = Color(0xFF8A4B00))
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                        }
                        pendientes > 0 -> {
                            Text(
                                text = "Pendientes de sincronizar: $pendientes · próximo reintento en $segundosParaSync s",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF8A4B00)
                            )
                            TextButton(
                                onClick = { scope.launch { reintentarPendientes() } },
                                contentPadding = PaddingValues(0.dp)
                            ) { Text("Sincronizar ahora") }
                        }
                        else -> Text("Cola de sincronización vacía", style = MaterialTheme.typography.bodySmall, color = Color(0xFF1B5E20))
                    }
                    if (ultimoIntentoSync.isNotEmpty()) {
                        Text("Último intento: $ultimoIntentoSync", style = MaterialTheme.typography.bodySmall, color = Color(0xFF15293E))
                    }
                }
            }

            // Conexión con el ESP32 (sensor de llama + buzzer)
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(text = "Nodo ESP32", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = ipEsp32,
                        onValueChange = { nuevo -> ipEsp32 = nuevo.filter { it.isDigit() || it == '.' }.take(15) },
                        label = { Text("IP del ESP32 (ver monitor serial)") },
                        isError = errorIpEsp32 != null,
                        supportingText = { Text(errorIpEsp32 ?: "Puerto 8888 · red local") },
                        singleLine = true,
                        enabled = !esp32Activo,
                        modifier = Modifier.fillMaxWidth()
                    )
                    EstadoConexionVista(
                        estado = estadoConexion,
                        onReintentarAhora = { esp32.reintentarAhora() }
                    )
                    Button(
                        onClick = {
                            if (esp32Activo) {
                                esp32.desconectar()
                                estadoConexion = EstadoConexion.Desconectado
                            } else {
                                conectarEsp32()
                            }
                        },
                        enabled = esp32Activo || errorIpEsp32 == null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            when {
                                esp32Activo -> "Desconectar ESP32"
                                estadoConexion is EstadoConexion.ClaveRechazada -> "Volver a intentar"
                                else -> "Conectar ESP32"
                            }
                        )
                    }
                    if (estadoEsp32.isNotEmpty()) {
                        Text(text = "Último evento: $estadoEsp32", style = MaterialTheme.typography.bodySmall)
                    }
                    if (mensajesRechazados > 0) {
                        Text(
                            text = "Mensajes rechazados (alterados, repetidos o de otra sesión): $mensajesRechazados",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            // Tarjeta Verde/Roja: Estado del Sensor
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = if (fuegoDetectado && !alarmaSilenciada) Color(0xFFFFCDD2) else Color(0xFFC8E6C9),
                    contentColor = if (fuegoDetectado) Color(0xFF7F0000) else Color(0xFF1B5E20)
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (fuegoDetectado) {
                            Icon(Icons.Filled.Warning, contentDescription = "Alerta", tint = Color(0xFFB71C1C))
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(
                            text = if (fuegoDetectado) {
                                if (alarmaSilenciada) "FUEGO DETECTADO (Alarma Silenciada)" else "¡ALERTA DE FUEGO ACTIVADA!"
                            } else "Estado del Área: Seguro",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (fuegoDetectado) Color(0xFFB71C1C) else Color(0xFF1B5E20)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Temperatura (simulada): $temperaturaActual °C (Umbral: ${umbralAlerta.toInt()} °C)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (fuegoDetectado) Color(0xFF4A0000) else Color(0xFF103814)
                    )
                }
            }

            // Simular Detector de Fuego (útil para demostrar sin hardware)
            Button(
                onClick = {
                    fuegoDetectado = !fuegoDetectado
                    if (fuegoDetectado) {
                        alarmaSilenciada = false
                        temperaturaActual = 84.5
                        registrarYNotificarFuego(
                            "Operador $usuarioActual activó alerta simulada: $temperaturaActual °C",
                            usuarioActual
                        )
                        sincronizar("FUEGO:$temperaturaActual|$usuarioActual")
                    } else {
                        temperaturaActual = 24.0
                        sincronizar("NORMAL")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (fuegoDetectado) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
                )
            ) {
                Text(if (fuegoDetectado) "Restablecer Sensor" else "Simular Detector de Fuego")
            }

            // Silenciar / Reactivar alarma (actuador: buzzer del ESP32)
            Button(
                onClick = {
                    alarmaSilenciada = !alarmaSilenciada
                    if (alarmaSilenciada) sincronizar("SILENCIAR")
                    if (canalSeguro) {
                        // SILENCIAR apaga el buzzer; RESET lo vuelve a habilitar
                        esp32.enviar(if (alarmaSilenciada) "SILENCIAR" else "RESET") { ok ->
                            if (!ok) estadoEsp32 = "No se pudo enviar el comando al ESP32 (sin canal seguro)"
                        }
                    }
                },
                enabled = fuegoDetectado,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFA726))
            ) {
                Text(
                    text = if (alarmaSilenciada) "Reactivar Alarma Sonora" else "Silenciar Alarma",
                    color = if (fuegoDetectado) Color.Black else Color.Unspecified
                )
            }

            // Prueba de Alarma (guarda en SQLite y hace sonar el buzzer del ESP32)
            OutlinedButton(
                onClick = {
                    dbHelper.registrarAlerta(
                        temperatura = temperaturaActual,
                        detalle = "Prueba manual de alarma (Wi-Fi)",
                        usuarioOrigen = usuarioActual,
                        esPrueba = true
                    )
                    if (notificacionesActivas) {
                        NotificationHelper.mostrarNotificacion(
                            context = context,
                            titulo = "Prueba de Alarma FireGuard",
                            mensaje = "Prueba ejecutada por $usuarioActual ($temperaturaActual °C).",
                            idNotificacion = 1002
                        )
                    }
                    resultadoPrueba = "Prueba ejecutada y registrada en historial por $usuarioActual."
                    if (canalSeguro) {
                        esp32.enviar("PRUEBA") { ok ->
                            if (!ok) resultadoPrueba = "Prueba registrada, pero el ESP32 no respondió."
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Prueba de Alarma")
            }
            if (resultadoPrueba.isNotEmpty()) {
                Text(
                    text = resultadoPrueba,
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            // Slider de Umbral de Temperatura
            Text("Umbral de Activación Térmica: ${umbralAlerta.toInt()} °C")
            Slider(
                value = umbralAlerta,
                onValueChange = { umbralAlerta = it },
                valueRange = 40f..100f
            )

            // Campo IP para sincronizar con el 2do dispositivo Android
            OutlinedTextField(
                value = ipOtroDispositivo,
                onValueChange = { nuevo -> ipOtroDispositivo = nuevo.filter { it.isDigit() || it == '.' }.take(15) },
                label = { Text("IP del 2do Dispositivo Android") },
                isError = errorIpOtro != null,
                supportingText = { Text(errorIpOtro ?: "Las alertas se sincronizan cifradas con este dispositivo") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            // Switch Notificaciones
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Notificaciones de Emergencia")
                Switch(
                    checked = notificacionesActivas,
                    onCheckedChange = {
                        notificacionesActivas = it
                        if (it && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            permisoNotificacionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                )
            }

            OutlinedButton(
                onClick = onNavigateToContactos,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Contactos de Emergencia")
            }

            OutlinedButton(
                onClick = onLogout,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Text("Cerrar Sesión")
            }
        }
    }
}

private const val INTERVALO_SYNC_S = 30

/** Indicador del estado de la conexión con el ESP32: punto de color, texto detallado y acción. */
@Composable
private fun EstadoConexionVista(estado: EstadoConexion, onReintentarAhora: () -> Unit) {
    val formato = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    val (color, texto) = when (estado) {
        is EstadoConexion.Desconectado -> Color(0xFF757575) to "Sin conectar"
        is EstadoConexion.Conectando -> Color(0xFFF9A825) to
            "Conectando a ${estado.ip}…" + if (estado.intento > 1) " (intento ${estado.intento})" else ""
        is EstadoConexion.Conectado -> Color(0xFF2E7D32) to
            "Conectado a ${estado.ip} · canal cifrado AES-256-GCM · desde ${formato.format(Date(estado.desdeMs))}"
        is EstadoConexion.Reintentando -> Color(0xFFEF6C00) to
            "${estado.motivo}. Intento ${estado.intento} en ${estado.segundosRestantes} s"
        is EstadoConexion.ClaveRechazada -> Color(0xFFC62828) to
            "La clave de cifrado no coincide con la del ESP32. Pide al administrador que la revise."
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(10.dp).background(color, CircleShape))
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = texto, style = MaterialTheme.typography.bodySmall, color = color, fontWeight = FontWeight.Medium)
        }
        if (estado is EstadoConexion.Conectando) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        if (estado is EstadoConexion.Reintentando) {
            TextButton(onClick = onReintentarAhora, contentPadding = PaddingValues(0.dp)) {
                Text("Reintentar ahora")
            }
        }
    }
}
