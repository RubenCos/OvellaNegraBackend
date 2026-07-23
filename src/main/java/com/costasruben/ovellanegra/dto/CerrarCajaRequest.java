package com.costasruben.ovellanegra.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class CerrarCajaRequest {

    @NotNull
    @DecimalMin(value = "0.00", inclusive = true)
    private BigDecimal efectivoContado;

    @NotNull
    @DecimalMin(value = "0.00", inclusive = true)
    private BigDecimal fondoCaja;

    /** Texto libre: no hay sistema de usuarios en el backend. */
    private String responsable;

    private String notas;
}
