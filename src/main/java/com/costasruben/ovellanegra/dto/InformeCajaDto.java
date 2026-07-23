package com.costasruben.ovellanegra.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
public class InformeCajaDto {
    private LocalDateTime desde;
    private LocalDateTime hasta;
    private List<PagoLogDto> pagos;
    private BigDecimal totalEfectivo;
    private BigDecimal totalTarjeta;
    private BigDecimal totalBizum;
    private BigDecimal totalOtros;
    private BigDecimal totalGeneral;
    private Integer numPagos;
}
