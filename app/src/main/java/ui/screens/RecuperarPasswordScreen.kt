package com.Inacap.fireguardiot.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.Inacap.fireguardiot.data.FireGuardDbHelper

/**
 * Recuperación de contraseña con pregunta secreta (respuesta guardada con hash PBKDF2).
 * Al recuperar la contraseña, la cuenta también queda desbloqueada en la base de datos.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecuperarPasswordScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val dbHelper = remember { FireGuardDbHelper(context) }

    var usuario by remember { mutableStateOf("") }
    var pregunta by remember { mutableStateOf<String?>(null) }
    var respuesta by remember { mutableStateOf("") }
    var nueva by remember { mutableStateOf("") }
    var confirmar by remember { mutableStateOf("") }
    var mensaje by remember { mutableStateOf("") }
    var esExito by remember { mutableStateOf(false) }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Recuperar Contraseña") }) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = usuario,
                onValueChange = { usuario = it; pregunta = null; mensaje = "" },
                label = { Text("Usuario") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (pregunta == null) {
                Button(
                    onClick = {
                        pregunta = dbHelper.obtenerPreguntaSecreta(usuario)
                        // Mensaje genérico: no revela si el usuario existe
                        if (pregunta == null) {
                            esExito = false
                            mensaje = "No es posible recuperar esta cuenta. Contacta a un administrador."
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Continuar") }
            } else {
                Text(pregunta ?: "", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = respuesta,
                    onValueChange = { respuesta = it; mensaje = "" },
                    label = { Text("Respuesta secreta") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = nueva,
                    onValueChange = { nueva = it; mensaje = "" },
                    label = { Text("Nueva contraseña") },
                    supportingText = { Text("Mínimo 8 caracteres, con letras y números") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirmar,
                    onValueChange = { confirmar = it; mensaje = "" },
                    label = { Text("Confirmar nueva contraseña") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        esExito = false
                        mensaje = when {
                            !FireGuardDbHelper.passwordValida(nueva) -> "La contraseña debe tener al menos 8 caracteres, letras y números."
                            nueva != confirmar -> "Las contraseñas no coinciden."
                            dbHelper.recuperarPassword(usuario, respuesta, nueva) -> {
                                esExito = true
                                respuesta = ""; nueva = ""; confirmar = ""
                                "Contraseña actualizada y cuenta desbloqueada. Ya puedes iniciar sesión."
                            }
                            else -> "Respuesta incorrecta."
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Cambiar contraseña") }
            }

            if (mensaje.isNotEmpty()) {
                Text(
                    mensaje,
                    color = if (esExito) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
            }

            TextButton(onClick = onBack) { Text("Volver al Login") }
        }
    }
}
