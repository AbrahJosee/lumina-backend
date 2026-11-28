package cl.duoc.lumina.service;

import static cl.duoc.lumina.Errores.esperaError;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cl.duoc.lumina.model.Orden;
import cl.duoc.lumina.model.Producto;
import cl.duoc.lumina.repository.RepositorioOrdenes;
import cl.duoc.lumina.repository.RepositorioProductos;
import com.mongodb.client.result.UpdateResult;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;

@ExtendWith(MockitoExtension.class)
class OrdenesServiceTest {
    @Mock
    RepositorioOrdenes ordenes;
    @Mock
    RepositorioProductos productos;
    @Mock
    MongoTemplate mongo;

    OrdenesService servicio;

    static final UpdateResult MODIFICADO = UpdateResult.acknowledged(1, 1L, null);
    static final UpdateResult SIN_CAMBIOS = UpdateResult.acknowledged(0, 0L, null);

    @BeforeEach
    void preparar() {
        servicio = new OrdenesService(ordenes, productos, mongo);
    }

    static Producto producto(String codigo, String nombre, int precio, int stock) {
        Producto p = new Producto();
        p.setCodigo(codigo);
        p.setNombre(nombre);
        p.setPrecio(precio);
        p.setStock(stock);
        return p;
    }

    static Orden orden(String estado) {
        Orden.Item item = new Orden.Item();
        item.setCodigo("LMP-001");
        item.setCantidad(2);
        Orden o = new Orden();
        o.setId("o1");
        o.setEstado(estado);
        o.setItems(List.of(item));
        return o;
    }

    @Test
    void carritoVacioResponde400() {
        esperaError(HttpStatus.BAD_REQUEST, () -> servicio.crear("a@gmail.com", List.of()));
        esperaError(HttpStatus.BAD_REQUEST, () -> servicio.crear("a@gmail.com", null));
    }

    @Test
    void cantidadMenorAUnoResponde400() {
        esperaError(HttpStatus.BAD_REQUEST,
                () -> servicio.crear("a@gmail.com", List.of(new OrdenesService.ItemPedido("LMP-001", 0))));
    }

    @Test
    void itemSinCodigoResponde400() {
        esperaError(HttpStatus.BAD_REQUEST,
                () -> servicio.crear("a@gmail.com", List.of(new OrdenesService.ItemPedido(null, 1))));
    }

    @Test
    void productoInexistenteResponde400() {
        when(productos.findById("NO-EXISTE")).thenReturn(Optional.empty());
        esperaError(HttpStatus.BAD_REQUEST,
                () -> servicio.crear("a@gmail.com", List.of(new OrdenesService.ItemPedido("NO-EXISTE", 1))));
    }

    @Test
    void calculaElTotalConPreciosDeLaBaseYSumaRepetidos() {
        when(productos.findById("LMP-001")).thenReturn(Optional.of(producto("LMP-001", "Nordic", 10000, 10)));
        when(productos.findById("LMP-002")).thenReturn(Optional.of(producto("LMP-002", "Cristal", 5000, 10)));
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(Producto.class))).thenReturn(MODIFICADO);
        when(ordenes.save(any(Orden.class))).thenAnswer(i -> i.getArgument(0));

        Orden orden = servicio.crear("a@gmail.com", List.of(
                new OrdenesService.ItemPedido("LMP-001", 1),
                new OrdenesService.ItemPedido("LMP-002", 3),
                new OrdenesService.ItemPedido("LMP-001", 1)));

        // LMP-001 x2 = 20.000 + LMP-002 x3 = 15.000
        assertThat(orden.getTotal()).isEqualTo(35000);
        assertThat(orden.getItems()).hasSize(2);
        assertThat(orden.getItems().get(0).getCantidad()).isEqualTo(2);
        assertThat(orden.getEstado()).isEqualTo("pendiente");
        assertThat(orden.getCorreo()).isEqualTo("a@gmail.com");
    }

    @Test
    void sinStockResponde409YDevuelveLoYaDescontado() {
        when(productos.findById("LMP-001")).thenReturn(Optional.of(producto("LMP-001", "Nordic", 10000, 10)));
        when(productos.findById("LMP-002")).thenReturn(Optional.of(producto("LMP-002", "Cristal", 5000, 1)));
        // El primer descuento funciona, el segundo no encuentra stock suficiente; el tercero es la devolución.
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(Producto.class)))
                .thenReturn(MODIFICADO, SIN_CAMBIOS, MODIFICADO);

        esperaError(HttpStatus.CONFLICT, () -> servicio.crear("a@gmail.com", List.of(
                new OrdenesService.ItemPedido("LMP-001", 2),
                new OrdenesService.ItemPedido("LMP-002", 5))));

        // 2 descuentos intentados + 1 devolución del producto que sí se había descontado.
        verify(mongo, times(3)).updateFirst(any(Query.class), any(Update.class), eq(Producto.class));
        verify(ordenes, never()).save(any());
    }

    @Test
    void estadoDesconocidoResponde400() {
        esperaError(HttpStatus.BAD_REQUEST, () -> servicio.cambiarEstado("o1", "perdida"));
    }

    @Test
    void ordenEntregadaNoVuelveAPendiente() {
        when(ordenes.findById("o1")).thenReturn(Optional.of(orden("entregada")));
        esperaError(HttpStatus.CONFLICT, () -> servicio.cambiarEstado("o1", "pendiente"));
        esperaError(HttpStatus.CONFLICT, () -> servicio.cambiarEstado("o1", "cancelada"));
    }

    @Test
    void ordenCanceladaNoCambiaMas() {
        when(ordenes.findById("o1")).thenReturn(Optional.of(orden("cancelada")));
        esperaError(HttpStatus.CONFLICT, () -> servicio.cambiarEstado("o1", "enviada"));
    }

    @Test
    void cancelarDevuelveElStock() {
        when(ordenes.findById("o1")).thenReturn(Optional.of(orden("pendiente")));
        when(ordenes.save(any(Orden.class))).thenAnswer(i -> i.getArgument(0));

        Orden resultado = servicio.cambiarEstado("o1", "cancelada");

        assertThat(resultado.getEstado()).isEqualTo("cancelada");
        verify(mongo).updateFirst(any(Query.class), any(Update.class), eq(Producto.class));
    }

    @Test
    void flujoNormalPendienteEnviadaEntregada() {
        Orden o = orden("pendiente");
        when(ordenes.findById("o1")).thenReturn(Optional.of(o));
        when(ordenes.save(any(Orden.class))).thenAnswer(i -> i.getArgument(0));

        assertThat(servicio.cambiarEstado("o1", "enviada").getEstado()).isEqualTo("enviada");
        assertThat(servicio.cambiarEstado("o1", "entregada").getEstado()).isEqualTo("entregada");
        verify(mongo, never()).updateFirst(any(Query.class), any(Update.class), eq(Producto.class));
    }

    @Test
    void ordenInexistenteResponde404() {
        when(ordenes.findById("x")).thenReturn(Optional.empty());
        esperaError(HttpStatus.NOT_FOUND, () -> servicio.obtener("x"));
    }
}
