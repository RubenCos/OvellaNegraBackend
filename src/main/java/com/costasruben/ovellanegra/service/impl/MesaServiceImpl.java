package com.costasruben.ovellanegra.service.impl;


import com.costasruben.ovellanegra.dto.MesaDto;
import com.costasruben.ovellanegra.dto.MesaPosicionRequest;
import com.costasruben.ovellanegra.dto.MesaQrDto;
import com.costasruben.ovellanegra.entities.Mesa;
import com.costasruben.ovellanegra.enums.EstadoMesa;
import com.costasruben.ovellanegra.repository.MesaRepository;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.repository.ZonaRepository;
import com.costasruben.ovellanegra.enums.FormaMesa;
import com.costasruben.ovellanegra.security.Sesion;
import com.costasruben.ovellanegra.service.MesaService;
import com.costasruben.ovellanegra.service.TiempoRealPublisher;
import com.costasruben.ovellanegra.tenant.TenantContext;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;

@Service
@RequiredArgsConstructor
public class MesaServiceImpl implements MesaService {

    private final MesaRepository mesaRepository;
    private final ZonaRepository zonaRepository;
    private final RestauranteRepository restauranteRepository;
    private final TiempoRealPublisher tiempoReal;

    @Override
    public List<MesaDto> listarTodas() {
        return mesaRepository.findAll().stream().map(MesaServiceImpl::toDto).toList();
    }

    @Override
    public MesaDto obtenerPorId(Long id) {
        return toDto(findById(id));
    }

    @Override
    public MesaDto obtenerPorNumero(Integer numero) {
        return toDto(mesaRepository.findByNumero(numero)
                .orElseThrow(() -> new EntityNotFoundException("Mesa no encontrada: " + numero)));
    }

    @Override
    @Transactional
    public MesaDto crear(MesaDto dto) {
        Mesa mesa = Mesa.builder()
                .numero(dto.getNumero())
                .capacidad(dto.getCapacidad())
                .estado(EstadoMesa.LIBRE)
                .zona(dto.getZonaId() == null ? null : zonaRepository.findById(dto.getZonaId())
                        .orElseThrow(() -> new EntityNotFoundException("Zona no encontrada: " + dto.getZonaId())))
                .forma(dto.getForma() != null ? dto.getForma() : FormaMesa.RECTANGULAR)
                .girada(Boolean.TRUE.equals(dto.getGirada()))
                .build();
        return toDto(mesaRepository.save(mesa));
    }

    @Override
    @Transactional
    public MesaDto cambiarEstado(Long id, EstadoMesa estado) {
        Mesa mesa = findById(id);
        mesa.setEstado(estado);
        Mesa guardada = mesaRepository.save(mesa);
        tiempoReal.mesa(guardada);
        return toDto(guardada);
    }

    @Override
    @Transactional
    public MesaDto actualizarPosicion(Long id, MesaPosicionRequest request) {
        Mesa mesa = findById(id);
        mesa.setPosX(request.getPosX());
        mesa.setPosY(request.getPosY());
        return toDto(mesaRepository.save(mesa));
    }

    @Override
    @Transactional
    public MesaDto barra() {
        // Una por dispositivo (TPV2 o L7TPV2 → 9002): dos ventas rápidas a la vez en TPV distintos no se mezclan.
        // El bloqueo va antes de mirar: si el TPV la pide dos veces a la vez, la segunda encuentra la que creó la primera.
        restauranteRepository.bloquear(TenantContext.requerido());
        String serie = Sesion.actual().map(Sesion::serie).orElse(null);
        int numero = Mesa.PRIMERA_BARRA + (serie == null ? 0 : Integer.parseInt(serie.replaceAll("^.*\\D", "")));
        return toDto(mesaRepository.findByNumero(numero).orElseGet(() -> mesaRepository.save(
                Mesa.builder().numero(numero).capacidad(1).estado(EstadoMesa.LIBRE).build())));
    }

    @Override
    @Transactional
    public List<MesaQrDto> codigosQr() {
        List<Mesa> mesas = mesaRepository.findAll().stream().filter(m -> !m.esBarra()).toList();
        mesas.stream().filter(m -> m.getCodigoQr() == null).forEach(Mesa::renovarCodigoQr); // las anteriores a la 1.0.11
        return mesas.stream().sorted(Comparator.comparing(Mesa::getNumero)).map(MesaServiceImpl::qr).toList();
    }

    @Override
    @Transactional
    public MesaQrDto renovarQr(Long id) {
        Mesa mesa = findById(id);
        mesa.renovarCodigoQr();
        return qr(mesa);
    }

    private static MesaQrDto qr(Mesa m) {
        return new MesaQrDto(m.getId(), m.getNumero(), m.getZona() == null ? null : m.getZona().getNombre(), m.getCodigoQr());
    }

    // ── helpers ───────────────────────────────────────────────

    private Mesa findById(Long id) {
        return mesaRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Mesa no encontrada: " + id));
    }

    /** También lo usa ZonaService para devolver el plano. */
    public static MesaDto toDto(Mesa m) {
        MesaDto dto = new MesaDto();
        dto.setId(m.getId());
        dto.setNumero(m.getNumero());
        dto.setCapacidad(m.getCapacidad());
        dto.setEstado(m.getEstado());
        dto.setPosX(m.getPosX());
        dto.setPosY(m.getPosY());
        if (m.getZona() != null) {
            dto.setZonaId(m.getZona().getId());
            dto.setZonaNombre(m.getZona().getNombre());
        }
        dto.setForma(m.getForma());
        dto.setGirada(m.getGirada());
        return dto;
    }
}