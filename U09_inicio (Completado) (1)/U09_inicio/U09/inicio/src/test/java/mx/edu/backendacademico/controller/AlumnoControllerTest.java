package mx.edu.backendacademico.controller;

import mx.edu.backendacademico.domain.Alumno;
import mx.edu.backendacademico.domain.EstatusAlumno;
import mx.edu.backendacademico.service.AlumnoService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.springframework.http.MediaType;

import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;

@WebMvcTest(AlumnoController.class)
@AutoConfigureMockMvc(addFilters=false)
class AlumnoControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean AlumnoService service;
    @Test void listarDevuelveJson() throws Exception {
        when(service.listar()).thenReturn(List.of(new Alumno(1L,"A1","Ada","ada@u.mx",EstatusAlumno.ACTIVO)));
        mvc.perform(get("/api/v1/alumnos")).andExpect(status().isOk()).andExpect(jsonPath("$[0].matricula").value("A1"));
    }
    @Test void rechazaUnContratoInvalido() throws Exception {
        // La validación se ejecuta antes de invocar al servicio.
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/alumnos")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"matricula\":\"\",\"nombre\":\"A\",\"correo\":\"incorrecto\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("DATOS_INVALIDOS"));
        org.mockito.Mockito.verifyNoInteractions(service);
    }

    @Test
    void crearDevuelve201YLocationCorrecto() throws Exception {
        var alumno = new Alumno(
                10L, "U09-10", "Ada", "ada@u.mx", EstatusAlumno.ACTIVO
        );

        when(service.crear("U09-10", "Ada", "ada@u.mx"))
                .thenReturn(alumno);

        mvc.perform(post("/api/v1/alumnos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {
                                "matricula": "U09-10",
                                "nombre": "Ada",
                                "correo": "ada@u.mx"
                            }
                            """))
                .andExpect(status().isCreated())
                .andExpect(header().string(
                        "Location", "/api/v1/alumnos/10"
                ))
                .andExpect(jsonPath("$.matricula").value("U09-10"))
                .andExpect(jsonPath("$.nombre").value("Ada"));

        verify(service).crear("U09-10", "Ada", "ada@u.mx");
    }

}