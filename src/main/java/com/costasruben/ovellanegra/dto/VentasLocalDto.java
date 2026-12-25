package com.costasruben.ovellanegra.dto;

import java.util.List;

/** Lo de un establecimiento en el periodo. {@code ventas} es lo mismo que enseña su propio backoffice. */
public record VentasLocalDto(Long id, String nombre, String nif, InformeVentasDto ventas, CobradoDto cobrado,
                             List<CierreLocalDto> cierres) {}
