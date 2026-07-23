package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.CerrarCajaRequest;
import com.costasruben.ovellanegra.dto.CierreCajaDto;
import com.costasruben.ovellanegra.dto.InformeCajaDto;

import java.util.List;

public interface CajaService {

    /**
     * Informe en vivo del periodo aún no cerrado: desde el fin del último
     * cierre (o el inicio del día de hoy si no hay ninguno) hasta ahora.
     */
    InformeCajaDto obtenerInformeHoy();

    /** Persiste el cierre del periodo abierto, calculando el descuadre contra el efectivo contado y el fondo de caja. */
    CierreCajaDto cerrarCaja(CerrarCajaRequest request);

    /** Histórico de cierres, más reciente primero. */
    List<CierreCajaDto> listarCierres();
}
