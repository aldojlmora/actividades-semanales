package mx.edu.backendacademico.service;

// Envuelve la creación de alumnos en un protocolo de idempotencia respaldado por la base.
// No guarda estado en memoria: cualquier instancia de la aplicación decide igual.

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.regex.Pattern;
import mx.edu.backendacademico.domain.Alumno;
import mx.edu.backendacademico.exception.ClaveIdempotenciaInvalidaException;
import mx.edu.backendacademico.exception.ClaveIdempotenciaReutilizadaException;
import mx.edu.backendacademico.repository.jpa.SolicitudIdempotenteRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CreacionIdempotenteAlumnoService {
    public static final String OPERACION = "CREAR_ALUMNO";
    private static final Pattern CLAVE_VALIDA = Pattern.compile("[A-Za-z0-9._:-]{8,100}");

    /** Resultado y bandera de repetición, que el controlador publica como encabezado. */
    public record Resultado(Alumno alumno, boolean repetida) { }

    private final AlumnoService alumnos;
    private final SolicitudIdempotenteRepository solicitudes;
    private final Clock reloj;

    public CreacionIdempotenteAlumnoService(AlumnoService alumnos, SolicitudIdempotenteRepository solicitudes, Clock reloj) {
        this.alumnos = alumnos;
        this.solicitudes = solicitudes;
        this.reloj = reloj;
    }

    // UNA transacción: reclamar la clave, crear el alumno y guardar la respuesta se confirman
    // juntos o se revierten juntos. AlumnoService.crear se une a esta transacción.
    @Transactional
    public Resultado crear(String principal, String clave, String matricula, String nombre, String correo) {
        if (clave == null || !CLAVE_VALIDA.matcher(clave).matches()) {
            throw new ClaveIdempotenciaInvalidaException();
        }
        String huella = HuellaSolicitud.deCrearAlumno(matricula, nombre, correo);

        // 1. Reclamación atómica. Si otra transacción tiene la misma clave sin confirmar, ESPERA aquí.
        int reclamada = solicitudes.reclamar(principal, OPERACION, clave, huella, LocalDateTime.now(reloj));

        if (reclamada == 0) {
            // 2a. La clave ya existe y está confirmada: comparar huellas.
            var previa = solicitudes.findByPrincipalAndOperacionAndClave(principal, OPERACION, clave)
                .orElseThrow(() -> new IllegalStateException("Clave reclamada pero no visible"));
            if (!previa.getHuella().equals(huella)) {
                throw new ClaveIdempotenciaReutilizadaException();
            }
            return new Resultado(previa.respuestaOriginal(), true);
        }

        // 2b. Primera vez: ejecutar el caso de uso y recordar la respuesta.
        // Si falla (p. ej. matrícula duplicada) todo revierte, incluida la reclamación.
        Alumno creado = alumnos.crear(matricula, nombre, correo);
        int filas = solicitudes.registrarResultado(principal, OPERACION, clave, creado.id(),
            creado.matricula(), creado.nombre(), creado.correo(), creado.estatus().name());
        if (filas != 1) {
            throw new IllegalStateException("No se pudo registrar el resultado idempotente");
        }
        return new Resultado(creado, false);
    }
}
