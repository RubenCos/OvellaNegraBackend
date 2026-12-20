package com.costasruben.ovellanegra.dto;

import jakarta.validation.constraints.NotBlank;

public record LoginPlataformaRequest(@NotBlank String usuario, @NotBlank String password) {}
