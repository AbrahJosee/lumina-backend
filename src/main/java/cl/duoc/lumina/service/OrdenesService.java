package cl.duoc.lumina.service;

import cl.duoc.lumina.model.Orden;
import cl.duoc.lumina.model.Producto;
import cl.duoc.lumina.repository.RepositorioOrdenes;
import cl.duoc.lumina.repository.RepositorioProductos;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class OrdenesService {
    // Flujo permitido de estados. "entregada" y "cancelada" son finales.
    private static final Map<String, Set<String>> TRANSICIONES = Map.of(
            "pendiente", Set.of("enviada", "cancelada"),
            "enviada", Set.of("entregada", "cancelada"),
            "entregada", Set.of(),
            "cancelada", Set.of());

    private final RepositorioOrdenes repositorio;
    private final RepositorioProductos productos;
    private final MongoTemplate mongo;

    public OrdenesService(RepositorioOrdenes repositorio, RepositorioProductos productos, MongoTemplate mongo) {
        this.repositorio = repositorio;
        this.productos = productos;
        this.mongo = mongo;
    }

    // Lo único que manda el frontend es qué producto y cuántos. El precio y el total
    // los pone el servidor, así nadie puede comprar más barato editando la petición.
    public record ItemPedido(String codigo, int cantidad) {
    }

    public Orden crear(String correo, List<ItemPedido> pedido) {
        Map<String, Integer> cantidades = agrupar(pedido);

        // 1) Se leen los productos para validar que existan y tomar nombre y precio de la base.
        List<Orden.Item> items = new ArrayList<>();
        int total = 0;
        for (var entrada : cantidades.entrySet()) {
            Producto producto = productos.findById(entrada.getKey())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "No existe el producto " + entrada.getKey()));
            Orden.Item item = new Orden.Item();
            item.setCodigo(producto.getCodigo());
            item.setNombre(producto.getNombre());
            item.setPrecio(producto.getPrecio());
            item.setCantidad(entrada.getValue());
            items.add(item);
            total += producto.getPrecio() * entrada.getValue();
        }

        // 2) Se descuenta el stock de forma atómica, producto por producto. Si alguno no alcanza,
        //    se devuelve lo ya descontado: el carrito se compra completo o no se compra.
        List<Orden.Item> descontados = new ArrayList<>();
        for (Orden.Item item : items) {
            if (!descontarStock(item.getCodigo(), item.getCantidad())) {
                descontados.forEach(d -> devolverStock(d.getCodigo(), d.getCantidad()));
                int quedan = productos.findById(item.getCodigo()).map(Producto::getStock).orElse(0);
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Stock insuficiente de " + item.getNombre() + " (quedan " + quedan + ")");
            }
            descontados.add(item);
        }

        Orden orden = new Orden();
        orden.setCorreo(correo);
        orden.setItems(items);
        orden.setTotal(total);
        orden.setEstado("pendiente");
        orden.setFecha(Instant.now());
        return repositorio.save(orden);
    }

    public List<Orden> listar() {
        return repositorio.findAll(Sort.by(Sort.Direction.DESC, "fecha"));
    }

    public Orden obtener(String id) {
        return repositorio.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No existe la orden"));
    }

    public List<Orden> deCliente(String correo) {
        return repositorio.findByCorreoOrderByFechaDesc(correo);
    }

    public Orden cambiarEstado(String id, String estado) {
        if (estado == null || !TRANSICIONES.containsKey(estado)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Estado inválido: " + estado);
        }
        Orden orden = obtener(id);
        if (!TRANSICIONES.get(orden.getEstado()).contains(estado)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No se puede pasar de " + orden.getEstado() + " a " + estado);
        }
        // Al cancelar, el stock vuelve al inventario.
        if ("cancelada".equals(estado)) {
            orden.getItems().forEach(item -> devolverStock(item.getCodigo(), item.getCantidad()));
        }
        orden.setEstado(estado);
        return repositorio.save(orden);
    }

    // Valida el carrito y suma las cantidades si el mismo producto viene dos veces.
    private Map<String, Integer> agrupar(List<ItemPedido> pedido) {
        if (pedido == null || pedido.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El carrito está vacío");
        }
        Map<String, Integer> cantidades = new LinkedHashMap<>();
        for (ItemPedido item : pedido) {
            if (item == null || item.codigo() == null || item.codigo().isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cada ítem debe tener el código del producto");
            }
            if (item.cantidad() < 1) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La cantidad debe ser al menos 1");
            }
            cantidades.merge(item.codigo(), item.cantidad(), Integer::sum);
        }
        return cantidades;
    }

    // Una sola operación en MongoDB: "resta la cantidad SOLO si el stock alcanza".
    // Como la condición y la resta van juntas, dos compras simultáneas del último stock
    // no pueden pasar ambas: la segunda no encuentra el documento y devuelve false.
    private boolean descontarStock(String codigo, int cantidad) {
        Query query = Query.query(Criteria.where("_id").is(codigo).and("stock").gte(cantidad));
        return mongo.updateFirst(query, new Update().inc("stock", -cantidad), Producto.class).getModifiedCount() == 1;
    }

    private void devolverStock(String codigo, int cantidad) {
        mongo.updateFirst(Query.query(Criteria.where("_id").is(codigo)), new Update().inc("stock", cantidad), Producto.class);
    }
}
