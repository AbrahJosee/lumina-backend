package cl.duoc.lumina.service;

import static cl.duoc.lumina.Errores.esperaError;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cl.duoc.lumina.model.Usuario;
import cl.duoc.lumina.repository.RepositorioUsuarios;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class UsuariosServiceTest {
    @Mock
    RepositorioUsuarios repositorio;

    PasswordEncoder encoder = new BCryptPasswordEncoder(4); // costo bajo: los tests corren rápido
    UsuariosService servicio;

    @BeforeEach
    void preparar() {
        servicio = new UsuariosService(repositorio, encoder);
    }

    static Usuario usuario(String correo, String perfil) {
        Usuario u = new Usuario();
        u.setId("u1");
        u.setNombre("Test");
        u.setCorreo(correo);
        u.setTipoUsuario(perfil);
        u.setRun("199608584");
        u.setRefreshId("refresh-vigente");
        return u;
    }

    @Test
    void crearGuardaLaContrasenaEncriptada() {
        Usuario nuevo = usuario("nuevo@gmail.com", "cliente");
        nuevo.setPassword("clave123");
        when(repositorio.save(any(Usuario.class))).thenAnswer(i -> i.getArgument(0));

        Usuario guardado = servicio.crear(nuevo);

        assertThat(guardado.getPassword()).isNotEqualTo("clave123").startsWith("$2");
        assertThat(encoder.matches("clave123", guardado.getPassword())).isTrue();
    }

    @Test
    void crearConCorreoRepetidoResponde409() {
        Usuario nuevo = usuario("ya@gmail.com", "cliente");
        nuevo.setPassword("clave123");
        when(repositorio.existsByCorreoIgnoreCase("ya@gmail.com")).thenReturn(true);
        esperaError(HttpStatus.CONFLICT, () -> servicio.crear(nuevo));
    }

    @Test
    void crearConRunRepetidoResponde409() {
        Usuario nuevo = usuario("nuevo@gmail.com", "cliente");
        nuevo.setPassword("clave123");
        when(repositorio.existsByRun("199608584")).thenReturn(true);
        esperaError(HttpStatus.CONFLICT, () -> servicio.crear(nuevo));
    }

    @Test
    void contrasenaFueraDeRangoResponde400() {
        Usuario nuevo = usuario("nuevo@gmail.com", "cliente");
        nuevo.setPassword("123");
        esperaError(HttpStatus.BAD_REQUEST, () -> servicio.crear(nuevo));
    }

    @Test
    void actualizarConRunDeOtroUsuarioResponde409() {
        when(repositorio.findById("u1")).thenReturn(Optional.of(usuario("a@gmail.com", "cliente")));
        when(repositorio.existsByRun("111111111")).thenReturn(true);
        Usuario datos = usuario("a@gmail.com", "cliente");
        datos.setRun("111111111");

        esperaError(HttpStatus.CONFLICT, () -> servicio.actualizar("u1", datos, "admin@duoc.cl"));
    }

    @Test
    void administradorNoPuedeCambiarSuPropioPerfil() {
        when(repositorio.findById("u1")).thenReturn(Optional.of(usuario("admin@duoc.cl", "administrador")));
        esperaError(HttpStatus.CONFLICT,
                () -> servicio.actualizar("u1", usuario("admin@duoc.cl", "cliente"), "admin@duoc.cl"));
    }

    @Test
    void cambiarElPerfilInvalidaElRefreshToken() {
        when(repositorio.findById("u1")).thenReturn(Optional.of(usuario("v@duoc.cl", "cliente")));
        when(repositorio.save(any(Usuario.class))).thenAnswer(i -> i.getArgument(0));

        Usuario actualizado = servicio.actualizar("u1", usuario("v@duoc.cl", "vendedor"), "admin@duoc.cl");

        assertThat(actualizado.getTipoUsuario()).isEqualTo("vendedor");
        assertThat(actualizado.getRefreshId()).isNull();
    }

    @Test
    void actualizarSinPasswordMantieneLaActual() {
        Usuario actual = usuario("a@gmail.com", "cliente");
        actual.setPassword("hash-anterior");
        when(repositorio.findById("u1")).thenReturn(Optional.of(actual));
        when(repositorio.save(any(Usuario.class))).thenAnswer(i -> i.getArgument(0));

        Usuario actualizado = servicio.actualizar("u1", usuario("a@gmail.com", "cliente"), "admin@duoc.cl");

        assertThat(actualizado.getPassword()).isEqualTo("hash-anterior");
        assertThat(actualizado.getRefreshId()).isEqualTo("refresh-vigente");
    }

    @Test
    void noSePuedeEliminarASiMismo() {
        when(repositorio.findById("u1")).thenReturn(Optional.of(usuario("admin@duoc.cl", "administrador")));
        esperaError(HttpStatus.CONFLICT, () -> servicio.eliminar("u1", "ADMIN@duoc.cl"));
        verify(repositorio, never()).delete(any());
    }
}
