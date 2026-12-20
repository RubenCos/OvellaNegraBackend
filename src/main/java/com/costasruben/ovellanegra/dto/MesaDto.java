package com.costasruben.ovellanegra.dto;

import com.costasruben.ovellanegra.enums.EstadoMesa;
import com.costasruben.ovellanegra.enums.FormaMesa;
import lombok.Data;

@Data
public class MesaDto {
    private Long id;
    private Integer numero;
    private Integer capacidad;
    private EstadoMesa estado;
    private Double posX;
    private Double posY;
    private Long zonaId;
    private String zonaNombre;
    private FormaMesa forma;
    private Boolean girada;
}