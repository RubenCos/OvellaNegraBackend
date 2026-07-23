package com.costasruben.ovellanegra.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class LoginRequest {

    @NotBlank
    private String codigo;

    @NotBlank
    private String pin;
}
