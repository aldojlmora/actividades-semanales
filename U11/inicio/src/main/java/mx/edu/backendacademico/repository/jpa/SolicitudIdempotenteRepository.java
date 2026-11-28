package mx.edu.backendacademico.repository.jpa;

import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SolicitudIdempotenteRepository extends JpaRepository<SolicitudIdempotenteEntity, Long> {

    /**
     * Reclama la clave de forma atómica. Devuelve 1 si esta transacción la obtuvo y 0 si ya existía.
     * En PostgreSQL, si otra transacción insertó la misma clave y aún no confirma, esta sentencia
     * ESPERA: al confirmar la otra devuelve 0; si la otra revierte, inserta y devuelve 1.
     * Esa espera es la que serializa dos solicitudes simultáneas.
     */
    @Modifying
    @Query(value = """
        INSERT INTO solicitudes_idempotentes (principal, operacion, clave, huella, creada_en)
        VALUES (:principal, :operacion, :clave, :huella, :creadaEn)
        ON CONFLICT (principal, operacion, clave) DO NOTHING
        """, nativeQuery = true)
    int reclamar(@Param("principal") String principal, @Param("operacion") String operacion,
                 @Param("clave") String clave, @Param("huella") String huella,
                 @Param("creadaEn") LocalDateTime creadaEn);

    /** Guarda la instantánea de la respuesta en la misma transacción que la reclamación. */
    @Modifying
    @Query(value = """
        UPDATE solicitudes_idempotentes
           SET alumno_id = :alumnoId, respuesta_matricula = :matricula, respuesta_nombre = :nombre,
               respuesta_correo = :correo, respuesta_estatus = :estatus
         WHERE principal = :principal AND operacion = :operacion AND clave = :clave
        """, nativeQuery = true)
    int registrarResultado(@Param("principal") String principal, @Param("operacion") String operacion,
                           @Param("clave") String clave, @Param("alumnoId") Long alumnoId,
                           @Param("matricula") String matricula, @Param("nombre") String nombre,
                           @Param("correo") String correo, @Param("estatus") String estatus);

    Optional<SolicitudIdempotenteEntity> findByPrincipalAndOperacionAndClave(
        String principal, String operacion, String clave);
}
