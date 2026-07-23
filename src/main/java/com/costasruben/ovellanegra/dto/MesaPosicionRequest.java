package com.costasruben.ovellanegra.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class MesaPosicionRequest {

    @NotNull
    @DecimalMin("0")
    @DecimalMax("100")
    private Double posX;

    @NotNull
    @DecimalMin("0")
    @DecimalMax("100")
    private Double posY;
}
