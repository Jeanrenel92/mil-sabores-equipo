package cl.milsabores.api.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cl.milsabores.api.common.validation.RunUtils;
import cl.milsabores.api.model.Categoria;
import cl.milsabores.api.model.Producto;
import cl.milsabores.api.model.Rol;
import cl.milsabores.api.model.Usuario;
import cl.milsabores.api.repository.CategoriaRepository;
import cl.milsabores.api.repository.DetallePedidoRepository;
import cl.milsabores.api.repository.PedidoRepository;
import cl.milsabores.api.repository.ProductoRepository;
import cl.milsabores.api.repository.RefreshTokenRepository;
import cl.milsabores.api.repository.UsuarioRepository;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Base de los tests de integración: levanta la aplicación completa sobre H2 en memoria
 * (perfil "test"), limpia la base antes de cada test y ofrece atajos para crear datos e iniciar sesión.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class IntegracionTest {

    protected static final String CLAVE = "clave1";
    protected static final String CORREO_ADMIN = "admin@duoc.cl";
    protected static final String CORREO_CLIENTE = "cliente@gmail.com";
    protected static final String REGION = "Región Metropolitana de Santiago";
    protected static final String COMUNA = "Santiago";

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected UsuarioRepository usuarios;

    @Autowired
    protected CategoriaRepository categorias;

    @Autowired
    protected ProductoRepository productos;

    @Autowired
    protected PedidoRepository pedidos;

    @Autowired
    protected DetallePedidoRepository detalles;

    @Autowired
    protected RefreshTokenRepository refreshTokens;

    @Autowired
    protected PasswordEncoder passwordEncoder;

    @BeforeEach
    void limpiarBase() {
        detalles.deleteAllInBatch();
        pedidos.deleteAllInBatch();
        refreshTokens.deleteAllInBatch();
        productos.deleteAllInBatch();
        categorias.deleteAllInBatch();
        usuarios.deleteAllInBatch();
    }

    // ---------- Datos ----------

    protected Usuario crearUsuario(String correo, String run, Rol rol) {
        Usuario u = new Usuario();
        u.setRun(RunUtils.normalizar(run));
        u.setNombre("Nombre");
        u.setApellidos("Apellido Prueba");
        u.setCorreo(correo);
        u.setPasswordHash(passwordEncoder.encode(CLAVE));
        u.setFechaNacimiento(LocalDate.of(2000, 5, 10));
        u.setRegion(REGION);
        u.setComuna(COMUNA);
        u.setDireccion("Av. Siempre Viva 123");
        u.setRol(rol);
        return usuarios.save(u);
    }

    protected Usuario crearAdmin() {
        return crearUsuario(CORREO_ADMIN, "11111111-1", Rol.ADMIN);
    }

    protected Usuario crearCliente() {
        return crearUsuario(CORREO_CLIENTE, "19.011.022-2", Rol.CLIENTE);
    }

    protected Categoria crearCategoria(String nombre) {
        return categorias.save(new Categoria(nombre));
    }

    protected Producto crearProducto(String codigo, int precio, Categoria categoria, boolean activo) {
        Producto p = new Producto(codigo);
        p.setNombre("Producto " + codigo);
        p.setDescripcion("Descripción de " + codigo);
        p.setPrecio(precio);
        p.setImagenUrl("https://example.com/" + codigo + ".png");
        p.setCategoria(categoria);
        p.setActivo(activo);
        return productos.save(p);
    }

    // ---------- Sesión ----------

    protected MvcResult loginResult(String correo, String clave) throws Exception {
        return mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"correo": "%s", "contrasena": "%s"}
                                """.formatted(correo, clave)))
                .andExpect(status().isOk())
                .andReturn();
    }

    /** Inicia sesión y devuelve el header "Bearer ..." listo para usar. */
    protected String bearer(String correo) throws Exception {
        String body = loginResult(correo, CLAVE).getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(body, "$.accessToken");
    }

    protected String bearerAdmin() throws Exception {
        return bearer(CORREO_ADMIN);
    }

    protected String bearerCliente() throws Exception {
        return bearer(CORREO_CLIENTE);
    }

    protected static <T> T leer(MvcResult result, String jsonPath) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), jsonPath);
    }
}
