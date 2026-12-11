package com.Inacap.fireguardiot.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.Inacap.fireguardiot.data.FireGuardDbHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EstadisticasScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val dbHelper = remember { FireGuardDbHelper(context) }
    val alertas = remember { dbHelper.obtenerAlertas() }

    val alertasReales = alertas.filter { !it.esPrueba }
    val pruebas = alertas.filter { it.esPrueba }
    val tempMaxima = alertasReales.maxOfOrNull { it.temperatura } ?: 0.0
    val tempPromedio = if (alertasReales.isNotEmpty()) alertasReales.map { it.temperatura }.average() else 0.0

    Scaffold(
        topBar = { TopAppBar(title = { Text("Estadísticas y Reportes OT") }) }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Resumen Consolidado desde SQLite", style = MaterialTheme.typography.titleMedium)
                    Text("• Alertas de fuego / incendios prevenidos: ${alertasReales.size}")
                    Text("• Pruebas de alarma registradas: ${pruebas.size}")
                    Text("• Temperatura máxima en alertas: ${"%.1f".format(tempMaxima)} °C")
                    Text("• Promedio de temperatura en alertas: ${"%.1f".format(tempPromedio)} °C")
                    Text("• Seguridad: PBKDF2-HMAC-SHA256, AES-256-GCM en tránsito y en reposo, trazabilidad por usuario")
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
                Text("Volver al Panel Admin")
            }
        }
    }
}