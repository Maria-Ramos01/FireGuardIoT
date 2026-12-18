package com.Inacap.fireguardiot.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.Inacap.fireguardiot.data.FireGuardDbHelper
import com.Inacap.fireguardiot.data.ResultadoLogin
import com.Inacap.fireguardiot.network.Esp32Client
import com.Inacap.fireguardiot.network.ResultadoPruebaClave
import com.Inacap.fireguardiot.security.ConfigSegura
import com.Inacap.fireguardiot.utils.Validaciones
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminScreen(
    usuarioActual: String,
    onNavigateToIncendios: () -> Unit,
    onNavigateToEstadisticas: () -> Unit,
    onNavigateToUsuarios: () -> Unit,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dbHelper = remember { FireGuardDbHelper(context) }

    var infoClave by remember { mutableStateOf(ConfigSegura.info(context)) }
    var ipEsp32 by remember { mutableStateOf("192.168.1.50") }
    var nuevaClave by remember { mutableStateOf("") }
    var confirmarClave by remember { mutableStateOf("") }
    var passwordAdmin by remember { mutableStateOf("") }
    var probando by remember { mutableStateOf(false) }
    var mensajeClave by remember { mutableStateOf("") }
    var mensajeEsError by remember { mutableStateOf(false) }
    var ofrecerGuardarSinProbar by remember { mutableStateOf(false) }
    var confirmarRestaurar by remember { mutableStateOf(false) }

    val errorIp = Validaciones.ip(ipEsp32)
    val errorClave = if (nuevaClave.isEmpty()) null else Validaciones.claveDispositivo(nuevaClave, ConfigSegura.CLAVE_POR_DEFECTO)
    val errorConfirmar = if (confirmarClave.isNotEmpty() && confirmarClave != nuevaClave) "Las claves no coinciden." else null
    val formularioValido = errorIp == null &&
        Validaciones.claveDispositivo(nuevaClave, ConfigSegura.CLAVE_POR_DEFECTO) == null &&
        confirmarClave == nuevaClave && passwordAdmin.isNotEmpty() && !probando

    fun informar(texto: String, error: Boolean) {
        mensajeClave = texto
        mensajeEsError = error
    }

    fun guardarNuevaClave() {
        ConfigSegura.guardarClaveDispositivo(context, nuevaClave)
        infoClave = ConfigSegura.info(context)
        nuevaClave = ""; confirmarClave = ""; passwordAdmin = ""
        ofrecerGuardarSinProbar = false
        informar("Clave actualizada a la versión ${infoClave.version} (huella ${infoClave.huella}). Los operadores la usan al volver a entrar al monitoreo.", false)
    }

    // Rotación segura: 1) reautenticar al admin, 2) probar la clave contra el ESP32, 3) guardar
    fun probarYGuardar() {
        when (val r = dbHelper.validarLogin(usuarioActual, passwordAdmin)) {
            is ResultadoLogin.Exito -> Unit
            is ResultadoLogin.Bloqueado -> { informar(r.mensaje, true); passwordAdmin = ""; return }
            is ResultadoLogin.Incorrecto -> { informar("Contraseña de administrador incorrecta.", true); passwordAdmin = ""; return }
        }
        probando = true
        informar("Probando la clave nueva con el ESP32 ($ipEsp32)…", false)
        scope.launch {
            val resultado = Esp32Client.probarClave(ipEsp32.trim(), nuevaClave)
            probando = false
            when (resultado) {
                ResultadoPruebaClave.OK -> guardarNuevaClave()
                ResultadoPruebaClave.CLAVE_INCORRECTA -> informar(
                    "El ESP32 respondió, pero no tiene esta clave. Primero cárgala en CLAVE_DISPOSITIVO del sketch y súbelo al ESP32; después vuelve a probar.",
                    true
                )
                ResultadoPruebaClave.SIN_CONEXION -> {
                    ofrecerGuardarSinProbar = true
                    informar("No se pudo contactar al ESP32 en $ipEsp32. Revisa la IP o guarda sin probar (no recomendado).", true)
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Panel de Administración - Admin") },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.errorContainer)
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Gestión Global del Sistema OT", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Supervisión de sensores, usuarios, registros históricos y métricas de seguridad.")
                }
            }

            if (infoClave.esDeFabrica) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3E0), contentColor = Color(0xFF8A4B00))
                ) {
                    Text(
                        "Se está usando la clave de cifrado de fábrica. Cámbiala por una propia antes de instalar el sistema.",
                        modifier = Modifier.padding(14.dp),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Button(onClick = onNavigateToUsuarios, modifier = Modifier.fillMaxWidth()) {
                Text("Gestión de Usuarios y Desbloqueos")
            }
            Button(onClick = onNavigateToIncendios, modifier = Modifier.fillMaxWidth()) {
                Text("Historial de Eventos e Incendios Prevenidos")
            }
            Button(onClick = onNavigateToEstadisticas, modifier = Modifier.fillMaxWidth()) {
                Text("Estadísticas y Reportes de Temperatura")
            }

            // Gestión de la clave compartida con el ESP32 (cifrado AES-256-GCM en tránsito)
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Clave de cifrado del dispositivo", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Versión ${infoClave.version} · cambiada: ${infoClave.fecha} · huella ${infoClave.huella}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        "Para cambiarla: 1) pon la clave nueva en CLAVE_DISPOSITIVO del sketch y súbelo al ESP32; " +
                            "2) escríbela aquí y toca \"Probar y guardar\". La app solo la guarda si el ESP32 la acepta.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = ipEsp32,
                        onValueChange = { nuevo -> ipEsp32 = nuevo.filter { it.isDigit() || it == '.' }.take(15); ofrecerGuardarSinProbar = false },
                        label = { Text("IP del ESP32") },
                        isError = errorIp != null,
                        supportingText = { errorIp?.let { Text(it) } },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = nuevaClave,
                        onValueChange = { nuevaClave = it.take(64); ofrecerGuardarSinProbar = false },
                        label = { Text("Nueva clave") },
                        isError = errorClave != null,
                        supportingText = { Text(errorClave ?: "12 a 64 caracteres, con mayúsculas, minúsculas y números") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmarClave,
                        onValueChange = { confirmarClave = it.take(64) },
                        label = { Text("Confirmar nueva clave") },
                        isError = errorConfirmar != null,
                        supportingText = { errorConfirmar?.let { Text(it) } },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = passwordAdmin,
                        onValueChange = { passwordAdmin = it.take(64) },
                        label = { Text("Tu contraseña de administrador") },
                        supportingText = { Text("Se pide de nuevo para confirmar el cambio") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(onClick = { probarYGuardar() }, enabled = formularioValido, modifier = Modifier.fillMaxWidth()) {
                        Text(if (probando) "Probando con el ESP32…" else "Probar y guardar")
                    }
                    if (probando) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    if (ofrecerGuardarSinProbar) {
                        OutlinedButton(
                            onClick = { guardarNuevaClave() },
                            enabled = Validaciones.claveDispositivo(nuevaClave, ConfigSegura.CLAVE_POR_DEFECTO) == null && confirmarClave == nuevaClave,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Guardar sin probar") }
                    }
                    if (mensajeClave.isNotEmpty()) {
                        Text(
                            mensajeClave,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (mensajeEsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        )
                    }
                    if (infoClave.hayAnterior) {
                        TextButton(onClick = { confirmarRestaurar = true }) { Text("Restaurar la clave anterior") }
                    }
                }
            }

            OutlinedButton(
                onClick = onLogout,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Text("Cerrar Sesión Admin")
            }
        }
    }

    if (confirmarRestaurar) {
        AlertDialog(
            onDismissRequest = { confirmarRestaurar = false },
            title = { Text("Restaurar clave anterior") },
            text = { Text("La app volverá a usar la clave anterior. Úsalo solo si el ESP32 todavía tiene esa clave.") },
            confirmButton = {
                TextButton(onClick = {
                    if (ConfigSegura.restaurarClaveAnterior(context)) {
                        infoClave = ConfigSegura.info(context)
                        informar("Se restauró la clave anterior (huella ${infoClave.huella}).", false)
                    }
                    confirmarRestaurar = false
                }) { Text("Restaurar") }
            },
            dismissButton = { TextButton(onClick = { confirmarRestaurar = false }) { Text("Cancelar") } }
        )
    }
}
