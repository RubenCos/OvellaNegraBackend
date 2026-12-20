package com.costasruben.ovellanegra.dto;

public class ModulosConfigDto {

    private boolean inventario;

    public ModulosConfigDto() {}

    public ModulosConfigDto(boolean inventario) {
        this.inventario = inventario;
    }

    public boolean isInventario() { return inventario; }
    public void setInventario(boolean inventario) { this.inventario = inventario; }
}
