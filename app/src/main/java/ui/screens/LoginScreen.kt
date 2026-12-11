package com.Inacap.fireguardiot.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.Inacap.fireguardiot.data.FireGuardDbHelper
import com.Inacap.fireguardiot.data.ResultadoLogin
import com.Inacap.fireguardiot.data.Roles

@Composable
fun LoginScreen(
    onLoginSuccess: (Boolean, String) -> Unit,
    onNavigateToRegister: () -> Unit,
    onNavigateToRecuperar: () -> Unit
) {
    val context = LocalContext.current
    val dbHelper = remember { FireGuardDbHelper(context) }

    var usuario by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var errorMessage by rememberSaveable { mutableStateOf("") }
    var cuentaBloqueada by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = "FireGuard IoT - Login", style = MaterialTheme.typography.headlineMedium)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Autenticación local con SQLite (PBKDF2-HMAC-SHA256)",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.height(24.dp))

        OutlinedTextField(
            value = usuario,
            onValueChange = {
                usuario = it
                errorMessage = ""
                cuentaBloqueada = false
            },
            label = { Text("Usuario") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = password,
            onValueChange = {
                password = it
                errorMessage = ""
            },
            label = { Text("Contraseña") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )

        if (errorMessage.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = errorMessage,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        Button(
            onClick = {
                when (val resultado = dbHelper.validarLogin(usuario, password)) {
                    is ResultadoLogin.Exito -> {
                        errorMessage = ""
                        password = ""
                        onLoginSuccess(resultado.usuario.rol == Roles.ADMIN, resultado.usuario.usuario)
                    }
                    is ResultadoLogin.Incorrecto -> {
                        password = ""
                        errorMessage = resultado.intentosRestantes?.let {
                            "Credenciales incorrectas. Te quedan $it intento(s) antes del bloqueo."
                        } ?: "Credenciales incorrectas."
                    }
                    is ResultadoLogin.Bloqueado -> {
                        password = ""
                        cuentaBloqueada = true
                        errorMessage = resultado.mensaje
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Ingresar")
        }

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedButton(
            onClick = onNavigateToRegister,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Registrarse como Nuevo Operador")
        }

        TextButton(onClick = onNavigateToRecuperar) {
            Text(if (cuentaBloqueada) "Desbloquear recuperando mi contraseña" else "¿Olvidaste tu contraseña?")
        }
    }
}
