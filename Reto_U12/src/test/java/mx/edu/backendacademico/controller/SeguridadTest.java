package mx.edu.backendacademico.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import java.util.List;
import mx.edu.backendacademico.config.SecurityConfig;
import mx.edu.backendacademico.domain.*;
import mx.edu.backendacademico.service.AlumnoService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(AlumnoController.class)
@Import(SecurityConfig.class)
class SeguridadTest {
    @Autowired MockMvc mvc;
    @MockitoBean AlumnoService service;
    private static final String DATOS = """
        {"matricula":"S1","nombre":"Ada","correo":"ada@u.mx"}
        """;

    @Test void sinCredencialesRecibe401() throws Exception {
        mvc.perform(get("/api/v1/alumnos")).andExpect(status().isUnauthorized());
    }

    @Test void alumnoNoPuedeCrearAunqueTengaCsrf() throws Exception {
        // Token correcto: el 403 de esta prueba se debe al rol.
        mvc.perform(post("/api/v1/alumnos").with(httpBasic("alumno", "alumno123"))
            .with(csrf()).contentType(MediaType.APPLICATION_JSON).content(DATOS))
            .andExpect(status().isForbidden());
    }

    @Test void docenteSinCsrfRecibe403() throws Exception {
        // Rol correcto: esta vez falta la protección de origen de la operación.
        mvc.perform(post("/api/v1/alumnos").with(httpBasic("docente", "docente123"))
            .contentType(MediaType.APPLICATION_JSON).content(DATOS))
            .andExpect(status().isForbidden());
    }

    @Test void docenteConCsrfPuedeCrear() throws Exception {
        when(service.crear(anyString(), anyString(), anyString(), any())).thenReturn(
            new Alumno(1L, "S1", "Ada", "ada@u.mx", EstatusAlumno.ACTIVO));
        mvc.perform(post("/api/v1/alumnos").with(httpBasic("docente", "docente123"))
            .with(csrf()).contentType(MediaType.APPLICATION_JSON).content(DATOS))
            .andExpect(status().isCreated());
    }

    // ---- U12: acceso por propietario ----
    private static Alumno de(long id, String matricula, String propietario) {
        return new Alumno(id, matricula, "Nombre " + matricula, matricula.toLowerCase() + "@u.mx",
            EstatusAlumno.ACTIVO, propietario);
    }

    @Test void alumnoConsultaSuPropioRegistro() throws Exception {
        when(service.buscar(1L)).thenReturn(de(1L, "P1", "alumno"));
        mvc.perform(get("/api/v1/alumnos/1").with(httpBasic("alumno", "alumno123")))
            .andExpect(status().isOk());
    }

    @Test void alumnoNoVeRegistroAjenoYRecibe404() throws Exception {
        when(service.buscar(2L)).thenReturn(de(2L, "P2", "otra-persona"));
        mvc.perform(get("/api/v1/alumnos/2").with(httpBasic("alumno", "alumno123")))
            .andExpect(status().isNotFound());
    }

    @Test void alumnoNoVeRegistroSinPropietario() throws Exception {
        when(service.buscar(3L)).thenReturn(de(3L, "P3", null));
        mvc.perform(get("/api/v1/alumnos/3").with(httpBasic("alumno", "alumno123")))
            .andExpect(status().isNotFound());
    }

    @Test void docenteConsultaRegistroDeCualquierPropietario() throws Exception {
        when(service.buscar(2L)).thenReturn(de(2L, "P2", "otra-persona"));
        mvc.perform(get("/api/v1/alumnos/2").with(httpBasic("docente", "docente123")))
            .andExpect(status().isOk());
    }

    @Test void alumnoSoloListaLoSuyo() throws Exception {
        when(service.listar()).thenReturn(List.of(
            de(1L, "P1", "alumno"), de(2L, "P2", "otra-persona"), de(3L, "P3", null)));
        mvc.perform(get("/api/v1/alumnos").with(httpBasic("alumno", "alumno123")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].matricula").value("P1"));
    }

    @Test void docenteListaTodos() throws Exception {
        when(service.listar()).thenReturn(List.of(
            de(1L, "P1", "alumno"), de(2L, "P2", "otra-persona")));
        mvc.perform(get("/api/v1/alumnos").with(httpBasic("docente", "docente123")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(2));
    }
}
