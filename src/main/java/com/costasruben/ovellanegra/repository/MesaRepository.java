package com.costasruben.ovellanegra.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;

import org.springframework.data.repository.query.Param;

import org.springframework.data.jpa.repository.Query;

import com.costasruben.ovellanegra.entities.Mesa;
import com.costasruben.ovellanegra.enums.EstadoMesa;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface MesaRepository extends JpaRepository<Mesa, Long> {
    Optional<Mesa> findByNumero(Integer numero);
    Optional<Mesa> findByCodigoQr(String codigoQr);
    List<Mesa> findByEstado(EstadoMesa estado);
    List<Mesa> findByZonaIdOrderByNumeroAsc(Long zonaId);
    boolean existsByZonaId(Long zonaId);

    /**
     * La mesa bloqueada hasta el final de la transacción: serializa lo que dos TPV hagan a la vez
     * sobre la misma mesa (pedir, sacar la cuenta, cobrar, anular) y evita cuentas duplicadas o
     * cobros que se pisan.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Mesa m where m.id = :id")
    Optional<Mesa> bloquear(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Mesa m where m.numero = :numero")
    Optional<Mesa> bloquearPorNumero(@Param("numero") Integer numero);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Mesa m where m.codigoQr = :codigo")
    Optional<Mesa> bloquearPorCodigo(@Param("codigo") String codigo);

    /** Mesas ocupadas o pendientes de cobro, con su zona, por número. */
    @Query("select m from Mesa m left join fetch m.zona where m.estado <> :libre order by m.numero")
    List<Mesa> findAbiertas(@Param("libre") EstadoMesa libre);
}
