package com.Inacap.fireguardiot.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivadorScreen(onBack: () -> Unit) {
    var sistemaArmado by remember { mutableStateOf(true) }
    var sensibilidadLlamas by remember { mutableStateOf(50f) }
    var estadoRociadores by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Panel de Control y Actuadores") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Switch para armar/desarmar sistema OT
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Armar Sistema de Seguridad OT")
                Switch(
                    checked = sistemaArmado,
                    onCheckedChange = { sistemaArmado = it }
                )
            }

            // Slider para ajustar sensibilidad del detector de fuego
            Column {
                Text("Sensibilidad del Sensor Infrarrojo: ${sensibilidadLlamas.toInt()}%")
                Slider(
                    value = sensibilidadLlamas,
                    onValueChange = { sensibilidadLlamas = it },
                    valueRange = 0f..100f,
                    enabled = sistemaArmado
                )
            }

            // Switch para activar rociadores simulados
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Rociadores de Agua Automáticos")
                Switch(
                    checked = estadoRociadores,
                    onCheckedChange = { estadoRociadores = it },
                    enabled = sistemaArmado
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Button(
                onClick = onBack,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Volver a Monitoreo")
            }
        }
    }
}