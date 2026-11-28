package mx.edu.backendacademico.repository.jpa;

// Fila del registro de idempotencia; la respuesta original se guarda como instantánea.

import jakarta.persistence.*;
import java.time.LocalDateTime;
import mx.edu.backendacademico.domain.Alumno;
import mx.edu.backendacademico.domain.EstatusAlumno;

@Entity
@Table(name = "solicitudes_idempotentes",
       uniqueConstraints = @UniqueConstraint(name = "uk_idempotencia",
                                             columnNames = {"principal", "operacion", "clave"}))
public class SolicitudIdempotenteEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String principal;
    private String operacion;
    private String clave;
    private String huella;
    @Column(name = "creada_en")
    private LocalDateTime creadaEn;
    @Column(name = "alumno_id")
    private Long alumnoId;
    @Column(name = "respuesta_matricula")
    private String respuestaMatricula;
    @Column(name = "respuesta_nombre")
    private String respuestaNombre;
    @Column(name = "respuesta_correo")
    private String respuestaCorreo;
    @Column(name = "respuesta_estatus")
    private String respuestaEstatus;

    protected SolicitudIdempotenteEntity() { }

    public String getHuella() { return huella; }

    /** Reconstruye la respuesta original; vacía sólo si la fila no terminó (no debería confirmarse así). */
    public Alumno respuestaOriginal() {
        if (alumnoId == null) {
            throw new IllegalStateException("La solicitud idempotente " + id + " no tiene resultado");
        }
        return new Alumno(alumnoId, respuestaMatricula, respuestaNombre, respuestaCorreo,
                          EstatusAlumno.valueOf(respuestaEstatus));
    }
}
