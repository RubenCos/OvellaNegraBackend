package com.costasruben.ovellanegra.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class CierreCajaDto {
    private Long id;
    private LocalDateTime fechaInicio;
    private LocalDateTime fechaFin;
    private BigDecimal totalEfectivo;
    private BigDecimal totalTarjeta;
    private BigDecimal totalBizum;
    private BigDecimal totalOtros;
    private BigDecimal totalGeneral;
    private Integer numPagos;
    private BigDecimal fondoCaja;
    private BigDecimal efectivoContado;
    private BigDecimal descuadre;
    private String responsable;
    private String notas;
}
