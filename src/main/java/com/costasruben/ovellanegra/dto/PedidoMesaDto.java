package com.costasruben.ovellanegra.dto;

import com.costasruben.ovellanegra.enums.EstadoPedido;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** {@code id} solo va al personal y {@code clave} solo al móvil que hizo el pedido. */
public record PedidoMesaDto(Long id, String clave, Long mesaId, Integer mesaNumero, LocalDateTime fecha,
                            EstadoPedido estado, String motivo, BigDecimal total, List<LineaComandaDto> lineas) {}
