package mx.edu.backendacademico.service;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

// Prueba pura de la huella: no necesita Spring ni base de datos.
class HuellaSolicitudTest {

    @Test void esUnSha256EnHexadecimalMinusculas() {
        String huella = HuellaSolicitud.deCrearAlumno("A001", "Ada Lovelace", "ada@u.mx");
        assertTrue(huella.matches("[0-9a-f]{64}"), huella);
    }

    @Test void elMismoContenidoProduceLaMismaHuella() {
        assertEquals(
            HuellaSolicitud.deCrearAlumno("A001", "Ada Lovelace", "ada@u.mx"),
            HuellaSolicitud.deCrearAlumno("A001", "Ada Lovelace", "ada@u.mx"));
    }

    @Test void espaciosYMayusculasDeMatriculaNoCambianElContenidoReal() {
        // El dominio canoniza la matrícula (strip + mayúsculas) y recorta textos.
        assertEquals(
            HuellaSolicitud.deCrearAlumno("A001", "Ada Lovelace", "ada@u.mx"),
            HuellaSolicitud.deCrearAlumno("  a001 ", " Ada Lovelace ", "ada@u.mx  "));
    }

    @Test void cualquierCampoDistintoCambiaLaHuella() {
        String base = HuellaSolicitud.deCrearAlumno("A001", "Ada Lovelace", "ada@u.mx");
        assertNotEquals(base, HuellaSolicitud.deCrearAlumno("A002", "Ada Lovelace", "ada@u.mx"));
        assertNotEquals(base, HuellaSolicitud.deCrearAlumno("A001", "Ada Byron", "ada@u.mx"));
        assertNotEquals(base, HuellaSolicitud.deCrearAlumno("A001", "Ada Lovelace", "otra@u.mx"));
    }

    @Test void lasFronterasEntreCamposNoSePuedenDesplazar() {
        // Sin prefijo de longitud, ("AB","C") y ("A","BC") se concatenarían igual.
        assertNotEquals(
            HuellaSolicitud.deCrearAlumno("AB", "C", "x@u.mx"),
            HuellaSolicitud.deCrearAlumno("A", "BC", "x@u.mx"));
    }
}
