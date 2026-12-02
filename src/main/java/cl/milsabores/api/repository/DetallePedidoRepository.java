package cl.milsabores.api.repository;

import cl.milsabores.api.model.DetallePedido;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DetallePedidoRepository extends JpaRepository<DetallePedido, Long> {

    boolean existsByProductoCodigo(String codigo);
}
