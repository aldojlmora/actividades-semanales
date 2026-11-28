package mx.edu.backendacademico.domain;

import java.util.Locale;
import java.util.Objects;

public record Alumno(Long id, String matricula, String nombre, String correo,
                     EstatusAlumno estatus, String propietario) {
    public Alumno {
        // 1. La identidad todavía puede ser null antes de persistir.
        if (id != null && id <= 0) throw new IllegalArgumentException("Id inválido");
        // 2. La misma matrícula debe tener una representación canónica.
        matricula = texto(matricula, 30, "matrícula").toUpperCase(Locale.ROOT);
        nombre = texto(nombre, 120, "nombre");
        correo = texto(correo, 160, "correo");
        Objects.requireNonNull(estatus, "El estatus es obligatorio");
        // 3. U12: el propietario es el nombre de usuario dueño del registro (opcional).
        //    Un registro sin propietario sólo es visible para DOCENTE y ADMIN.
        propietario = (propietario == null || propietario.isBlank()) ? null : propietario.strip();
        if (propietario != null && propietario.length() > 50) {
            throw new IllegalArgumentException("Valor inválido para propietario");
        }
    }

    /** Constructor de compatibilidad: alumno sin propietario. */
    public Alumno(Long id, String matricula, String nombre, String correo, EstatusAlumno estatus) {
        this(id, matricula, nombre, correo, estatus, null);
    }

    private static String texto(String valor, int maximo, String campo) {
        if (valor == null || valor.isBlank() || valor.strip().length() > maximo) {
            throw new IllegalArgumentException("Valor inválido para " + campo);
        }
        return valor.strip();
    }

    public boolean perteneceA(String usuario) {
        return propietario != null && propietario.equalsIgnoreCase(usuario);
    }

    public Alumno darDeBaja() {
        // Se obtiene otro valor; las referencias al valor anterior no cambian.
        return new Alumno(id, matricula, nombre, correo, EstatusAlumno.BAJA, propietario);
    }
}
