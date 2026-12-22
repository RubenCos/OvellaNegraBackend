package com.costasruben.ovellanegra.repository;

import com.costasruben.ovellanegra.dto.PlatoVendidoDto;
import com.costasruben.ovellanegra.entities.PagoLinea;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

public interface PagoLineaRepository extends JpaRepository<PagoLinea, Long> {

    @Query("SELECT pl FROM PagoLinea pl WHERE pl.linea.id IN :lineaIds")
    List<PagoLinea> findByLineaIdIn(@Param("lineaIds") List<Long> lineaIds);

    List<PagoLinea> findByPagoId(Long pagoId);

    List<PagoLinea> findByPagoTicketId(Long ticketId);

    /**
     * Platos más vendidos por el día de su factura. Una factura anulada no cuenta, salvo que se anulara para
     * corregir los datos del cliente: la venta sigue en la que la sustituye.
     */
    @Query("""
        SELECT new com.costasruben.ovellanegra.dto.PlatoVendidoDto(l.plato.nombre, SUM(pl.cantidad), SUM(pl.cantidad * l.precioUnitario))
        FROM PagoLinea pl JOIN pl.linea l JOIN pl.pago.ticket t
        WHERE t.numero IS NOT NULL AND t.fechaExpedicion BETWEEN :desde AND :hasta
        AND (t.fechaAnulacion IS NULL OR EXISTS (SELECT s.id FROM Ticket s WHERE s.ticketOrigen = t AND s.fechaAnulacion IS NULL))
        GROUP BY l.plato.id, l.plato.nombre
        ORDER BY SUM(pl.cantidad) DESC, l.plato.nombre
        """)
    List<PlatoVendidoDto> masVendidos(@Param("desde") LocalDate desde, @Param("hasta") LocalDate hasta, Pageable cuantos);
}
