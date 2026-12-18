package com.Inacap.fireguardiot.navigation

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.Inacap.fireguardiot.data.Roles
import com.Inacap.fireguardiot.ui.screens.*

@Composable
fun NavigatorHostController() {
    val navController = rememberNavController()

    // Sesión actual: el rol se obtiene SOLO del login validado contra SQLite
    var usuarioSesion by rememberSaveable { mutableStateOf<String?>(null) }
    var rolSesion by rememberSaveable { mutableStateOf<String?>(null) }

    fun cerrarSesion() {
        usuarioSesion = null
        rolSesion = null
        navController.navigate("login") { popUpTo(0) { inclusive = true } }
    }

    NavHost(navController = navController, startDestination = "login") {
        composable("login") {
            LoginScreen(
                onLoginSuccess = { isAdmin, nombreUsuario ->
                    usuarioSesion = nombreUsuario
                    rolSesion = if (isAdmin) Roles.ADMIN else Roles.USER
                    val destino = if (isAdmin) "admin_dashboard" else "user_dashboard"
                    navController.navigate(destino) { popUpTo("login") { inclusive = true } }
                },
                onNavigateToRegister = { navController.navigate("register") },
                onNavigateToRecuperar = { navController.navigate("recuperar") }
            )
        }
        composable("register") {
            RegisterScreen(
                onRegisterSuccess = { navController.popBackStack() },
                onBack = { navController.popBackStack() }
            )
        }
        composable("recuperar") {
            RecuperarPasswordScreen(onBack = { navController.popBackStack() })
        }

        // ---- Rol USER (operador)
        composable("user_dashboard") {
            RequiereSesion(usuarioSesion, rolSesion, rolRequerido = null, navController) {
                MonitoreoScreen(
                    usuarioActual = usuarioSesion ?: "Operador",
                    onNavigateToContactos = { navController.navigate("contactos") },
                    onLogout = { cerrarSesion() }
                )
            }
        }
        composable("contactos") {
            RequiereSesion(usuarioSesion, rolSesion, rolRequerido = null, navController) {
                ContactosScreen(onBack = { navController.popBackStack() })
            }
        }

        // ---- Rol ADMIN
        composable("admin_dashboard") {
            RequiereSesion(usuarioSesion, rolSesion, rolRequerido = Roles.ADMIN, navController) {
                AdminScreen(
                    usuarioActual = usuarioSesion ?: "",
                    onNavigateToIncendios = { navController.navigate("incendios_prevenidos") },
                    onNavigateToEstadisticas = { navController.navigate("estadisticas") },
                    onNavigateToUsuarios = { navController.navigate("gestion_usuarios") },
                    onLogout = { cerrarSesion() }
                )
            }
        }
        composable("gestion_usuarios") {
            RequiereSesion(usuarioSesion, rolSesion, rolRequerido = Roles.ADMIN, navController) {
                GestionUsuariosScreen(onBack = { navController.popBackStack() })
            }
        }
        composable("incendios_prevenidos") {
            RequiereSesion(usuarioSesion, rolSesion, rolRequerido = Roles.ADMIN, navController) {
                IncendiosPrevenidosScreen(onBack = { navController.popBackStack() })
            }
        }
        composable("estadisticas") {
            RequiereSesion(usuarioSesion, rolSesion, rolRequerido = Roles.ADMIN, navController) {
                EstadisticasScreen(onBack = { navController.popBackStack() })
            }
        }
    }
}

/**
 * Control de acceso por rol: si no hay sesión, o el rol no corresponde,
 * no se muestra la pantalla y se vuelve al login.
 */
@Composable
private fun RequiereSesion(
    usuario: String?,
    rol: String?,
    rolRequerido: String?,
    navController: NavHostController,
    contenido: @Composable () -> Unit
) {
    val autorizado = usuario != null && (rolRequerido == null || rol == rolRequerido)
    if (autorizado) {
        contenido()
    } else {
        LaunchedEffect(Unit) {
            navController.navigate("login") { popUpTo(0) { inclusive = true } }
        }
    }
}
