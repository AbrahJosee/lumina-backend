package cl.duoc.lumina.service;

import static cl.duoc.lumina.Errores.esperaError;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cl.duoc.lumina.model.Categoria;
import cl.duoc.lumina.model.Producto;
import cl.duoc.lumina.repository.RepositorioCategorias;
import cl.duoc.lumina.repository.RepositorioProductos;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

// Reglas del catálogo: productos y categorías.
@ExtendWith(MockitoExtension.class)
class CatalogoServiceTest {
    @Mock
    RepositorioProductos productos;
    @Mock
    RepositorioCategorias categorias;

    ProductosService servicioProductos;
    CategoriasService servicioCategorias;

    @BeforeEach
    void preparar() {
        servicioProductos = new ProductosService(productos, categorias);
        servicioCategorias = new CategoriasService(categorias, productos);
    }

    static Producto producto(String codigo, String categoria) {
        Producto p = new Producto();
        p.setCodigo(codigo);
        p.setNombre("Lámpara");
        p.setCategoria(categoria);
        p.setPrecio(1000);
        return p;
    }

    static Categoria categoria(String id) {
        Categoria c = new Categoria();
        c.setId(id);
        c.setNombre("Techo");
        return c;
    }

    @Test
    void productoConCodigoRepetidoResponde409() {
        when(productos.existsById("LMP-001")).thenReturn(true);
        esperaError(HttpStatus.CONFLICT, () -> servicioProductos.crear(producto("LMP-001", "techo")));
    }

    @Test
    void productoConCategoriaInexistenteResponde400() {
        when(categorias.existsById("no-existe")).thenReturn(false);
        esperaError(HttpStatus.BAD_REQUEST, () -> servicioProductos.crear(producto("LMP-099", "no-existe")));
        verify(productos, never()).save(any());
    }

    @Test
    void actualizarRespetaElCodigoDeLaUrl() {
        when(productos.findById("LMP-001")).thenReturn(Optional.of(producto("LMP-001", "techo")));
        when(categorias.existsById("techo")).thenReturn(true);
        when(productos.save(any(Producto.class))).thenAnswer(i -> i.getArgument(0));

        Producto actualizado = servicioProductos.actualizar("LMP-001", producto("OTRO-CODIGO", "techo"));

        assertThat(actualizado.getCodigo()).isEqualTo("LMP-001");
    }

    @Test
    void productoInexistenteResponde404() {
        when(productos.findById("X")).thenReturn(Optional.empty());
        esperaError(HttpStatus.NOT_FOUND, () -> servicioProductos.obtener("X"));
    }

    @Test
    void categoriaConProductosNoSeElimina() {
        when(categorias.findById("techo")).thenReturn(Optional.of(categoria("techo")));
        when(productos.existsByCategoria("techo")).thenReturn(true);

        esperaError(HttpStatus.CONFLICT, () -> servicioCategorias.eliminar("techo"));
        verify(categorias, never()).deleteById(any());
    }

    @Test
    void categoriaRepetidaResponde409() {
        when(categorias.existsById("techo")).thenReturn(true);
        esperaError(HttpStatus.CONFLICT, () -> servicioCategorias.crear(categoria("techo")));
    }
}
