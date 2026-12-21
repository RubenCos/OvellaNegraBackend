package com.costasruben.ovellanegra.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Cierre Z. El efectivo se da contado ({@code efectivoContado}) o por billetes y monedas
 * ({@code recuento}: denominación en euros → unidades); con las dos cosas, tienen que coincidir.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class CerrarCajaRequest {

    @DecimalMin(value = "0.00", inclusive = true)
    private BigDecimal efectivoContado;

    @NotNull
    @DecimalMin(value = "0.00", inclusive = true)
    private BigDecimal fondoCaja;

    @Size(max = 100)
    private String responsable;

    @Size(max = 500)
    private String notas;

    private Map<String, @NotNull @Min(0) Integer> recuento;

    /** Cerrar aunque queden mesas abiertas (tras avisar). */
    private boolean forzar;

    public CerrarCajaRequest(BigDecimal efectivoContado, BigDecimal fondoCaja, String responsable, String notas) {
        this(efectivoContado, fondoCaja, responsable, notas, null, false);
    }
}
