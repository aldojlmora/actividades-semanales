package mx.edu.backendacademico.service;

// Calcula la huella del contenido de una solicitud: dos solicitudes que significan
// lo mismo producen la misma huella; cualquier diferencia real produce otra.

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

public final class HuellaSolicitud {
    private static final String VERSION = "v1";

    private HuellaSolicitud() { }

    public static String deCrearAlumno(String matricula, String nombre, String correo) {
        // Misma canonización que el dominio Alumno: strip y matrícula en mayúsculas.
        String matriculaCanonica = matricula == null ? null : matricula.strip().toUpperCase(Locale.ROOT);
        return sha256(canonico("CREAR_ALUMNO", matriculaCanonica, nombre, correo));
    }

    // Visible al paquete para poder inspeccionar la forma canónica.
    static String canonico(String operacion, String... campos) {
        var texto = new StringBuilder(VERSION).append('|').append(operacion);
        for (String campo : campos) {
            String valor = campo == null ? "" : campo.strip();
            // El prefijo de longitud evita que ("AB","C") y ("A","BC") se concatenen igual.
            texto.append('|').append(valor.length()).append(':').append(valor);
        }
        return texto.toString();
    }

    private static String sha256(String texto) {
        try {
            byte[] resumen = MessageDigest.getInstance("SHA-256").digest(texto.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(resumen);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 es obligatorio en toda JVM", e);
        }
    }
}
