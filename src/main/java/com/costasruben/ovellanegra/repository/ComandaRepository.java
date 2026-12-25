package com.costasruben.ovellanegra.repository;

import com.costasruben.ovellanegra.entities.Comanda;
import com.costasruben.ovellanegra.enums.EstadoComanda;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface ComandaRepository extends JpaRepository<Comanda, Long> {

    List<Comanda> findByEstado(EstadoComanda estado);

    /**
     * Comandas sin cobrar: alimenta tanto la pantalla de cocina (que filtra
     * las ya ENTREGADO por su cuenta) como el total en vivo de la mesa en
     * cobros. Se filtra por "pagada", no por estado: una comanda ENTREGADA
     * (servida en mesa) sigue debiéndose hasta que el cobro la cierra. Se suman las ventas rápidas ya
     * cobradas con algo por recoger, salvo las viejas que nadie marcó.
     */
    @Query("""
        SELECT DISTINCT c FROM Comanda c
        LEFT JOIN FETCH c.lineas l
        LEFT JOIN FETCH l.plato
        WHERE c.pagada = false OR (c.pagada = true AND c.porRecoger = true AND c.fechaHora > :recogerDesde)
        ORDER BY c.fechaHora ASC
        """)
    List<Comanda> findComandasActivas(@Param("recogerDesde") LocalDateTime recogerDesde);

    /**
     * Comanda por id con todas sus líneas y platos cargados.
     * Usada en cambiarEstado() y descontarStockPorComanda().
     */
    @Query("""
        SELECT DISTINCT c FROM Comanda c
        LEFT JOIN FETCH c.lineas l
        LEFT JOIN FETCH l.plato
        WHERE c.id = :id
        """)
    Optional<Comanda> findByIdWithLineas(@Param("id") Long id);

    /**
     * Comandas de una mesa pendientes de cobro: alimenta tanto el cálculo
     * del ticket como "Mis pedidos" del cliente. Se filtra por "pagada",
     * no por estado, y no por mesa+id porque una mesa se reutiliza entre
     * comensales: una vez cobrada y liberada, sus comandas anteriores no
     * deben seguir apareciendo como pedidos de quien se siente después.
     */
    @Query("""
        SELECT DISTINCT c FROM Comanda c
        LEFT JOIN FETCH c.lineas l
        LEFT JOIN FETCH l.plato
        WHERE c.mesa.id = :mesaId
        AND c.pagada = false
        ORDER BY c.fechaHora ASC
        """)
    List<Comanda> findComandasActivasPorMesa(@Param("mesaId") Long mesaId);

    boolean existsByMesaId(Long mesaId);
}
