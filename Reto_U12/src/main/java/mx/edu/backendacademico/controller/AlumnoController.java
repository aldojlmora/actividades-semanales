package mx.edu.backendacademico.controller;

// Traduce HTTP a llamadas de aplicación y construye respuestas mediante DTO.

import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import mx.edu.backendacademico.domain.Alumno;
import mx.edu.backendacademico.exception.AlumnoNoEncontradoException;
import mx.edu.backendacademico.dto.ActualizarAlumnoRequest;
import mx.edu.backendacademico.dto.AlumnoMapper;
import mx.edu.backendacademico.dto.AlumnoResponse;
import mx.edu.backendacademico.dto.CrearAlumnoRequest;
import mx.edu.backendacademico.service.AlumnoService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/alumnos")
public class AlumnoController {
    private final AlumnoService service;
    public AlumnoController(AlumnoService service) { this.service = service; }

    // GET consulta sin solicitar cambios de estado de negocio.
    // U12: un usuario con rol ALUMNO sólo recibe los registros de los que es propietario.
    @GetMapping
    public List<AlumnoResponse> listar() {
        var todos = service.listar().stream();
        if (soloAlumno()) {
            String usuario = usuarioActual();
            todos = todos.filter(a -> a.perteneceA(usuario));
        }
        return todos.map(AlumnoMapper::toResponse).toList();
    }

    // GET consulta sin solicitar cambios de estado de negocio.
    // U12: la comprobación de propietario ocurre aquí, después de la caché del servicio.
    // Un registro ajeno se informa como 404 para no revelar que existe.
    @GetMapping("/{id}")
    public AlumnoResponse buscar(@PathVariable Long id) {
        Alumno alumno = service.buscar(id);
        if (soloAlumno() && !alumno.perteneceA(usuarioActual())) {
            throw new AlumnoNoEncontradoException(id);
        }
        return AlumnoMapper.toResponse(alumno);
    }

    // El servicio asigna identidad; ResponseEntity publica 201 y Location.
    @PostMapping
    public ResponseEntity<AlumnoResponse> crear(@RequestBody @Valid CrearAlumnoRequest request) {
        var creado = service.crear(request.matricula(), request.nombre(), request.correo(), request.propietario());
        return ResponseEntity.created(URI.create("/api/v1/alumnos/" + creado.id())).body(AlumnoMapper.toResponse(creado));
    }

    // PUT sustituye todos los campos de la representación editable.
    @PutMapping("/{id}")
    public AlumnoResponse actualizar(@PathVariable Long id, @RequestBody @Valid ActualizarAlumnoRequest request) {
        return AlumnoMapper.toResponse(service.actualizar(id, request.nombre(), request.correo()));
    }

    // DELETE exitoso termina con 204, que no permite cuerpo de respuesta.
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> eliminar(@PathVariable Long id) {
        service.eliminar(id);
        return ResponseEntity.noContent().build();
    }

    private static Authentication autenticacion() {
        return SecurityContextHolder.getContext().getAuthentication();
    }

    private static String usuarioActual() {
        var a = autenticacion();
        return a == null ? null : a.getName();
    }

    // true cuando el usuario autenticado tiene ALUMNO y ningún rol con visión global.
    // SecurityConfig garantiza autenticación en /api/v1/**; sin contexto (pruebas con
    // filtros desactivados) no se restringe.
    private static boolean soloAlumno() {
        var a = autenticacion();
        if (a == null) return false;
        Set<String> roles = a.getAuthorities().stream()
            .map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
        return roles.contains("ROLE_ALUMNO") && !roles.contains("ROLE_DOCENTE") && !roles.contains("ROLE_ADMIN");
    }
}
