package com.costasruben.ovellanegra.dto;

import java.math.BigDecimal;

/** Lo que ya ha pagado una mesa que aún no ha terminado de pagar. */
public record CobroAbiertoDto(Long mesaId, BigDecimal pagado) {}
