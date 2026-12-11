package com.Inacap.fireguardiot.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.Inacap.fireguardiot.security.ConfigSegura

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminScreen(
    onNavigateToIncendios: () -> Unit,
    onNavigateToEstadisticas: () -> Unit,
    onNavigateToUsuarios: () -> Unit,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    var nuevaClave by remember { mutableStateOf("") }
    var mensajeClave by remember { mutableStateOf("") }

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

            Button(onClick = onNavigateToUsuarios, modifier = Modifier.fillMaxWidth()) {
                Text("Gestión de Usuarios y Desbloqueos")
            }
            Button(onClick = onNavigateToIncendios, modifier = Modifier.fillMaxWidth()) {
                Text("Historial de Eventos e Incendios Prevenidos")
            }
            Button(onClick = onNavigateToEstadisticas, modifier = Modifier.fillMaxWidth()) {
                Text("Estadísticas y Reportes de Temperatura")
            }

            // Clave compartida con el ESP32 (cifrado AES-256-GCM en tránsito)
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Clave de cifrado del dispositivo", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Debe ser igual a CLAVE_DISPOSITIVO en el código del ESP32. Se guarda cifrada con el Android Keystore.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = nuevaClave,
                        onValueChange = { nuevaClave = it; mensajeClave = "" },
                        label = { Text("Nueva clave (mín. 12 caracteres)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            if (nuevaClave.length < 12) {
                                mensajeClave = "La clave debe tener al menos 12 caracteres."
                            } else {
                                ConfigSegura.guardarClaveDispositivo(context, nuevaClave)
                                nuevaClave = ""
                                mensajeClave = "Clave guardada. Recuerda cargar la misma en el ESP32."
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Guardar clave") }
                    if (mensajeClave.isNotEmpty()) {
                        Text(mensajeClave, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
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
}
