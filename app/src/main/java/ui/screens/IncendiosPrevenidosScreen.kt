package com.Inacap.fireguardiot.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.Inacap.fireguardiot.data.FireGuardDbHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IncendiosPrevenidosScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val dbHelper = remember { FireGuardDbHelper(context) }
    val alertas = remember { dbHelper.obtenerAlertas() }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Historial de Eventos (SQLite)") }) }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).padding(16.dp)) {
            Text(
                text = "Registro completo de alertas y pruebas:",
                style = MaterialTheme.typography.titleSmall
            )
            Spacer(modifier = Modifier.height(12.dp))
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(alertas) { alerta ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = if (alerta.esPrueba) Color(0xFFFFF8E1) else Color(0xFFFFEBEE),
                            contentColor = Color(0xFF1C1B1F)
                        )
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = if (alerta.esPrueba) "[PRUEBA DE ALARMA]" else "[ALERTA DE FUEGO]",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (alerta.esPrueba) Color(0xFFE65100) else Color(0xFFB71C1C)
                            )
                            Text(
                                text = alerta.detalle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF1C1B1F)
                            )
                            Text(
                                text = "Usuario: ${alerta.usuarioOrigen}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF0D47A1)
                            )
                            Text(
                                text = "Fecha y hora: ${alerta.fechaHora}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF333333)
                            )
                            Text(
                                text = "Temperatura registrada: ${alerta.temperatura} °C",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF333333)
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Button(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
                Text("Volver al Panel Admin")
            }
        }
    }
}