package com.costasruben.ovellanegra.dto;

import com.costasruben.ovellanegra.enums.Alergeno;
import com.costasruben.ovellanegra.enums.CategoriaPlato;
import com.costasruben.ovellanegra.enums.Responsable;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.util.Set;

@Data
public class PlatoDto {
    private Long id;
    private Boolean comun;             // copia del plato de otro local: aquí solo se cambia lo del día, la barra y, si no se siguen, los precios
    private String nombre;
    private String descripcion;
    private BigDecimal precio;
    private CategoriaPlato categoria;
    private Boolean disponible;
    private String imagenUrl;
    private String subcategoria;
    private Boolean deLaCasa;          // lleva el sello «De la casa» en la carta
    @Size(max = 80)
    private String historia;           // de dónde viene, quién lo hace, cuánto tarda
    @Size(max = 60)
    private String maridaje;           // con qué va bien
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
