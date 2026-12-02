package cl.milsabores.api.service;

import cl.milsabores.api.common.error.ApiException;
import cl.milsabores.api.dto.PedidoDtos.ItemPedidoRequest;
import cl.milsabores.api.dto.PedidoDtos.PedidoRequest;
import cl.milsabores.api.dto.PedidoDtos.PedidoResponse;
import cl.milsabores.api.model.DetallePedido;
import cl.milsabores.api.model.EstadoPedido;
import cl.milsabores.api.model.Pedido;
import cl.milsabores.api.model.Producto;
import cl.milsabores.api.model.Usuario;
import cl.milsabores.api.repository.PedidoRepository;
import cl.milsabores.api.repository.ProductoRepository;
import cl.milsabores.api.repository.UsuarioRepository;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reglas de los pedidos:
 * - los precios salen de la base de datos, nunca del navegador;
 * - el primer pedido de cada cliente tiene 10 % de descuento (promesa del sitio);
 * - los estados solo avanzan PENDIENTE → PAGADO → ENTREGADO, o PENDIENTE → CANCELADO.
 */
@Service
public class PedidoService {

    public static final int DESCUENTO_BIENVENIDA_PORCENTAJE = 10;
    private static final int MAX_CANTIDAD = 99;

    private final PedidoRepository pedidos;
    private final ProductoRepository productos;
    private final UsuarioRepository usuarios;

    public PedidoService(PedidoRepository pedidos, ProductoRepository productos, UsuarioRepository usuarios) {
        this.pedidos = pedidos;
        this.productos = productos;
        this.usuarios = usuarios;
    }

    @Transactional
    public PedidoResponse crear(Long usuarioId, PedidoRequest request) {
        Usuario usuario = usuarios.findById(usuarioId)
                .orElseThrow(() -> ApiException.noAutenticado("La sesión no es válida."));

        // Si el mismo producto viene dos veces, se suman las cantidades.
        Map<String, Integer> cantidades = new LinkedHashMap<>();
        for (ItemPedidoRequest item : request.items()) {
            cantidades.merge(item.codigo().trim().toUpperCase(Locale.ROOT), item.cantidad(), Integer::sum);
        }

        Pedido pedido = new Pedido(usuario);
        cantidades.forEach((codigo, cantidad) -> {
            if (cantidad > MAX_CANTIDAD) {
                throw ApiException.campoInvalido("items", "La cantidad máxima por producto es " + MAX_CANTIDAD + ".");
            }
            Producto producto = productos.findById(codigo)
                    .filter(Producto::isActivo)
                    .orElseThrow(() -> ApiException.campoInvalido("items",
                            "El producto " + codigo + " no existe o no está disponible."));
            pedido.agregarDetalle(new DetallePedido(producto, cantidad));
        });

        int subtotal = pedido.getDetalles().stream().mapToInt(DetallePedido::subtotal).sum();
        boolean esPrimerPedido = !pedidos.existsByUsuarioIdAndEstadoNot(usuarioId, EstadoPedido.CANCELADO);
        int descuento = esPrimerPedido ? Math.round(subtotal * DESCUENTO_BIENVENIDA_PORCENTAJE / 100f) : 0;

        pedido.setSubtotal(subtotal);
        pedido.setDescuento(descuento);
        pedido.setTotal(subtotal - descuento);
        return PedidoResponse.from(pedidos.save(pedido));
    }

    @Transactional(readOnly = true)
    public List<PedidoResponse> delUsuario(Long usuarioId) {
        return pedidos.findByUsuarioIdOrderByFechaDesc(usuarioId).stream().map(PedidoResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public List<PedidoResponse> todos(EstadoPedido estado) {
        List<Pedido> lista = estado == null
                ? pedidos.findAllByOrderByFechaDesc()
                : pedidos.findByEstadoOrderByFechaDesc(estado);
        return lista.stream().map(PedidoResponse::from).toList();
    }

    /** Un cliente solo ve sus pedidos; un ADMIN ve cualquiera. */
    @Transactional(readOnly = true)
    public PedidoResponse obtener(Long id, Long actorId, boolean esAdmin) {
        Pedido pedido = buscar(id);
        if (!esAdmin && !pedido.getUsuario().getId().equals(actorId)) {
            throw ApiException.noEncontrado("No existe el pedido " + id + ".");
        }
        return PedidoResponse.from(pedido);
    }

    @Transactional
    public PedidoResponse cambiarEstado(Long id, EstadoPedido nuevo) {
        Pedido pedido = buscar(id);
        if (!pedido.getEstado().puedePasarA(nuevo)) {
            throw ApiException.solicitudInvalida(
                    "No se puede pasar un pedido de " + pedido.getEstado() + " a " + nuevo + ".");
        }
        pedido.setEstado(nuevo);
        return PedidoResponse.from(pedido);
    }

    @Transactional
    public PedidoResponse cancelar(Long id) {
        return cambiarEstado(id, EstadoPedido.CANCELADO);
    }

    private Pedido buscar(Long id) {
        return pedidos.findById(id)
                .orElseThrow(() -> ApiException.noEncontrado("No existe el pedido " + id + "."));
    }
}
