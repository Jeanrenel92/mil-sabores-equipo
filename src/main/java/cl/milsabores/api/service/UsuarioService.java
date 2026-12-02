package cl.milsabores.api.service;

import cl.milsabores.api.common.error.ApiException;
import cl.milsabores.api.common.validation.RegionesChile;
import cl.milsabores.api.common.validation.RunUtils;
import cl.milsabores.api.dto.PerfilRequest;
import cl.milsabores.api.dto.RegistroRequest;
import cl.milsabores.api.dto.UsuarioRequest;
import cl.milsabores.api.dto.UsuarioResponse;
import cl.milsabores.api.model.Rol;
import cl.milsabores.api.model.Usuario;
import cl.milsabores.api.repository.PedidoRepository;
import cl.milsabores.api.repository.RefreshTokenRepository;
import cl.milsabores.api.repository.UsuarioRepository;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lógica de negocio de usuarios: unicidad de RUN y correo, ubicación válida y protección de administradores. */
@Service
public class UsuarioService {

    private final UsuarioRepository usuarios;
    private final PedidoRepository pedidos;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEncoder passwordEncoder;

    public UsuarioService(UsuarioRepository usuarios, PedidoRepository pedidos,
            RefreshTokenRepository refreshTokens, PasswordEncoder passwordEncoder) {
        this.usuarios = usuarios;
        this.pedidos = pedidos;
        this.refreshTokens = refreshTokens;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public List<UsuarioResponse> listar(String q) {
        String filtro = q == null || q.isBlank() ? null : q.trim();
        return usuarios.buscar(filtro).stream().map(UsuarioResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public UsuarioResponse obtener(Long id) {
        return UsuarioResponse.from(buscar(id));
    }

    /** Registro público: siempre crea un CLIENTE. */
    @Transactional
    public UsuarioResponse registrar(RegistroRequest r) {
        Usuario u = new Usuario();
        u.setRol(Rol.CLIENTE);
        aplicarDatos(u, null, r.run(), r.nombre(), r.apellidos(), r.correo(), r.fechaNacimiento(),
                r.region(), r.comuna(), r.direccion());
        u.setPasswordHash(passwordEncoder.encode(r.contrasena()));
        return UsuarioResponse.from(usuarios.save(u));
    }

    @Transactional
    public UsuarioResponse crear(UsuarioRequest r) {
        if (r.contrasena() == null || r.contrasena().isEmpty()) {
            throw ApiException.campoInvalido("contrasena", "La contraseña es obligatoria.");
        }
        Usuario u = new Usuario();
        u.setRol(r.rol());
        aplicarDatos(u, null, r.run(), r.nombre(), r.apellidos(), r.correo(), r.fechaNacimiento(),
                r.region(), r.comuna(), r.direccion());
        u.setPasswordHash(passwordEncoder.encode(r.contrasena()));
        return UsuarioResponse.from(usuarios.save(u));
    }

    @Transactional
    public UsuarioResponse actualizar(Long id, UsuarioRequest r, Long actorId) {
        Usuario u = buscar(id);

        if (u.getRol() == Rol.ADMIN && r.rol() != Rol.ADMIN) {
            if (u.getId().equals(actorId)) {
                throw new ApiException(HttpStatus.CONFLICT, "No puedes quitarte el rol de administrador.");
            }
            if (usuarios.countByRol(Rol.ADMIN) <= 1) {
                throw new ApiException(HttpStatus.CONFLICT, "Debe quedar al menos un administrador.");
            }
        }

        aplicarDatos(u, id, r.run(), r.nombre(), r.apellidos(), r.correo(), r.fechaNacimiento(),
                r.region(), r.comuna(), r.direccion());
        u.setRol(r.rol());
        if (r.contrasena() != null && !r.contrasena().isEmpty()) {
            u.setPasswordHash(passwordEncoder.encode(r.contrasena()));
        }
        return UsuarioResponse.from(u);
    }

    @Transactional
    public void eliminar(Long id, Long actorId) {
        Usuario u = buscar(id);
        if (u.getId().equals(actorId)) {
            throw new ApiException(HttpStatus.CONFLICT, "No puedes eliminar tu propia cuenta.");
        }
        if (u.getRol() == Rol.ADMIN && usuarios.countByRol(Rol.ADMIN) <= 1) {
            throw new ApiException(HttpStatus.CONFLICT, "Debe quedar al menos un administrador.");
        }
        if (pedidos.existsByUsuarioId(id)) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "El usuario tiene pedidos registrados y no se puede eliminar.");
        }
        refreshTokens.eliminarDelUsuario(id);
        usuarios.delete(u);
    }

    @Transactional
    public UsuarioResponse actualizarPerfil(Long id, PerfilRequest r) {
        Usuario u = buscar(id);
        validarUbicacion(r.region(), r.comuna());
        u.setNombre(r.nombre().trim());
        u.setApellidos(r.apellidos().trim());
        u.setFechaNacimiento(r.fechaNacimiento());
        u.setRegion(r.region());
        u.setComuna(r.comuna());
        u.setDireccion(r.direccion().trim());
        if (r.contrasena() != null && !r.contrasena().isEmpty()) {
            u.setPasswordHash(passwordEncoder.encode(r.contrasena()));
        }
        return UsuarioResponse.from(u);
    }

    Usuario buscar(Long id) {
        return usuarios.findById(id)
                .orElseThrow(() -> ApiException.noEncontrado("No existe el usuario " + id + "."));
    }

    private void aplicarDatos(Usuario u, Long idActual, String run, String nombre, String apellidos,
            String correo, java.time.LocalDate fechaNacimiento, String region, String comuna, String direccion) {
        String runNormalizado = RunUtils.normalizar(run);
        String correoNormalizado = correo.trim().toLowerCase(Locale.ROOT);

        boolean runRepetido = idActual == null
                ? usuarios.existsByRun(runNormalizado)
                : usuarios.existsByRunAndIdNot(runNormalizado, idActual);
        if (runRepetido) {
            throw ApiException.conflicto("run", "Ya existe un usuario registrado con este RUN.");
        }
        boolean correoRepetido = idActual == null
                ? usuarios.existsByCorreo(correoNormalizado)
                : usuarios.existsByCorreoAndIdNot(correoNormalizado, idActual);
        if (correoRepetido) {
            throw ApiException.conflicto("correo", "Ya existe un usuario registrado con este correo.");
        }
        validarUbicacion(region, comuna);

        u.setRun(runNormalizado);
        u.setNombre(nombre.trim());
        u.setApellidos(apellidos.trim());
        u.setCorreo(correoNormalizado);
        u.setFechaNacimiento(fechaNacimiento);
        u.setRegion(region);
        u.setComuna(comuna);
        u.setDireccion(direccion.trim());
    }

    private static void validarUbicacion(String region, String comuna) {
        if (!RegionesChile.todas().containsKey(region)) {
            throw ApiException.campoInvalido("region", "La región no es válida.");
        }
        if (!RegionesChile.comunaPerteneceARegion(region, comuna)) {
            throw ApiException.campoInvalido("comuna", "La comuna no corresponde a la región seleccionada.");
        }
    }
}
