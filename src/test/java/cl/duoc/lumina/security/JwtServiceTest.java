package cl.duoc.lumina.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cl.duoc.lumina.model.Usuario;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

class JwtServiceTest {
    static final String SECRETO = "clave-de-pruebas-con-mas-de-32-caracteres-123456";

    static Usuario admin() {
        Usuario u = new Usuario();
        u.setCorreo("admin@duoc.cl");
        u.setTipoUsuario("administrador");
        u.setRefreshId("id-refresh");
        return u;
    }

    @Test
    void secretoCortoNoArranca() {
        assertThatThrownBy(() -> new JwtService("corto", 15, 7)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void accessTokenLlevaCorreoYRol() {
        JwtService jwt = new JwtService(SECRETO, 15, 7);
        Claims claims = jwt.leer(jwt.generarAccess(admin()), "access");
        assertThat(claims.getSubject()).isEqualTo("admin@duoc.cl");
        assertThat(claims.get("rol")).isEqualTo("administrador");
    }

    @Test
    void refreshNoSirveComoAccess() {
        JwtService jwt = new JwtService(SECRETO, 15, 7);
        String refresh = jwt.generarRefresh(admin());
        assertThatThrownBy(() -> jwt.leer(refresh, "access")).isInstanceOf(JwtException.class);
    }

    @Test
    void tokenAlteradoSeRechaza() {
        JwtService jwt = new JwtService(SECRETO, 15, 7);
        String token = jwt.generarAccess(admin());
        // Se cambia un carácter de la firma (última parte del token).
        char ultimo = token.charAt(token.length() - 1);
        String alterado = token.substring(0, token.length() - 1) + (ultimo == 'A' ? 'B' : 'A');
        assertThatThrownBy(() -> jwt.leer(alterado, "access")).isInstanceOf(JwtException.class);
    }

    @Test
    void tokenFirmadoConOtraClaveSeRechaza() {
        JwtService nuestro = new JwtService(SECRETO, 15, 7);
        JwtService ajeno = new JwtService("otra-clave-distinta-tambien-de-mas-de-32-chars", 15, 7);
        assertThatThrownBy(() -> nuestro.leer(ajeno.generarAccess(admin()), "access")).isInstanceOf(JwtException.class);
    }

    @Test
    void tokenVencidoSeRechaza() {
        // Duración negativa: el token nace vencido.
        JwtService jwt = new JwtService(SECRETO, -1, 7);
        String token = jwt.generarAccess(admin());
        assertThatThrownBy(() -> jwt.leer(token, "access")).isInstanceOf(JwtException.class);
    }
}
