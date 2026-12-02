package cl.milsabores.api.repository;

import cl.milsabores.api.model.RefreshToken;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    @EntityGraph(attributePaths = "usuario")
    Optional<RefreshToken> findByTokenHash(String tokenHash);

    /** Revoca en bloque y limpia el contexto JPA para que ninguna entidad en memoria quede desactualizada. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update RefreshToken t set t.revocado = true where t.usuario.id = :usuarioId and t.revocado = false")
    int revocarTodosDelUsuario(@Param("usuarioId") Long usuarioId);

    @Modifying
    @Query("delete from RefreshToken t where t.usuario.id = :usuarioId")
    void eliminarDelUsuario(@Param("usuarioId") Long usuarioId);
}
