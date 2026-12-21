package com.costasruben.ovellanegra.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;

/** Un cierre Z. {@code informe} y {@code recuento} solo vienen al pedir un cierre concreto. */
@Data
public class CierreCajaDto {
    private Long id;
    private Long numero;
    private LocalDateTime fechaInicio;
    private LocalDateTime fechaFin;
    private BigDecimal totalEfectivo;
    private BigDecimal totalTarjeta;
    private BigDecimal totalBizum;
    private BigDecimal totalOtros;
    private BigDecimal totalGeneral;
    private Integer numPagos;
    private BigDecimal entradas;
    private BigDecimal salidas;
    private BigDecimal fondoCaja;
    private BigDecimal efectivoEsperado;
    private BigDecimal efectivoContado;
    private BigDecimal descuadre;
    private String responsable;
    private String notas;
    private Integer mesasAbiertas;
    private String forzadoPor;
    private InformeCajaDto informe;
    private Map<String, Integer> recuento;
}
