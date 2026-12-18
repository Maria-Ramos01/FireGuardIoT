package com.Inacap.fireguardiot.utils

/**
 * Validaciones de entrada de la interfaz (programación segura, ISO/IEC 27001 A.8.28).
 * Cada función devuelve null si el valor es válido, o el mensaje de error a mostrar bajo el campo.
 * Las pantallas deshabilitan el botón de acción mientras haya un error.
 */
object Validaciones {

    private val REGEX_USUARIO = Regex("^[A-Za-z0-9._-]{3,20}$")

    /**
     * IPv4 de red local: 4 números de 0 a 255, sin ceros a la izquierda, y dentro de los
     * rangos privados (10.x, 172.16-31.x, 192.168.x). Se rechazan 0.0.0.0, broadcast,
     * loopback y direcciones públicas, porque el sistema opera solo en la red local.
     */
    fun ip(valor: String): String? {
        val texto = valor.trim()
        if (texto.isEmpty()) return "Ingresa la IP."
        val partes = texto.split(".")
        if (partes.size != 4) return "Formato inválido. Ejemplo: 192.168.1.50"
        val octetos = partes.map { p ->
            if (p.isEmpty() || p.length > 3 || !p.all { it.isDigit() }) return "Solo números y puntos. Ejemplo: 192.168.1.50"
            if (p.length > 1 && p.startsWith("0")) return "Sin ceros a la izquierda (usa 1, no 01)."
            p.toInt().also { if (it > 255) return "Cada número debe estar entre 0 y 255." }
        }
        val (a, b) = octetos
        if (octetos[3] == 0 || octetos[3] == 255) return "No puede terminar en 0 ni en 255 (red o broadcast)."
        val privada = a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168)
        if (!privada) return "Debe ser una IP de red local (192.168.x.x, 10.x.x.x o 172.16–31.x.x)."
        return null
    }

    fun usuario(valor: String): String? = when {
        valor.isBlank() -> "Ingresa un nombre de usuario."
        !REGEX_USUARIO.matches(valor.trim()) -> "De 3 a 20 caracteres: letras, números, punto, guion o guion bajo."
        else -> null
    }

    fun password(valor: String): String? = when {
        valor.length < 8 -> "Mínimo 8 caracteres."
        valor.length > 64 -> "Máximo 64 caracteres."
        !valor.any { it.isLetter() } || !valor.any { it.isDigit() } -> "Debe tener letras y números."
        valor.any { it.isWhitespace() } -> "No puede tener espacios."
        else -> null
    }

    fun confirmacion(password: String, confirmacion: String): String? =
        if (confirmacion.isNotEmpty() && confirmacion != password) "Las contraseñas no coinciden." else null

    fun respuestaSecreta(valor: String): String? = when {
        valor.trim().length < 2 -> "Ingresa una respuesta (mínimo 2 caracteres)."
        valor.length > 60 -> "Máximo 60 caracteres."
        else -> null
    }

    /**
     * Clave compartida con el ESP32: 12 a 64 caracteres, con mayúsculas, minúsculas y números,
     * sin espacios ni el carácter '|' (separador del protocolo), y distinta de la clave de fábrica.
     */
    fun claveDispositivo(valor: String, claveDeFabrica: String): String? = when {
        valor.length < 12 -> "Mínimo 12 caracteres."
        valor.length > 64 -> "Máximo 64 caracteres."
        valor.any { it.isWhitespace() } || valor.contains('|') -> "Sin espacios ni el carácter |."
        !valor.any { it.isUpperCase() } || !valor.any { it.isLowerCase() } || !valor.any { it.isDigit() } ->
            "Debe combinar mayúsculas, minúsculas y números."
        valor == claveDeFabrica -> "No puede ser la clave de fábrica."
        else -> null
    }
}
