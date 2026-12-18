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
import com.Inacap.fireguardiot.utils.Validaciones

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

    // Los errores se muestran solo cuando el campo ya tiene texto, para no marcar en rojo un formulario vacío
    val errorUsuario = if (usuario.isEmpty()) null else Validaciones.usuario(usuario)
    val errorPassword = if (password.isEmpty()) null else Validaciones.password(password)
    val errorConfirmar = Validaciones.confirmacion(password, confirmar)
    val errorRespuesta = if (respuesta.isEmpty()) null else Validaciones.respuestaSecreta(respuesta)
    val formularioValido = Validaciones.usuario(usuario) == null &&
        Validaciones.password(password) == null &&
        confirmar == password &&
        Validaciones.respuestaSecreta(respuesta) == null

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
                onValueChange = { usuario = it.take(20); mensaje = "" },
                label = { Text("Nombre de Usuario") },
                isError = errorUsuario != null,
                supportingText = { Text(errorUsuario ?: "3 a 20 caracteres: letras, números, . _ -") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it.take(64); mensaje = "" },
                label = { Text("Contraseña") },
                isError = errorPassword != null,
                supportingText = { Text(errorPassword ?: "Mínimo 8 caracteres, con letras y números") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = confirmar,
                onValueChange = { confirmar = it.take(64); mensaje = "" },
                label = { Text("Confirmar Contraseña") },
                isError = errorConfirmar != null,
                supportingText = { errorConfirmar?.let { Text(it) } },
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
                onValueChange = { respuesta = it.take(60); mensaje = "" },
                label = { Text("Respuesta secreta") },
                isError = errorRespuesta != null,
                supportingText = { errorRespuesta?.let { Text(it) } },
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
                    if (dbHelper.registrarUsuario(usuario.trim(), password, preguntaSeleccionada, respuesta)) {
                        esExito = true
                        usuario = ""; password = ""; confirmar = ""; respuesta = ""
                        mensaje = "¡Operador registrado! Ya puedes iniciar sesión."
                    } else {
                        esExito = false
                        mensaje = "No se pudo registrar: ese nombre de usuario ya existe o está reservado."
                    }
                },
                enabled = formularioValido,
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
