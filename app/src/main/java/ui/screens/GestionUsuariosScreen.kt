package com.Inacap.fireguardiot.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.Inacap.fireguardiot.data.FireGuardDbHelper
import com.Inacap.fireguardiot.data.Roles
import com.Inacap.fireguardiot.data.UsuarioRegistrado

/** Gestión de usuarios (solo rol ADMIN): desbloqueo persistente, cambio de rol y eliminación. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GestionUsuariosScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val dbHelper = remember { FireGuardDbHelper(context) }
    var usuarios by remember { mutableStateOf(dbHelper.obtenerUsuarios()) }
    var mensaje by remember { mutableStateOf("") }
    var usuarioAEliminar by remember { mutableStateOf<UsuarioRegistrado?>(null) }

    fun recargar() { usuarios = dbHelper.obtenerUsuarios() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Gestión de Usuarios") },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.errorContainer)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (mensaje.isNotEmpty()) {
                Text(mensaje, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(usuarios, key = { it.id }) { u ->
                    val esPrincipal = u.usuario == FireGuardDbHelper.ADMIN_PRINCIPAL
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(u.usuario, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.width(8.dp))
                                AssistChip(onClick = {}, label = { Text(if (u.rol == Roles.ADMIN) "Administrador" else "Operador") })
                            }
                            Text(
                                text = if (u.bloqueado) "Estado: BLOQUEADA (${u.intentosFallidos} intentos fallidos)"
                                else "Estado: activa",
                                color = if (u.bloqueado) Color(0xFFB71C1C) else Color(0xFF1B5E20),
                                style = MaterialTheme.typography.bodySmall
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (u.bloqueado) {
                                    Button(onClick = {
                                        if (dbHelper.desbloquearUsuario(u.id)) {
                                            mensaje = "Cuenta '${u.usuario}' desbloqueada."
                                            recargar()
                                        }
                                    }) { Text("Desbloquear") }
                                }
                                if (!esPrincipal) {
                                    OutlinedButton(onClick = {
                                        val nuevoRol = if (u.rol == Roles.ADMIN) Roles.USER else Roles.ADMIN
                                        if (dbHelper.cambiarRol(u.id, nuevoRol)) {
                                            mensaje = "Rol de '${u.usuario}' cambiado a $nuevoRol."
                                            recargar()
                                        }
                                    }) { Text(if (u.rol == Roles.ADMIN) "Hacer operador" else "Hacer admin") }
                                    TextButton(
                                        onClick = { usuarioAEliminar = u },
                                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                                    ) { Text("Eliminar") }
                                }
                            }
                        }
                    }
                }
            }

            Button(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Volver al Panel Admin") }
        }
    }

    usuarioAEliminar?.let { u ->
        AlertDialog(
            onDismissRequest = { usuarioAEliminar = null },
            title = { Text("Eliminar usuario") },
            text = { Text("¿Eliminar la cuenta '${u.usuario}'? Esta acción no se puede deshacer.") },
            confirmButton = {
                TextButton(onClick = {
                    if (dbHelper.eliminarUsuario(u.id)) mensaje = "Usuario '${u.usuario}' eliminado."
                    usuarioAEliminar = null
                    recargar()
                }) { Text("Eliminar") }
            },
            dismissButton = { TextButton(onClick = { usuarioAEliminar = null }) { Text("Cancelar") } }
        )
    }
}
