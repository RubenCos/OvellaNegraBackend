package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.PuenteRequest;
import com.costasruben.ovellanegra.dto.RedLocalDto;
import com.costasruben.ovellanegra.entities.Dispositivo;
import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.exception.RestauranteException;
import com.costasruben.ovellanegra.repository.DispositivoRepository;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.security.Sesion;
import com.costasruben.ovellanegra.tenant.TenantContext;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;

/**
 * La red del local: con qué clave se hablan los equipos y cuál hace de puente. Los mensajes no pasan por aquí; el
 * servidor solo les dice cómo encontrarse mientras hay internet, para cuando no la haya.
 */
@Service
public class RedService {

    private static final SecureRandom AZAR = new SecureRandom();

    private final RestauranteRepository restaurantes;
    private final DispositivoRepository dispositivos;
    private final TiempoRealPublisher tiempoReal;

    public RedService(RestauranteRepository restaurantes, DispositivoRepository dispositivos, TiempoRealPublisher tiempoReal) {
        this.restaurantes = restaurantes;
        this.dispositivos = dispositivos;
        this.tiempoReal = tiempoReal;
    }

    @Transactional
    public RedLocalDto obtener(Sesion quien) {
        // Bloqueado: la primera vez, dos equipos que preguntan a la vez tienen que llevarse la misma clave.
        Restaurante r = bloqueado();
        if (r.getClaveRed() == null) r.setClaveRed(claveNueva());
        return dto(r, quien);
    }

    /** Lo decide el encargado en el propio TPV que hará de puente. Quitarlo se puede desde cualquiera. */
    @Transactional
    public RedLocalDto ponerPuente(Sesion quien, PuenteRequest req) {
        Restaurante r = bloqueado();
        if (r.getClaveRed() == null) r.setClaveRed(claveNueva());
        if (req.activo()) r.cambiarPuente(quien.dispositivoId(), String.join(",", req.direcciones()));
        else r.cambiarPuente(null, null);
        tiempoReal.red();
        return dto(r, quien);
    }

    /** El puente dice dónde está cada vez que arranca: el router puede haberle cambiado la dirección. */
    @Transactional
    public RedLocalDto anunciar(Sesion quien, PuenteRequest req) {
        Restaurante r = bloqueado();
        if (!quien.dispositivoId().equals(r.getPuenteId())) throw new RestauranteException("Este equipo ya no hace de puente.");
        String direcciones = String.join(",", req.direcciones());
        if (!direcciones.equals(r.getPuenteDirecciones())) {
            r.cambiarPuente(r.getPuenteId(), direcciones);
            tiempoReal.red();
        }
        return dto(r, quien);
    }

    /** Un equipo dado de baja conoce la clave: se cambia, y los demás piden la nueva. */
    @Transactional
    public void alDarDeBaja(Long dispositivoId) {
        Restaurante r = bloqueado();
        if (r.getClaveRed() == null) return;
        r.setClaveRed(claveNueva());
        if (dispositivoId.equals(r.getPuenteId())) r.cambiarPuente(null, null);
        tiempoReal.red();
    }

    private RedLocalDto dto(Restaurante r, Sesion quien) {
        Dispositivo yo = dispositivos.findById(quien.dispositivoId())
                .orElseThrow(() -> new EntityNotFoundException("Dispositivo no encontrado"));
        RedLocalDto.Puente puente = r.getPuenteId() == null ? null : dispositivos.findById(r.getPuenteId())
                .map(p -> new RedLocalDto.Puente(p.getSerie(), p.getNombre(),
                        r.getPuenteDirecciones().isEmpty() ? List.of() : List.of(r.getPuenteDirecciones().split(","))))
                .orElse(null);
        return new RedLocalDto(r.getClaveRed(), yo.getSerie(), yo.getNombre(), yo.getTipo(), puente);
    }

    private Restaurante bloqueado() {
        return restaurantes.bloquear(TenantContext.requerido())
                .orElseThrow(() -> new EntityNotFoundException("Restaurante no encontrado"));
    }

    /** 256 bits, para AES-GCM. */
    private static String claveNueva() {
        byte[] clave = new byte[32];
        AZAR.nextBytes(clave);
        return Base64.getEncoder().encodeToString(clave);
    }
}
