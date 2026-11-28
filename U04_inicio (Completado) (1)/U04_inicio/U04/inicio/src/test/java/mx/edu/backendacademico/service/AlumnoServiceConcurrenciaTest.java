
package mx.edu.backendacademico.service;

import mx.edu.backendacademico.exception.MatriculaDuplicadaException;
import mx.edu.backendacademico.repository.AlumnoRepository;
import mx.edu.backendacademico.repository.AlumnoRepositoryEnMemoria;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AlumnoServiceConcurrenciaTest {

    @Test
    void dosTareasNoDebenGuardarLaMismaMatricula() throws InterruptedException {
        AlumnoRepository repository = new AlumnoRepositoryEnMemoria();
        AlumnoService service = new AlumnoService(repository);

        CountDownLatch preparados = new CountDownLatch(2);
        CountDownLatch inicio = new CountDownLatch(1);
        CountDownLatch terminados = new CountDownLatch(2);

        AtomicInteger registrosGuardados = new AtomicInteger(0);
        AtomicInteger conflictos = new AtomicInteger(0);

        ExecutorService ejecutor = Executors.newFixedThreadPool(2);

        Runnable tarea = () -> {
            preparados.countDown();

            try {
                inicio.await();

                service.crear(
                        "A001",
                        "Alumno de prueba",
                        "alumno@example.com"
                );

                registrosGuardados.incrementAndGet();

            } catch (MatriculaDuplicadaException e) {
                conflictos.incrementAndGet();

            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();

            } finally {
                terminados.countDown();
            }
        };

        try {
            ejecutor.submit(tarea);
            ejecutor.submit(tarea);

            assertTrue(
                    preparados.await(5, TimeUnit.SECONDS),
                    "Las dos tareas debían estar preparadas"
            );

            inicio.countDown();

            assertTrue(
                    terminados.await(5, TimeUnit.SECONDS),
                    "Las dos tareas debían terminar"
            );

            assertEquals(1, registrosGuardados.get());
            assertEquals(1, conflictos.get());
            assertEquals(1, repository.buscarTodos().size());

            System.out.println(
                    "Registros guardados: " + registrosGuardados.get()
            );
            System.out.println(
                    "Conflictos: " + conflictos.get()
            );
            System.out.println(
                    "Total de alumnos: " + repository.buscarTodos().size()
            );

        } finally {
            ejecutor.shutdownNow();
        }
    }
}

