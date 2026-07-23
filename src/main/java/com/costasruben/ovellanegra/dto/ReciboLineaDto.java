package com.costasruben.ovellanegra.dto;

import lombok.Data;

import java.math.BigDecimal;

@Data
public class ReciboLineaDto {
    private String platoNombre;
    private Integer cantidad;
    private BigDecimal precioUnitario;
    private BigDecimal subtotal;
}
