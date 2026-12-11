package com.Inacap.fireguardiot.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.Inacap.fireguardiot.security.CryptoManager
import com.Inacap.fireguardiot.security.PasswordHasher
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Roles {
    const val ADMIN = "ADMIN"   // Administrador: usuarios, desbloqueos, historial, estadísticas, clave del dispositivo
    const val USER = "USER"     // Operador: monitoreo del sensor, alarma, contactos
}

data class UsuarioAutenticado(
    val usuario: String,
    val rol: String
)

data class UsuarioRegistrado(
    val id: Int,
    val usuario: String,
    val rol: String,
    val bloqueado: Boolean,
    val intentosFallidos: Int
)

data class AlertaEvento(
    val id: Int,
    val fechaHora: String,
    val temperatura: Double,
    val detalle: String,
    val usuarioOrigen: String,
    val esPrueba: Boolean
)

/** Mensaje que no se pudo sincronizar y queda en cola (almacenamiento temporal). */
data class MensajePendiente(val id: Int, val ipDestino: String, val mensaje: String)

/** Resultado del inicio de sesión. */
sealed class ResultadoLogin {
    data class Exito(val usuario: UsuarioAutenticado) : ResultadoLogin()
    data class Incorrecto(val intentosRestantes: Int?) : ResultadoLogin()
    data class Bloqueado(val mensaje: String) : ResultadoLogin()
}

