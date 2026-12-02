package cl.milsabores.api.service;

import cl.milsabores.api.common.error.ApiException;
import cl.milsabores.api.config.AppProperties;
import cl.milsabores.api.dto.AuthResponse;
import cl.milsabores.api.dto.LoginRequest;
import cl.milsabores.api.dto.UsuarioResponse;
import cl.milsabores.api.model.RefreshToken;
import cl.milsabores.api.model.Usuario;
import cl.milsabores.api.repository.RefreshTokenRepository;
import cl.milsabores.api.repository.UsuarioRepository;
import java.time.Instant;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Inicio de sesión, renovación y cierre.
 * Cada refresh rota el token: el usado se revoca y se entrega uno nuevo. Si alguien reutiliza
 * un refresh token ya revocado (posible robo), se revocan todas las sesiones del usuario.
 */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    /** Resultado de iniciar o renovar sesión: la respuesta JSON y el refresh token para la cookie. */
    public record Sesion(AuthResponse respuesta, String refreshToken) {
    }

    private final UsuarioRepository usuarios;
    private final RefreshTokenRepository refreshTokens;
    private final TokenService tokens;
    private final PasswordEncoder passwordEncoder;
    private final AppProperties props;

    public AuthService(UsuarioRepository usuarios, RefreshTokenRepository refreshTokens, TokenService tokens,
            PasswordEncoder passwordEncoder, AppProperties props) {
        this.usuarios = usuarios;
        this.refreshTokens = refreshTokens;
        this.tokens = tokens;
        this.passwordEncoder = passwordEncoder;
        this.props = props;
    }

    @Transactional
    public Sesion login(LoginRequest request) {
        String correo = request.correo().trim().toLowerCase(Locale.ROOT);
        Usuario usuario = usuarios.findByCorreo(correo)
                .filter(u -> passwordEncoder.matches(request.contrasena(), u.getPasswordHash()))
                .orElseThrow(() -> ApiException.noAutenticado("Correo o contraseña incorrectos."));
        return emitirSesion(usuario);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public Sesion refrescar(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw ApiException.noAutenticado("No hay una sesión activa.");
        }
        RefreshToken guardado = refreshTokens.findByTokenHash(TokenService.hash(refreshToken))
                .orElseThrow(() -> ApiException.noAutenticado("La sesión no es válida."));

        if (guardado.isRevocado()) {
            int revocados = refreshTokens.revocarTodosDelUsuario(guardado.getUsuario().getId());
            log.warn("Refresh token reutilizado para el usuario {}: se revocaron {} sesiones.",
                    guardado.getUsuario().getId(), revocados);
            throw ApiException.noAutenticado("La sesión fue cerrada por seguridad. Inicia sesión nuevamente.");
        }
        if (guardado.estaVencido()) {
            guardado.revocar();
            throw ApiException.noAutenticado("La sesión expiró. Inicia sesión nuevamente.");
        }

        guardado.revocar();
        return emitirSesion(guardado.getUsuario());
    }

    @Transactional
    public void logout(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            return;
        }
        refreshTokens.findByTokenHash(TokenService.hash(refreshToken)).ifPresent(RefreshToken::revocar);
    }

    private Sesion emitirSesion(Usuario usuario) {
        String refresh = tokens.generarRefreshToken();
        refreshTokens.save(new RefreshToken(TokenService.hash(refresh), usuario,
                Instant.now().plus(props.jwt().refreshTtl())));
        AuthResponse respuesta = new AuthResponse(tokens.generarAccessToken(usuario), "Bearer",
                tokens.accessTtlSegundos(), UsuarioResponse.from(usuario));
        return new Sesion(respuesta, refresh);
    }
}
