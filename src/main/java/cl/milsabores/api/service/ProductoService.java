package cl.milsabores.api.service;

import cl.milsabores.api.common.error.ApiException;
import cl.milsabores.api.dto.ProductoDtos.ProductoRequest;
import cl.milsabores.api.dto.ProductoDtos.ProductoResponse;
import cl.milsabores.api.model.Producto;
import cl.milsabores.api.repository.DetallePedidoRepository;
import cl.milsabores.api.repository.ProductoRepository;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProductoService {

    private final ProductoRepository productos;
    private final CategoriaService categorias;
    private final DetallePedidoRepository detalles;

    public ProductoService(ProductoRepository productos, CategoriaService categorias,
            DetallePedidoRepository detalles) {
        this.productos = productos;
        this.categorias = categorias;
        this.detalles = detalles;
    }

    @Transactional(readOnly = true)
    public List<ProductoResponse> listar(String q, Long categoriaId, boolean incluirInactivos) {
        String filtro = q == null || q.isBlank() ? null : q.trim();
        return productos.buscar(filtro, categoriaId, incluirInactivos).stream()
                .map(ProductoResponse::from).toList();
    }

    /** Los clientes no ven productos desactivados; un ADMIN sí. */
    @Transactional(readOnly = true)
    public ProductoResponse obtener(String codigo, boolean esAdmin) {
        Producto p = buscar(codigo);
        if (!p.isActivo() && !esAdmin) {
            throw ApiException.noEncontrado("No existe el producto " + codigo + ".");
        }
        return ProductoResponse.from(p);
    }

    @Transactional
    public ProductoResponse crear(ProductoRequest r) {
        String codigo = r.codigo().trim().toUpperCase(Locale.ROOT);
        if (productos.existsById(codigo)) {
            throw ApiException.conflicto("codigo", "Ya existe un producto con ese código.");
        }
        Producto p = new Producto(codigo);
        aplicar(p, r);
        return ProductoResponse.from(productos.save(p));
    }

    @Transactional
    public ProductoResponse actualizar(String codigo, ProductoRequest r) {
        Producto p = buscar(codigo);
        if (!p.getCodigo().equalsIgnoreCase(r.codigo().trim())) {
            throw ApiException.campoInvalido("codigo", "El código de un producto no se puede modificar.");
        }
        aplicar(p, r);
        return ProductoResponse.from(p);
    }

    /**
     * Elimina el producto. Si ya aparece en pedidos, no se borra (se perdería el historial):
     * se desactiva y se devuelve el producto actualizado.
     */
    @Transactional
    public Optional<ProductoResponse> eliminar(String codigo) {
        Producto p = buscar(codigo);
        if (detalles.existsByProductoCodigo(p.getCodigo())) {
            p.setActivo(false);
            return Optional.of(ProductoResponse.from(p));
        }
        productos.delete(p);
        return Optional.empty();
    }

    private void aplicar(Producto p, ProductoRequest r) {
        p.setNombre(r.nombre().trim());
        p.setDescripcion(r.descripcion().trim());
        p.setPrecio(r.precio());
        p.setImagenUrl(r.imagenUrl().trim());
        p.setCategoria(categorias.buscar(r.categoriaId()));
        if (r.activo() != null) {
            p.setActivo(r.activo());
        }
    }

    private Producto buscar(String codigo) {
        return productos.findById(codigo.trim().toUpperCase(Locale.ROOT))
                .orElseThrow(() -> ApiException.noEncontrado("No existe el producto " + codigo + "."));
    }
}
