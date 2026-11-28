package mx.edu.backendacademico.exception;

// La clave ya se usó con otro contenido: repetirla sería ambiguo, así que se rechaza.

public class ClaveIdempotenciaReutilizadaException extends RuntimeException {
    public ClaveIdempotenciaReutilizadaException() {
        super("La clave de idempotencia ya se usó con un contenido distinto");
    }
}
