package cl.duoc.lumina.service;

import static cl.duoc.lumina.Errores.esperaError;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cl.duoc.lumina.model.Usuario;
import cl.duoc.lumina.repository.RepositorioUsuarios;
import cl.duoc.lumina.security.JwtService;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {
    static final String SECRETO = "clave-de-pruebas-con-mas-de-32-caracteres-123456";

    @Mock
    RepositorioUsuarios repositorio;
    @Mock
    UsuariosService usuarios;

    PasswordEncoder encoder = new BCryptPasswordEncoder(4);
    JwtService jwt = new JwtService(SECRETO, 15, 7);
    AuthService servicio;

    @BeforeEach
    void preparar() {
        servicio = new AuthService(repositorio, usuarios, encoder, jwt);
    }

    Usuario cliente() {
        Usuario u = new Usuario();
        u.setCorreo("camila@gmail.com");
        u.setTipoUsuario("cliente");
        u.setPassword(encoder.encode("cliente123"));
        return u;
    }

    @Test
    void loginCorrectoEntregaTokensYGuardaElRefresh() {
        Usuario u = cliente();
        when(repositorio.findByCorreoIgnoreCase("camila@gmail.com")).thenReturn(Optional.of(u));

        AuthService.Sesion sesion = servicio.login(new AuthService.Login("camila@gmail.com", "cliente123"));

        assertThat(sesion.accessToken()).isNotBlank();
        assertThat(sesion.refreshToken()).isNotBlank();
        assertThat(jwt.leer(sesion.accessToken(), "access").get("rol")).isEqualTo("cliente");
        // El id del refresh queda guardado en el usuario para poder invalidarlo.
        assertThat(u.getRefreshId()).isEqualTo(jwt.leer(sesion.refreshToken(), "refresh").getId());
        verify(repositorio).save(u);
    }

    @Test
    void passwordIncorrectaResponde401() {
        when(repositorio.findByCorreoIgnoreCase("camila@gmail.com")).thenReturn(Optional.of(cliente()));
        esperaError(HttpStatus.UNAUTHORIZED, () -> servicio.login(new AuthService.Login("camila@gmail.com", "otra")));
    }

    @Test
    void correoInexistenteResponde401ConElMismoMensaje() {
        when(repositorio.findByCorreoIgnoreCase("nadie@gmail.com")).thenReturn(Optional.empty());
        esperaError(HttpStatus.UNAUTHORIZED, () -> servicio.login(new AuthService.Login("nadie@gmail.com", "x")));
    }

    @Test
    void refreshYaUsadoNoSirve() {
        Usuario u = cliente();
        when(repositorio.findByCorreoIgnoreCase("camila@gmail.com")).thenReturn(Optional.of(u));
        AuthService.Sesion primera = servicio.login(new AuthService.Login("camila@gmail.com", "cliente123"));

        // Renovar rota el refresh: el anterior queda inválido.
        AuthService.Sesion segunda = servicio.renovar(primera.refreshToken());
        assertThat(segunda.refreshToken()).isNotEqualTo(primera.refreshToken());

        esperaError(HttpStatus.UNAUTHORIZED, () -> servicio.renovar(primera.refreshToken()));
    }

    @Test
    void accessTokenNoSirveComoRefresh() {
        Usuario u = cliente();
        when(repositorio.findByCorreoIgnoreCase("camila@gmail.com")).thenReturn(Optional.of(u));
        AuthService.Sesion sesion = servicio.login(new AuthService.Login("camila@gmail.com", "cliente123"));

        esperaError(HttpStatus.UNAUTHORIZED, () -> servicio.renovar(sesion.accessToken()));
    }

    @Test
    void logoutBorraElRefresh() {
        Usuario u = cliente();
        u.setRefreshId("vigente");
        when(repositorio.findByCorreoIgnoreCase("camila@gmail.com")).thenReturn(Optional.of(u));

        servicio.logout("camila@gmail.com");

        assertThat(u.getRefreshId()).isNull();
    }

    @Test
    void registroRechazaDominiosNoPermitidos() {
        esperaError(HttpStatus.BAD_REQUEST, () -> servicio.registrar(
                new AuthService.Registro("Ana", "ana@hotmail.com", "clave1", "RM", "Santiago", "Calle 1")));
        verify(usuarios, never()).crear(any());
    }

    @Test
    void registroSiempreCreaClientesYRecortaElCorreo() {
        when(usuarios.crear(any(Usuario.class))).thenAnswer(i -> i.getArgument(0));

        servicio.registrar(new AuthService.Registro("Ana", " ana@gmail.com ", "clave1", "RM", "Santiago", "Calle 1"));

        ArgumentCaptor<Usuario> captor = ArgumentCaptor.forClass(Usuario.class);
        verify(usuarios).crear(captor.capture());
        assertThat(captor.getValue().getTipoUsuario()).isEqualTo("cliente");
        assertThat(captor.getValue().getCorreo()).isEqualTo("ana@gmail.com");
    }
}
