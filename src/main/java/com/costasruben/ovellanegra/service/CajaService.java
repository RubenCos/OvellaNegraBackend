package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.*;

import java.util.List;

public interface CajaService {

    /**
     * Informe X: el periodo aún no cerrado, desde el fin del último cierre (o el
     * inicio del día de hoy si no hay ninguno) hasta ahora. Con arqueo ciego, recortado.
     */
    InformeCajaDto obtenerInformeHoy();

    /** Anota una entrada o salida de efectivo en el periodo abierto. */
    MovimientoCajaDto registrarMovimiento(MovimientoCajaRequest request);

    /**
     * Cierre Z del periodo abierto: calcula el descuadre contra el efectivo contado (o el
     * recuento), el fondo y los movimientos, y lo guarda numerado e inmutable.
     * Con mesas abiertas exige {@code forzar}.
     */
    CierreCajaDto cerrarCaja(CerrarCajaRequest request);

    /** Histórico de cierres, más reciente primero (sin el detalle). */
    List<CierreCajaDto> listarCierres();

    /** Un Z con su informe congelado y el recuento, para verlo o reimprimirlo. */
    CierreCajaDto obtenerCierre(Long id);

    CajaConfigDto obtenerConfig();

    CajaConfigDto guardarConfig(CajaConfigDto config);
}
