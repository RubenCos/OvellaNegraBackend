package com.costasruben.ovellanegra.exception;

import com.costasruben.ovellanegra.dto.MesaAbiertaDto;

import java.util.List;

/** Se intenta cerrar caja con mesas aún abiertas sin confirmarlo: 409 con la lista de mesas. */
public class MesasAbiertasException extends RuntimeException {

    private final transient List<MesaAbiertaDto> mesas;

    public MesasAbiertasException(List<MesaAbiertaDto> mesas) {
        super(mesas.size() == 1 ? "Queda 1 mesa abierta." : "Quedan " + mesas.size() + " mesas abiertas.");
        this.mesas = List.copyOf(mesas);
    }

    public List<MesaAbiertaDto> getMesas() { return mesas; }
}
