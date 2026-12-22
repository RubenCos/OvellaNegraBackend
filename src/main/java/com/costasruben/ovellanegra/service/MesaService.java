package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.MesaDto;
import com.costasruben.ovellanegra.dto.MesaPosicionRequest;
import com.costasruben.ovellanegra.dto.MesaQrDto;
import com.costasruben.ovellanegra.enums.EstadoMesa;

import java.util.List;

public interface MesaService {
    List<MesaDto> listarTodas();
    MesaDto obtenerPorId(Long id);
    MesaDto obtenerPorNumero(Integer numero);
    MesaDto crear(MesaDto dto);
    MesaDto cambiarEstado(Long id, EstadoMesa estado);
    MesaDto actualizarPosicion(Long id, MesaPosicionRequest request);
    /** La mesa de la venta rápida del dispositivo que llama; la crea la primera vez. */
    MesaDto barra();
    /** El código del QR de cada mesa; se lo pone a las que aún no lo tienen. */
    List<MesaQrDto> codigosQr();
    /** Código nuevo para una mesa: el QR impreso hasta ahora deja de valer. */
    MesaQrDto renovarQr(Long id);
}
