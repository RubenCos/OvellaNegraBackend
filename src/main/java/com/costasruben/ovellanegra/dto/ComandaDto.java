package com.costasruben.ovellanegra.dto;

import com.costasruben.ovellanegra.enums.EstadoComanda;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
public class ComandaDto {
    private Long id;
    private Long mesaId;
    private Integer mesaNumero;
    private LocalDateTime fechaHora;
    private EstadoComanda estado;
    private Boolean pagada;
    private Boolean porRecoger;   // venta rápida cobrada con algo aún en cocina
    private String notas;
    private List<LineaComandaDto> lineas;
    /** Avisos de ajustes hechos por falta de raciones disponibles (vacío si no hubo ninguno). */
    private List<String> avisos;
}
