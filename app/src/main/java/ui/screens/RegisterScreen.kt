package com.Inacap.fireguardiot.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.Inacap.fireguardiot.data.FireGuardDbHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RegisterScreen(onRegisterSuccess: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val dbHelper = remember { FireGuardDbHelper(context) }

    var usuario by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmar by remember { mutableStateOf("") }
    var preguntaSeleccionada by remember { mutableStateOf(FireGuardDbHelper.PREGUNTAS_SECRETAS.first()) }
    var respuesta by remember { mutableStateOf("") }
    var mensaje by remember { mutableStateOf("") }
    var esExito by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Registro de Operador") },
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
                .padding(24.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = "Crear Cuenta de Operador", style = MaterialTheme.typography.headlineSmall)

            OutlinedTextField(
                value = usuario,
                onValueChange = { usuario = it; mensaje = "" },
                label = { Text("Nombre de Usuario") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it; mensaje = "" },
                label = { Text("Contraseña") },
                supportingText = { Text("Mínimo 8 caracteres, con letras y números") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = confirmar,
                onValueChange = { confirmar = it; mensaje = "" },
                label = { Text("Confirmar Contraseña") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                "Pregunta secreta (para recuperar tu contraseña):",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.fillMaxWidth()
            )
            FireGuardDbHelper.PREGUNTAS_SECRETAS.forEach { pregunta ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectable(
                            selected = preguntaSeleccionada == pregunta,
                            onClick = { preguntaSeleccionada = pregunta }
                        )
                ) {
                    RadioButton(selected = preguntaSeleccionada == pregunta, onClick = { preguntaSeleccionada = pregunta })
                    Text(pregunta)
                }
            }
            OutlinedTextField(
                value = respuesta,
                onValueChange = { respuesta = it; mensaje = "" },
                label = { Text("Respuesta secreta") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )

            if (mensaje.isNotEmpty()) {
                Text(
                    text = mensaje,
                    color = if (esExito) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
            }

            Button(
                onClick = {
                    esExito = false
                    mensaje = when {
                        usuario.isBlank() -> "Ingresa un nombre de usuario."
                        !FireGuardDbHelper.passwordValida(password) -> "La contraseña debe tener al menos 8 caracteres, letras y números."
                        password != confirmar -> "Las contraseñas no coinciden."
                        respuesta.isBlank() -> "Ingresa la respuesta a la pregunta secreta."
                        dbHelper.registrarUsuario(usuario, password, preguntaSeleccionada, respuesta) -> {
                            esExito = true
                            usuario = ""; password = ""; confirmar = ""; respuesta = ""
                            "¡Operador registrado! Ya puedes iniciar sesión."
                        }
                        else -> "No se pudo registrar (usuario reservado o ya existente)."
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Registrarse")
            }

            TextButton(onClick = if (esExito) onRegisterSuccess else onBack) {
                Text("Volver al Login")
            }
        }
    }
}