class FireGuardDbHelper(context: Context) :
    SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    companion object {
        private const val DATABASE_NAME = "FireGuardIoT.db"
        private const val DATABASE_VERSION = 4

        const val MAX_INTENTOS = 3
        private const val BLOQUEO_ADMIN_MS = 5 * 60 * 1000L // el admin principal se bloquea 5 min
        const val ADMIN_PRINCIPAL = "admin"

        val PREGUNTAS_SECRETAS = listOf(
            "¿Nombre de tu primera mascota?",
            "¿Ciudad donde naciste?",
            "¿Nombre de tu escuela básica?"
        )

        private const val TABLE_USUARIOS = "usuarios"
        private const val COL_ID = "id"
        private const val COL_USUARIO = "usuario"
        private const val COL_PASSWORD = "password"
        private const val COL_ROL = "rol"
        private const val COL_PREGUNTA = "pregunta_secreta"
        private const val COL_RESPUESTA = "respuesta_hash"
        private const val COL_INTENTOS = "intentos_fallidos"
        private const val COL_BLOQUEADO = "bloqueado"
        private const val COL_BLOQUEADO_HASTA = "bloqueado_hasta"

        private const val TABLE_ALERTAS = "alertas"
        private const val COL_ALERTA_ID = "id"
        private const val COL_FECHA_HORA = "fecha_hora"
        private const val COL_TEMPERATURA = "temperatura"
        private const val COL_DETALLE = "detalle"          // se guarda cifrado (AES-256-GCM, Keystore)
        private const val COL_USUARIO_ORIGEN = "usuario_origen"
        private const val COL_ES_PRUEBA = "es_prueba"

        private const val TABLE_PENDIENTES = "pendientes_sync"
        private const val COL_PEND_ID = "id"
        private const val COL_PEND_IP = "ip_destino"
        private const val COL_PEND_MENSAJE = "mensaje"      // cifrado en reposo
        private const val COL_PEND_CREADO = "creado_ms"
        private const val MAX_PENDIENTES = 200

        /** Contraseña: mínimo 8 caracteres, con al menos una letra y un número. */
        fun passwordValida(password: String): Boolean =
            password.length >= 8 && password.any { it.isLetter() } && password.any { it.isDigit() }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_USUARIOS (
                $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_USUARIO TEXT UNIQUE NOT NULL,
                $COL_PASSWORD TEXT NOT NULL,
                $COL_ROL TEXT NOT NULL CHECK ($COL_ROL IN ('${Roles.ADMIN}', '${Roles.USER}')),
                $COL_PREGUNTA TEXT,
                $COL_RESPUESTA TEXT,
                $COL_INTENTOS INTEGER NOT NULL DEFAULT 0,
                $COL_BLOQUEADO INTEGER NOT NULL DEFAULT 0,
                $COL_BLOQUEADO_HASTA INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE $TABLE_ALERTAS (
                $COL_ALERTA_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_FECHA_HORA TEXT NOT NULL,
                $COL_TEMPERATURA REAL NOT NULL,
                $COL_DETALLE TEXT NOT NULL,
                $COL_USUARIO_ORIGEN TEXT NOT NULL,
                $COL_ES_PRUEBA INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE $TABLE_PENDIENTES (
                $COL_PEND_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_PEND_IP TEXT NOT NULL,
                $COL_PEND_MENSAJE TEXT NOT NULL,
                $COL_PEND_CREADO INTEGER NOT NULL
            )
            """.trimIndent()
        )

        // Administrador principal. Cambiar la contraseña antes de un uso real.
        db.insert(TABLE_USUARIOS, null, ContentValues().apply {
            put(COL_USUARIO, ADMIN_PRINCIPAL)
            put(COL_PASSWORD, PasswordHasher.hash("admin666."))
            put(COL_ROL, Roles.ADMIN)
        })

        db.insert(TABLE_ALERTAS, null, ContentValues().apply {
            put(COL_FECHA_HORA, "19/11/2026 10:15:00")
            put(COL_TEMPERATURA, 83.4)
            put(COL_DETALLE, CryptoManager.cifrar("Incendio prevenido en Bodega Central"))
            put(COL_USUARIO_ORIGEN, "sistema_iot")
            put(COL_ES_PRUEBA, 0)
        })
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // La versión 4 cambia el formato de las contraseñas (SHA-256 simple -> PBKDF2 con sal),
        // por lo que los hashes antiguos no sirven: se recrea la base de datos.
        db.execSQL("DROP TABLE IF EXISTS $TABLE_USUARIOS")
        db.execSQL("DROP TABLE IF EXISTS $TABLE_ALERTAS")
        db.execSQL("DROP TABLE IF EXISTS $TABLE_PENDIENTES")
        onCreate(db)
    }

    // ---------------------------------------------------------------- Usuarios

    /** CREATE: registro de un operador con pregunta secreta para recuperar la contraseña. */
    fun registrarUsuario(
        usuario: String,
        password: String,
        pregunta: String,
        respuesta: String,
        rol: String = Roles.USER
    ): Boolean {
        val usuarioLimpio = usuario.trim()
        if (usuarioLimpio.isEmpty() || !passwordValida(password)) return false
        if (usuarioLimpio.equals(ADMIN_PRINCIPAL, ignoreCase = true)) return false
        if (pregunta.isBlank() || respuesta.isBlank()) return false
        if (rol != Roles.USER && rol != Roles.ADMIN) return false

        val values = ContentValues().apply {
            put(COL_USUARIO, usuarioLimpio)
            put(COL_PASSWORD, PasswordHasher.hash(password))
            put(COL_ROL, rol)
            put(COL_PREGUNTA, pregunta)
            put(COL_RESPUESTA, PasswordHasher.hash(PasswordHasher.normalizarRespuesta(respuesta)))
        }
        val db = writableDatabase
        val resultado = db.insert(TABLE_USUARIOS, null, values)
        db.close()
        return resultado != -1L
    }

    /**
     * Login con bloqueo persistente: tras 3 intentos fallidos la cuenta queda bloqueada en la BD
     * (sobrevive a cerrar la app). Un operador solo se desbloquea por un administrador o
     * recuperando su contraseña; el admin principal se bloquea 5 minutos para no quedar fuera.
     */
    fun validarLogin(usuario: String, password: String): ResultadoLogin {
        val usuarioLimpio = usuario.trim()
        if (usuarioLimpio.isEmpty() || password.isEmpty()) return ResultadoLogin.Incorrecto(null)

        val db = writableDatabase
        try {
            val cursor = db.query(
                TABLE_USUARIOS,
                arrayOf(COL_ID, COL_USUARIO, COL_PASSWORD, COL_ROL, COL_INTENTOS, COL_BLOQUEADO, COL_BLOQUEADO_HASTA),
                "$COL_USUARIO = ?", arrayOf(usuarioLimpio), null, null, null
            )
            cursor.use { c ->
                if (!c.moveToFirst()) return ResultadoLogin.Incorrecto(null)

                val id = c.getInt(c.getColumnIndexOrThrow(COL_ID))
                val nombre = c.getString(c.getColumnIndexOrThrow(COL_USUARIO))
                val hash = c.getString(c.getColumnIndexOrThrow(COL_PASSWORD))
                val rol = c.getString(c.getColumnIndexOrThrow(COL_ROL))
                val intentos = c.getInt(c.getColumnIndexOrThrow(COL_INTENTOS))
                val bloqueado = c.getInt(c.getColumnIndexOrThrow(COL_BLOQUEADO)) == 1
                val bloqueadoHasta = c.getLong(c.getColumnIndexOrThrow(COL_BLOQUEADO_HASTA))
                val esAdminPrincipal = nombre == ADMIN_PRINCIPAL
                val ahora = System.currentTimeMillis()

                if (esAdminPrincipal && bloqueadoHasta > ahora) {
                    val minutos = ((bloqueadoHasta - ahora) / 60000) + 1
                    return ResultadoLogin.Bloqueado("Cuenta admin bloqueada temporalmente. Intenta en $minutos min.")
                }
                if (!esAdminPrincipal && bloqueado) {
                    return ResultadoLogin.Bloqueado(
                        "Cuenta bloqueada por $MAX_INTENTOS intentos fallidos. Pide a un administrador que la desbloquee o recupera tu contraseña."
                    )
                }

                if (PasswordHasher.verificar(password, hash)) {
                    actualizarSeguridad(db, id, intentos = 0, bloqueado = false, bloqueadoHasta = 0)
                    return ResultadoLogin.Exito(UsuarioAutenticado(nombre, rol))
                }

                val nuevosIntentos = intentos + 1
                if (nuevosIntentos >= MAX_INTENTOS) {
                    if (esAdminPrincipal) {
                        actualizarSeguridad(db, id, 0, false, ahora + BLOQUEO_ADMIN_MS)
                        return ResultadoLogin.Bloqueado("Cuenta admin bloqueada temporalmente por 5 minutos.")
                    }
                    actualizarSeguridad(db, id, nuevosIntentos, true, 0)
                    return ResultadoLogin.Bloqueado(
                        "Cuenta bloqueada por $MAX_INTENTOS intentos fallidos. Pide a un administrador que la desbloquee o recupera tu contraseña."
                    )
                }
                actualizarSeguridad(db, id, nuevosIntentos, false, 0)
                return ResultadoLogin.Incorrecto(MAX_INTENTOS - nuevosIntentos)
            }
        } finally {
            db.close()
        }
    }

    private fun actualizarSeguridad(db: SQLiteDatabase, id: Int, intentos: Int, bloqueado: Boolean, bloqueadoHasta: Long) {
        db.update(TABLE_USUARIOS, ContentValues().apply {
            put(COL_INTENTOS, intentos)
            put(COL_BLOQUEADO, if (bloqueado) 1 else 0)
            put(COL_BLOQUEADO_HASTA, bloqueadoHasta)
        }, "$COL_ID = ?", arrayOf(id.toString()))
    }

    /** Devuelve la pregunta secreta del usuario, o null si no existe o no tiene una. */
    fun obtenerPreguntaSecreta(usuario: String): String? {
        val db = readableDatabase
        var pregunta: String? = null
        db.query(TABLE_USUARIOS, arrayOf(COL_PREGUNTA), "$COL_USUARIO = ?", arrayOf(usuario.trim()), null, null, null)
            .use { if (it.moveToFirst()) pregunta = it.getString(0) }
        db.close()
        return pregunta
    }

    /** Recuperación de contraseña: valida la respuesta secreta, cambia la clave y desbloquea la cuenta. */
    fun recuperarPassword(usuario: String, respuesta: String, nuevaPassword: String): Boolean {
        if (!passwordValida(nuevaPassword)) return false
        val db = writableDatabase
        try {
            var id = -1
            var respuestaHash: String? = null
            db.query(TABLE_USUARIOS, arrayOf(COL_ID, COL_RESPUESTA), "$COL_USUARIO = ?", arrayOf(usuario.trim()), null, null, null)
                .use {
                    if (it.moveToFirst()) {
                        id = it.getInt(0)
                        respuestaHash = it.getString(1)
                    }
                }
            if (id == -1 || !PasswordHasher.verificar(PasswordHasher.normalizarRespuesta(respuesta), respuestaHash)) {
                return false
            }
            db.update(TABLE_USUARIOS, ContentValues().apply {
                put(COL_PASSWORD, PasswordHasher.hash(nuevaPassword))
                put(COL_INTENTOS, 0)
                put(COL_BLOQUEADO, 0)
                put(COL_BLOQUEADO_HASTA, 0)
            }, "$COL_ID = ?", arrayOf(id.toString()))
            return true
        } finally {
            db.close()
        }
    }

    /** READ (Admin): lista de usuarios con su estado de bloqueo. */
    fun obtenerUsuarios(): List<UsuarioRegistrado> {
        val lista = mutableListOf<UsuarioRegistrado>()
        val db = readableDatabase
        db.query(
            TABLE_USUARIOS,
            arrayOf(COL_ID, COL_USUARIO, COL_ROL, COL_BLOQUEADO, COL_INTENTOS),
            null, null, null, null, "$COL_ID ASC"
        ).use {
            while (it.moveToNext()) {
                lista.add(
                    UsuarioRegistrado(
                        id = it.getInt(0),
                        usuario = it.getString(1) ?: "",
                        rol = it.getString(2) ?: Roles.USER,
                        bloqueado = it.getInt(3) == 1,
                        intentosFallidos = it.getInt(4)
                    )
                )
            }
        }
        db.close()
        return lista
    }

    /** UPDATE (Admin): desbloqueo administrativo persistente. */
    fun desbloquearUsuario(id: Int): Boolean {
        val db = writableDatabase
        val filas = db.update(TABLE_USUARIOS, ContentValues().apply {
            put(COL_INTENTOS, 0)
            put(COL_BLOQUEADO, 0)
            put(COL_BLOQUEADO_HASTA, 0)
        }, "$COL_ID = ?", arrayOf(id.toString()))
        db.close()
        return filas > 0
    }

    /** UPDATE (Admin): cambia el rol (el admin principal siempre conserva ADMIN). */
    fun cambiarRol(id: Int, nuevoRol: String): Boolean {
        if (nuevoRol != Roles.ADMIN && nuevoRol != Roles.USER) return false
        val db = writableDatabase
        val filas = db.update(
            TABLE_USUARIOS,
            ContentValues().apply { put(COL_ROL, nuevoRol) },
            "$COL_ID = ? AND $COL_USUARIO != ?",
            arrayOf(id.toString(), ADMIN_PRINCIPAL)
        )
        db.close()
        return filas > 0
    }

    /** UPDATE: cambio de contraseña verificando la actual. */
    fun cambiarPassword(usuario: String, actual: String, nueva: String): Boolean {
        if (!passwordValida(nueva)) return false
        val db = writableDatabase
        try {
            var id = -1
            var hash: String? = null
            db.query(TABLE_USUARIOS, arrayOf(COL_ID, COL_PASSWORD), "$COL_USUARIO = ?", arrayOf(usuario), null, null, null)
                .use { if (it.moveToFirst()) { id = it.getInt(0); hash = it.getString(1) } }
            if (id == -1 || !PasswordHasher.verificar(actual, hash)) return false
            db.update(TABLE_USUARIOS, ContentValues().apply {
                put(COL_PASSWORD, PasswordHasher.hash(nueva))
            }, "$COL_ID = ?", arrayOf(id.toString()))
            return true
        } finally {
            db.close()
        }
    }

    /** DELETE (Admin): elimina un usuario (el admin principal está protegido). */
    fun eliminarUsuario(id: Int): Boolean {
        val db = writableDatabase
        val filas = db.delete(TABLE_USUARIOS, "$COL_ID = ? AND $COL_USUARIO != ?", arrayOf(id.toString(), ADMIN_PRINCIPAL))
        db.close()
        return filas > 0
    }

    // ---------------------------------------------------------------- Alertas

    fun registrarAlerta(
        temperatura: Double,
        detalle: String,
        usuarioOrigen: String,
        esPrueba: Boolean = false
    ) {
        val fechaActual = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault()).format(Date())
        val db = writableDatabase
        db.insert(TABLE_ALERTAS, null, ContentValues().apply {
            put(COL_FECHA_HORA, fechaActual)
            put(COL_TEMPERATURA, temperatura)
            put(COL_DETALLE, CryptoManager.cifrar(detalle))
            put(COL_USUARIO_ORIGEN, usuarioOrigen.ifBlank { "Operador" })
            put(COL_ES_PRUEBA, if (esPrueba) 1 else 0)
        })
        db.close()
    }

    fun obtenerAlertas(): List<AlertaEvento> {
        val lista = mutableListOf<AlertaEvento>()
        val db = readableDatabase
        db.query(TABLE_ALERTAS, null, null, null, null, null, "$COL_ALERTA_ID DESC").use {
            while (it.moveToNext()) {
                lista.add(
                    AlertaEvento(
                        id = it.getInt(it.getColumnIndexOrThrow(COL_ALERTA_ID)),
                        fechaHora = it.getString(it.getColumnIndexOrThrow(COL_FECHA_HORA)) ?: "",
                        temperatura = it.getDouble(it.getColumnIndexOrThrow(COL_TEMPERATURA)),
                        detalle = CryptoManager.descifrar(it.getString(it.getColumnIndexOrThrow(COL_DETALLE)) ?: ""),
                        usuarioOrigen = it.getString(it.getColumnIndexOrThrow(COL_USUARIO_ORIGEN)) ?: "Desconocido",
                        esPrueba = it.getInt(it.getColumnIndexOrThrow(COL_ES_PRUEBA)) == 1
                    )
                )
            }
        }
        db.close()
        return lista
    }

    // ---------------------------------------------------------------- Cola de sincronización

    /** Guarda un mensaje que no se pudo enviar al 2do dispositivo, para reenviarlo después. */
    fun guardarPendiente(ipDestino: String, mensaje: String) {
        val db = writableDatabase
        db.insert(TABLE_PENDIENTES, null, ContentValues().apply {
            put(COL_PEND_IP, ipDestino.trim())
            put(COL_PEND_MENSAJE, CryptoManager.cifrar(mensaje))
            put(COL_PEND_CREADO, System.currentTimeMillis())
        })
        // Límite de la cola: si se llena, se descartan los más antiguos
        db.execSQL(
            "DELETE FROM $TABLE_PENDIENTES WHERE $COL_PEND_ID NOT IN " +
                "(SELECT $COL_PEND_ID FROM $TABLE_PENDIENTES ORDER BY $COL_PEND_ID DESC LIMIT $MAX_PENDIENTES)"
        )
        db.close()
    }

    fun obtenerPendientes(): List<MensajePendiente> {
        val lista = mutableListOf<MensajePendiente>()
        val db = readableDatabase
        db.query(
            TABLE_PENDIENTES, arrayOf(COL_PEND_ID, COL_PEND_IP, COL_PEND_MENSAJE),
            null, null, null, null, "$COL_PEND_ID ASC"
        ).use {
            while (it.moveToNext()) {
                lista.add(MensajePendiente(it.getInt(0), it.getString(1), CryptoManager.descifrar(it.getString(2))))
            }
        }
        db.close()
        return lista
    }

    fun eliminarPendiente(id: Int) {
        val db = writableDatabase
        db.delete(TABLE_PENDIENTES, "$COL_PEND_ID = ?", arrayOf(id.toString()))
        db.close()
    }
}
