package mx.edu.backendacademico.exception;

// La clave de idempotencia no cumple el formato admitido.

public class ClaveIdempotenciaInvalidaException extends RuntimeException {
    public ClaveIdempotenciaInvalidaException() {
        super("Idempotency-Key debe tener de 8 a 100 caracteres: letras, dígitos, punto, guion, guion bajo o dos puntos");
    }
}
