package mx.edu.backendacademico.domain;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class AlumnoTest {
    @Test void bajaConservaIdentidadSinModificarElOriginal() {
        var alumno = new Alumno(1L, " a001 ", "Ada", "ada@u.mx", EstatusAlumno.ACTIVO);
        var baja = alumno.darDeBaja();
        // Comprueba tanto el resultado como la ausencia de efectos laterales.
        assertEquals("A001", baja.matricula());
        assertEquals(alumno.id(), baja.id());
        assertEquals(EstatusAlumno.BAJA, baja.estatus());
        assertEquals(EstatusAlumno.ACTIVO, alumno.estatus());
    }

    @Test void rechazaMatriculaVacia() {
        assertThrows(IllegalArgumentException.class, () ->
            new Alumno(null, " ", "Ada", "ada@u.mx", EstatusAlumno.ACTIVO));
    }

    @Test void materiaRechazaCreditosNoPositivos() {
        assertThrows(IllegalArgumentException.class, () -> new Materia(null, "M1", "Análisis", 0));
    }

    @Test void propietarioSeNormalizaYSeConservaAlDarDeBaja() {
        var alumno = new Alumno(1L, "A001", "Ada", "ada@u.mx", EstatusAlumno.ACTIVO, "  alumno ");
        assertEquals("alumno", alumno.propietario());
        assertTrue(alumno.perteneceA("ALUMNO"));
        assertFalse(alumno.perteneceA("otro"));
        assertEquals("alumno", alumno.darDeBaja().propietario());
    }

    @Test void sinPropietarioNoPerteneceANadie() {
        var alumno = new Alumno(1L, "A001", "Ada", "ada@u.mx", EstatusAlumno.ACTIVO);
        assertNull(alumno.propietario());
        assertFalse(alumno.perteneceA("alumno"));
        assertFalse(alumno.perteneceA(null));
    }
}
