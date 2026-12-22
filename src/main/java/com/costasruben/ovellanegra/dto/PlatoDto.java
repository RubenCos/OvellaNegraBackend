package com.costasruben.ovellanegra.dto;

import com.costasruben.ovellanegra.enums.Alergeno;
import com.costasruben.ovellanegra.enums.CategoriaPlato;
import com.costasruben.ovellanegra.enums.Responsable;
import lombok.Data;

import java.math.BigDecimal;
import java.util.Set;

@Data
public class PlatoDto {
    private Long id;
    private String nombre;
    private String descripcion;
    private BigDecimal precio;
    private CategoriaPlato categoria;
    private Boolean disponible;
    private String imagenUrl;
    private String subcategoria;
    private Boolean sugerencia;        // del día: sale destacado sin dejar su categoría
    private Boolean sugerenciaSoloHoy; // se quita sola al acabar el día
    private Boolean soloMenu;          // solo dentro de un menú del día: no se enseña ni se pide suelto
    private Boolean accesoDirecto;     // en los accesos directos de la barra
    private Responsable responsable;   // ← nuevo
    private Set<Alergeno> alergenos;
    private Set<Long> grupoIds;        // grupos de extras propios; los que son para todos no salen aquí
    private BigDecimal racionesDisponibles;
    private BigDecimal racionesHabituales; // las que vuelve a tener cada mañana
    private Boolean permiteMediaRacion;
    private BigDecimal precioMediaRacion;
}
