package cl.duoc.lumina;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

// Ayuda para los tests: verifica que el servicio responda con un error HTTP específico.
public final class Errores {
    private Errores() {
    }

    public static void esperaError(HttpStatus estado, ThrowingCallable accion) {
        assertThatThrownBy(accion)
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode())
                .isEqualTo(estado);
    }
}
