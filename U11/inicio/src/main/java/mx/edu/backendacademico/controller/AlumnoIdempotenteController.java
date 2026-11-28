package mx.edu.backendacademico.controller;

// Atiende POST /api/v1/alumnos cuando la solicitud trae Idempotency-Key.
// Sin ese encabezado sigue atendiendo AlumnoController, con su comportamiento original.

import jakarta.validation.Valid;
import java.net.URI;
import java.security.Principal;
import mx.edu.backendacademico.dto.AlumnoMapper;
import mx.edu.backendacademico.dto.AlumnoResponse;
import mx.edu.backendacademico.dto.CrearAlumnoRequest;
import mx.edu.backendacademico.service.CreacionIdempotenteAlumnoService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/alumnos")
public class AlumnoIdempotenteController {
    static final String ENCABEZADO_CLAVE = "Idempotency-Key";
    static final String ENCABEZADO_REPETIDA = "Idempotency-Replayed";

    private final CreacionIdempotenteAlumnoService service;

    public AlumnoIdempotenteController(CreacionIdempotenteAlumnoService service) {
        this.service = service;
    }

    // La condición headers hace que este método sólo compita cuando la clave está presente.
    @PostMapping(headers = ENCABEZADO_CLAVE)
    public ResponseEntity<AlumnoResponse> crear(@RequestHeader(ENCABEZADO_CLAVE) String clave,
                                                @RequestBody @Valid CrearAlumnoRequest request,
                                                Principal usuario) {
        var resultado = service.crear(usuario.getName(), clave,
            request.matricula(), request.nombre(), request.correo());
        // Misma respuesta 201 y misma Location tanto en la primera ejecución como en la repetición.
        return ResponseEntity.created(URI.create("/api/v1/alumnos/" + resultado.alumno().id()))
            .header(ENCABEZADO_REPETIDA, String.valueOf(resultado.repetida()))
            .body(AlumnoMapper.toResponse(resultado.alumno()));
    }
}
