package com.Inacap.fireguardiot.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.Inacap.fireguardiot.data.FireGuardDbHelper
import com.Inacap.fireguardiot.utils.Validaciones

/**
 * Recuperación de contraseña con pregunta secreta (respuesta guardada con hash PBKDF2).
 * Al recuperar la contraseña, la cuenta también queda desbloqueada en la base de datos.
 * Tras 3 respuestas incorrectas seguidas, el formulario se bloquea para frenar intentos por fuerza bruta.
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
    var fallos by remember { mutableStateOf(0) }
    val bloqueado = fallos >= 3

    val errorUsuario = if (usuario.isEmpty()) null else Validaciones.usuario(usuario)
    val errorNueva = if (nueva.isEmpty()) null else Validaciones.password(nueva)
    val errorConfirmar = Validaciones.confirmacion(nueva, confirmar)
    val formularioValido = Validaciones.respuestaSecreta(respuesta) == null &&
        Validaciones.password(nueva) == null && nueva == confirmar && !bloqueado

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
                onValueChange = { usuario = it.take(20); pregunta = null; mensaje = "" },
                label = { Text("Usuario") },
                isError = errorUsuario != null,
                supportingText = { errorUsuario?.let { Text(it) } },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (pregunta == null) {
                Button(
                    onClick = {
                        pregunta = dbHelper.obtenerPreguntaSecreta(usuario.trim())
                        // Mensaje genérico: no revela si el usuario existe
                        if (pregunta == null) {
                            esExito = false
                            mensaje = "No es posible recuperar esta cuenta. Contacta a un administrador."
                        }
                    },
                    enabled = Validaciones.usuario(usuario) == null,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Continuar") }
            } else {
                Text(pregunta ?: "", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = respuesta,
                    onValueChange = { respuesta = it.take(60); mensaje = "" },
                    label = { Text("Respuesta secreta") },
                    singleLine = true,
                    enabled = !bloqueado,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = nueva,
                    onValueChange = { nueva = it.take(64); mensaje = "" },
                    label = { Text("Nueva contraseña") },
                    isError = errorNueva != null,
                    supportingText = { Text(errorNueva ?: "Mínimo 8 caracteres, con letras y números") },
                    singleLine = true,
                    enabled = !bloqueado,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirmar,
                    onValueChange = { confirmar = it.take(64); mensaje = "" },
                    label = { Text("Confirmar nueva contraseña") },
                    isError = errorConfirmar != null,
                    supportingText = { errorConfirmar?.let { Text(it) } },
                    singleLine = true,
                    enabled = !bloqueado,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        if (dbHelper.recuperarPassword(usuario.trim(), respuesta, nueva)) {
                            esExito = true
                            respuesta = ""; nueva = ""; confirmar = ""
                            mensaje = "Contraseña actualizada y cuenta desbloqueada. Ya puedes iniciar sesión."
                        } else {
                            esExito = false
                            fallos += 1
                            mensaje = if (fallos >= 3) {
                                "Demasiados intentos. Pide a un administrador que desbloquee tu cuenta."
                            } else {
                                "Respuesta incorrecta. Intentos restantes: ${3 - fallos}."
                            }
                        }
                    },
                    enabled = formularioValido,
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
