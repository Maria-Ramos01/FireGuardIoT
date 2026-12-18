package com.Inacap.fireguardiot

import com.Inacap.fireguardiot.utils.Validaciones
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Pruebas unitarias de las validaciones de entrada (se ejecutan en el PC, sin emulador):
 * Android Studio > clic derecho sobre este archivo > Run 'ValidacionesTest', o ./gradlew test
 */
class ValidacionesTest {

    private val fabrica = "FireGuard-Inacap-2026"

    @Test
    fun ip_valida_de_red_local() {
        assertNull(Validaciones.ip("192.168.1.50"))
        assertNull(Validaciones.ip("10.0.0.15"))
        assertNull(Validaciones.ip("172.20.4.7"))
        assertNull(Validaciones.ip(" 192.168.0.10 ")) // se ignoran espacios al inicio y al final
    }

    @Test
    fun ip_con_formato_invalido() {
        assertNotNull(Validaciones.ip(""))
        assertNotNull(Validaciones.ip("192.168.1"))
        assertNotNull(Validaciones.ip("192.168.1.50.3"))
        assertNotNull(Validaciones.ip("192.168.1.256"))
        assertNotNull(Validaciones.ip("192.168.01.5"))
        assertNotNull(Validaciones.ip("192.168.a.5"))
        assertNotNull(Validaciones.ip("192..1.5"))
    }

    @Test
    fun ip_fuera_de_la_red_local_o_reservada() {
        assertNotNull(Validaciones.ip("8.8.8.8"))       // pública
        assertNotNull(Validaciones.ip("127.0.0.1"))     // loopback
        assertNotNull(Validaciones.ip("172.32.0.5"))    // fuera de 172.16–31
        assertNotNull(Validaciones.ip("192.168.1.0"))   // dirección de red
        assertNotNull(Validaciones.ip("192.168.1.255")) // broadcast
    }

    @Test
    fun usuario() {
        assertNull(Validaciones.usuario("maria.ramos"))
        assertNull(Validaciones.usuario("op_1"))
        assertNotNull(Validaciones.usuario("ab"))
        assertNotNull(Validaciones.usuario("nombre con espacios"))
        assertNotNull(Validaciones.usuario("usuario'; DROP TABLE"))
    }

    @Test
    fun password() {
        assertNull(Validaciones.password("Clave2026"))
        assertNotNull(Validaciones.password("corta1"))
        assertNotNull(Validaciones.password("solotexto"))
        assertNotNull(Validaciones.password("12345678"))
        assertNotNull(Validaciones.password("con espacio 1"))
    }

    @Test
    fun clave_del_dispositivo() {
        assertNull(Validaciones.claveDispositivo("Bodega-Norte-2027", fabrica))
        assertNotNull(Validaciones.claveDispositivo(fabrica, fabrica))              // de fábrica
        assertNotNull(Validaciones.claveDispositivo("Corta-1", fabrica))           // < 12
        assertNotNull(Validaciones.claveDispositivo("sinmayusculas2027", fabrica))
        assertNotNull(Validaciones.claveDispositivo("Clave|Con|Pipe2027", fabrica)) // separador del protocolo
        assertNotNull(Validaciones.claveDispositivo("Clave Con Espacio 1", fabrica))
    }
}
