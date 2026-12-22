package com.costasruben.ovellanegra.repository;

import com.costasruben.ovellanegra.entities.PedidoMesa;
import com.costasruben.ovellanegra.enums.EstadoPedido;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface PedidoMesaRepository extends JpaRepository<PedidoMesa, Long> {

    @Query("select p from PedidoMesa p join fetch p.mesa where p.estado = :estado and p.fecha > :desde order by p.fecha")
    List<PedidoMesa> desde(EstadoPedido estado, LocalDateTime desde);

    long countByMesaIdAndEstadoAndFechaAfter(Long mesaId, EstadoPedido estado, LocalDateTime desde);

    Optional<PedidoMesa> findByClave(String clave);

    /** Dos TPV no aceptan el mismo pedido: el segundo espera y lo encuentra ya atendido. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PedidoMesa p where p.id = :id")
    Optional<PedidoMesa> bloquear(Long id);
}
