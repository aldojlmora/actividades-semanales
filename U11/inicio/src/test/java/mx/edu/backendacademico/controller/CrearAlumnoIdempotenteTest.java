package mx.edu.backendacademico.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;
import mx.edu.backendacademico.domain.Alumno;
import mx.edu.backendacademico.domain.EstatusAlumno;
import mx.edu.backendacademico.repository.jpa.AlumnoEntity;
import mx.edu.backendacademico.repository.jpa.AlumnoSpringDataRepository;
import mx.edu.backendacademico.repository.jpa.SolicitudIdempotenteRepository;
import mx.edu.backendacademico.service.CreacionIdempotenteAlumnoService;
import mx.edu.backendacademico.service.HuellaSolicitud;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Contrato de la creación idempotente de alumnos, escrito ANTES de la implementación.
 * Corre contra PostgreSQL real: la garantía depende de la restricción UNIQUE y del
 * bloqueo de la base, algo que un doble en memoria no puede demostrar.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class CrearAlumnoIdempotenteTest {
    private static final String ENCABEZADO = "Idempotency-Key";
    private static final String REPETIDA = "Idempotency-Replayed";

    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired MockMvc mvc;
    @Autowired AlumnoSpringDataRepository alumnos;
    @Autowired SolicitudIdempotenteRepository solicitudes;
    @Autowired CreacionIdempotenteAlumnoService servicio;
    @Autowired TransactionTemplate transacciones;

    // ---------------------------------------------------------------- PRUEBA 1
    @RepeatedTest(10)
    void dosSolicitudesSimultaneasConLaMismaClaveCreanUnSoloAlumno() throws Exception {
        String clave = UUID.randomUUID().toString();
        String matricula = nuevaMatricula();
        String cuerpo = json(matricula, "Ada Lovelace", "ada@u.mx");

        List<MvcResult> r = enviarSimultaneas(clave, "docente", cuerpo, cuerpo);

        // Las dos reciben el mismo resultado: 201 sobre el mismo alumno.
        assertEquals(201, r.get(0).getResponse().getStatus());
        assertEquals(201, r.get(1).getResponse().getStatus());
        assertEquals(idDe(r.get(0)), idDe(r.get(1)));
        assertEquals(r.get(0).getResponse().getHeader("Location"), r.get(1).getResponse().getHeader("Location"));
        // Exactamente una ejecutó el caso de uso; la otra fue una repetición.
        long repeticiones = r.stream().filter(x -> "true".equals(x.getResponse().getHeader(REPETIDA))).count();
        assertEquals(1, repeticiones);
        // Efectos reales: un alumno y una sola clave registrada.
        assertEquals(1, contarAlumnos(matricula));
        assertTrue(solicitudes.findByPrincipalAndOperacionAndClave("docente", "CREAR_ALUMNO", clave).isPresent());
    }

    // ---------------------------------------------------------------- PRUEBA 2
    @RepeatedTest(10)
    void mismaClaveConDistintoContenidoAceptaUnaSolaYRechazaLaOtra() throws Exception {
        String clave = UUID.randomUUID().toString();
        String matriculaA = nuevaMatricula();
        String matriculaB = nuevaMatricula();

        List<MvcResult> r = enviarSimultaneas(clave, "docente",
            json(matriculaA, "Ada Lovelace", "ada@u.mx"),
            json(matriculaB, "Emmy Noether", "emmy@u.mx"));

        List<Integer> estatus = r.stream().map(x -> x.getResponse().getStatus()).sorted().toList();
        assertEquals(List.of(201, 422), estatus);
        MvcResult aceptada = r.stream().filter(x -> x.getResponse().getStatus() == 201).findFirst().orElseThrow();
        MvcResult rechazada = r.stream().filter(x -> x.getResponse().getStatus() == 422).findFirst().orElseThrow();
        assertEquals("CLAVE_IDEMPOTENCIA_REUTILIZADA", campo(rechazada, "$.codigo"));
        // Sólo uno de los dos contenidos llegó a persistirse.
        assertEquals(1, contarAlumnos(matriculaA) + contarAlumnos(matriculaB));
        assertEquals(1, contarAlumnos(campo(aceptada, "$.matricula")));
    }

    // ---------------------------------------------------------------- PRUEBA 3
    @Test
    void laSegundaSolicitudEsperaAQueLaPrimeraConfirme() throws Exception {
        // Prueba determinista del solapamiento: la primera transacción retiene la clave
        // sin confirmar; la segunda debe bloquearse y luego ver el resultado confirmado.
        String clave = UUID.randomUUID().toString();
        String matricula = nuevaMatricula();
        var reclamada = new CountDownLatch(1);
        var confirmar = new CountDownLatch(1);
        var idCreado = new AtomicLong();

        try (var pool = Executors.newFixedThreadPool(2)) {
            Future<?> primera = pool.submit(() -> transacciones.executeWithoutResult(tx -> {
                String huella = HuellaSolicitud.deCrearAlumno(matricula, "Ada Lovelace", "ada@u.mx");
                assertEquals(1, solicitudes.reclamar("docente", "CREAR_ALUMNO", clave, huella, LocalDateTime.now()));
                var alumno = alumnos.saveAndFlush(new AlumnoEntity(
                    new Alumno(null, matricula, "Ada Lovelace", "ada@u.mx", EstatusAlumno.ACTIVO)));
                idCreado.set(alumno.getId());
                solicitudes.registrarResultado("docente", "CREAR_ALUMNO", clave, alumno.getId(),
                    matricula, "Ada Lovelace", "ada@u.mx", "ACTIVO");
                reclamada.countDown();
                esperar(confirmar);   // la transacción sigue abierta aquí
            }));
            assertTrue(reclamada.await(10, TimeUnit.SECONDS));

            Future<CreacionIdempotenteAlumnoService.Resultado> segunda = pool.submit(
                () -> servicio.crear("docente", clave, matricula, "Ada Lovelace", "ada@u.mx"));
            // Sigue esperando: la clave está reclamada y todavía no confirmada.
            assertThrows(TimeoutException.class, () -> segunda.get(700, TimeUnit.MILLISECONDS));

            confirmar.countDown();
            primera.get(10, TimeUnit.SECONDS);
            var resultado = segunda.get(10, TimeUnit.SECONDS);
            assertTrue(resultado.repetida());
            assertEquals(idCreado.get(), resultado.alumno().id());
            assertEquals(1, contarAlumnos(matricula));
        }
    }

    // ---------------------------------------------------------------- PRUEBA 4
    @Test
    void repetirDespuesDeConfirmarDevuelveLaRespuestaOriginal() throws Exception {
        String clave = UUID.randomUUID().toString();
        String matricula = nuevaMatricula();
        String cuerpo = json(matricula, "Ada Lovelace", "ada@u.mx");

        MvcResult primera = mvc.perform(crear(clave, "docente", cuerpo))
            .andExpect(status().isCreated()).andExpect(header().string(REPETIDA, "false")).andReturn();
        MvcResult repeticion = mvc.perform(crear(clave, "docente", cuerpo))
            .andExpect(status().isCreated()).andExpect(header().string(REPETIDA, "true")).andReturn();
        assertEquals(cuerpoDe(primera), cuerpoDe(repeticion));
        assertEquals(primera.getResponse().getHeader("Location"), repeticion.getResponse().getHeader("Location"));
        assertEquals(1, contarAlumnos(matricula));

        // Aunque el alumno cambie después, la repetición devuelve la respuesta original.
        mvc.perform(put("/api/v1/alumnos/" + idDe(primera))
                .with(httpBasic("docente", "docente123")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"nombre\":\"Ada Byron\",\"correo\":\"ada.byron@u.mx\"}"))
            .andExpect(status().isOk());
        MvcResult tardia = mvc.perform(crear(clave, "docente", cuerpo))
            .andExpect(status().isCreated()).andReturn();
        assertEquals(cuerpoDe(primera), cuerpoDe(tardia));
    }

    // ---------------------------------------------------------------- PRUEBA 5
    @Test
    void unaFallaDeNegocioNoConsumeLaClave() throws Exception {
        String clave = UUID.randomUUID().toString();
        String ocupada = nuevaMatricula();
        alumnos.saveAndFlush(new AlumnoEntity(new Alumno(null, ocupada, "Preexistente", "p@u.mx", EstatusAlumno.ACTIVO)));

        mvc.perform(crear(clave, "docente", json(ocupada, "Ada Lovelace", "ada@u.mx")))
            .andExpect(status().isConflict());
        // La transacción revirtió también la reclamación de la clave.
        assertTrue(solicitudes.findByPrincipalAndOperacionAndClave("docente", "CREAR_ALUMNO", clave).isEmpty());

        mvc.perform(crear(clave, "docente", json(nuevaMatricula(), "Ada Lovelace", "ada@u.mx")))
            .andExpect(status().isCreated());
    }

    // ---------------------------------------------------------------- PRUEBA 6
    @Test
    void laClaveSeAislaPorUsuario() throws Exception {
        String clave = UUID.randomUUID().toString();
        mvc.perform(crear(clave, "docente", json(nuevaMatricula(), "Ada Lovelace", "ada@u.mx")))
            .andExpect(status().isCreated()).andExpect(header().string(REPETIDA, "false"));
        mvc.perform(crear(clave, "admin", json(nuevaMatricula(), "Emmy Noether", "emmy@u.mx")))
            .andExpect(status().isCreated()).andExpect(header().string(REPETIDA, "false"));
    }

    // ---------------------------------------------------------------- PRUEBA 7
    @Test
    void rechazaUnaClaveMalFormada() throws Exception {
        MvcResult r = mvc.perform(crear("corta", "docente", json(nuevaMatricula(), "Ada Lovelace", "ada@u.mx")))
            .andExpect(status().isBadRequest()).andReturn();
        assertEquals("CLAVE_IDEMPOTENCIA_INVALIDA", campo(r, "$.codigo"));
    }

    // ------------------------------------------------------------- utilidades
    private MockHttpServletRequestBuilder crear(String clave, String usuario, String cuerpo) {
        String password = usuario + "123";
        return post("/api/v1/alumnos")
            .with(httpBasic(usuario, password)).with(csrf())
            .header(ENCABEZADO, clave)
            .contentType(MediaType.APPLICATION_JSON).content(cuerpo);
    }

    /** Lanza todas las solicitudes a la vez, detrás de una misma senal de arranque. */
    private List<MvcResult> enviarSimultaneas(String clave, String usuario, String... cuerpos) throws Exception {
        var arranque = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(cuerpos.length)) {
            List<Future<MvcResult>> futuros = new ArrayList<>();
            for (String cuerpo : cuerpos) {
                futuros.add(pool.submit(() -> {
                    arranque.await();
                    return mvc.perform(crear(clave, usuario, cuerpo)).andReturn();
                }));
            }
            arranque.countDown();
            List<MvcResult> resultados = new ArrayList<>();
            for (Future<MvcResult> futuro : futuros) resultados.add(futuro.get(30, TimeUnit.SECONDS));
            return resultados;
        }
    }

    private long contarAlumnos(String matricula) {
        return alumnos.findAll().stream().filter(a -> a.toDomain().matricula().equals(matricula)).count();
    }

    private static String nuevaMatricula() {
        return "M" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
    }

    private static String json(String matricula, String nombre, String correo) {
        return "{\"matricula\":\"%s\",\"nombre\":\"%s\",\"correo\":\"%s\"}".formatted(matricula, nombre, correo);
    }

    private static String cuerpoDe(MvcResult r) throws Exception {
        return r.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private static <T> T campo(MvcResult r, String ruta) throws Exception {
        return JsonPath.read(cuerpoDe(r), ruta);
    }

    private static long idDe(MvcResult r) throws Exception {
        return ((Number) campo(r, "$.id")).longValue();
    }

    private static void esperar(CountDownLatch senal) {
        try {
            if (!senal.await(15, TimeUnit.SECONDS)) throw new IllegalStateException("Tiempo agotado");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
