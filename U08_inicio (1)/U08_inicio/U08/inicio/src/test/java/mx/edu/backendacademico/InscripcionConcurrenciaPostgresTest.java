
package mx.edu.backendacademico;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import mx.edu.backendacademico.domain.Alumno;
import mx.edu.backendacademico.domain.EstatusAlumno;
import mx.edu.backendacademico.exception.OperacionAcademicaException;
import mx.edu.backendacademico.repository.jpa.AlumnoEntity;
import mx.edu.backendacademico.repository.jpa.AlumnoSpringDataRepository;
import mx.edu.backendacademico.repository.jpa.InscripcionRepository;
import mx.edu.backendacademico.repository.jpa.MateriaEntity;
import mx.edu.backendacademico.repository.jpa.MateriaRepository;
import mx.edu.backendacademico.service.InscripcionService;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:postgresql://localhost:5432/academico_u08",
    "spring.datasource.username=academico",
    "spring.datasource.password=academico",
    "spring.flyway.enabled=false",
    "spring.jpa.hibernate.ddl-auto=validate"
})
class InscripcionConcurrenciaPostgresTest {

    @Autowired
    private AlumnoSpringDataRepository alumnos;

    @Autowired
    private MateriaRepository materias;

    @Autowired
    private InscripcionRepository inscripciones;

    @Autowired
    private InscripcionService servicio;

    @Test
    void dosAlumnosCompitenPorUnSoloCupo() throws Exception {

        // Se generan identificadores únicos para evitar duplicados.
        String sufijo = UUID.randomUUID().toString()
                .replace("-", "").substring(0, 12).toUpperCase();

        // Se crean dos alumnos activos.
        AlumnoEntity alumno1 = alumnos.saveAndFlush(
                new AlumnoEntity(new Alumno(
                        null, "CONC" + sufijo, "Alumno Concurrente 1",
                        "concurrente1" + sufijo + "@test.mx",
                        EstatusAlumno.ACTIVO
                ))
        );

        AlumnoEntity alumno2 = alumnos.saveAndFlush(
                new AlumnoEntity(new Alumno(
                        null, "PRUE" + sufijo, "Alumno Concurrente 2",
                        "concurrente2" + sufijo + "@test.mx",
                        EstatusAlumno.ACTIVO
                ))
        );

        // La materia solamente tiene un lugar disponible.
        MateriaEntity materia = materias.saveAndFlush(
                new MateriaEntity(
                        "CONC-" + sufijo,
                        "Materia de prueba concurrente",
                        5,
                        1
                )
        );

        // Las dos tareas esperan hasta recibir la señal de inicio.
        CountDownLatch listos = new CountDownLatch(2);
        CountDownLatch iniciar = new CountDownLatch(1);

        ExecutorService ejecutor = Executors.newFixedThreadPool(2);

        try {
            Future<Long> tarea1 = ejecutor.submit(() -> {
                listos.countDown();
                iniciar.await();
                return servicio.inscribir(alumno1.getId(), materia.getId());
            });

            Future<Long> tarea2 = ejecutor.submit(() -> {
                listos.countDown();
                iniciar.await();
                return servicio.inscribir(alumno2.getId(), materia.getId());
            });

            // Se espera a que ambas tareas estén preparadas.
            assertTrue(listos.await(10, TimeUnit.SECONDS));

            // Las dos tareas reciben la señal para comenzar.
            iniciar.countDown();

            int exitosas = 0;
            int rechazadas = 0;

            for (Future<Long> tarea : List.of(tarea1, tarea2)) {
                try {
                    Long idInscripcion = tarea.get(20, TimeUnit.SECONDS);
                    assertNotNull(idInscripcion);
                    exitosas++;

                } catch (ExecutionException error) {
                    Throwable causa = error.getCause();

                    OperacionAcademicaException excepcion =
                            assertInstanceOf(
                                    OperacionAcademicaException.class,
                                    causa
                            );

                    assertEquals("SIN_CUPO", excepcion.getCodigo());
                    rechazadas++;
                }
            }

            // Solamente una de las dos inscripciones debe existir.
            assertEquals(1, exitosas);
            assertEquals(1, rechazadas);
            assertEquals(1, inscripciones.countByMateriaId(materia.getId()));

        } finally {
            iniciar.countDown();
            ejecutor.shutdownNow();
            ejecutor.awaitTermination(5, TimeUnit.SECONDS);
        }
    }
}
