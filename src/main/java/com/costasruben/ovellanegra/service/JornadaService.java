package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.entities.Plato;
import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.repository.PlatoRepository;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.tenant.TenantRunner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Set;

/**
 * Prepara la carta de cada día: vuelven las raciones habituales, se quitan las sugerencias de ayer y cada menú sale
 * o no según el día de la semana. El día empieza a las 6:00, para no cortar a quien cierra de madrugada.
 */
@Service
public class JornadaService {

    private static final Logger log = LoggerFactory.getLogger(JornadaService.class);
    private static final int HORA_DE_INICIO = 6;

    private final RestauranteRepository restaurantes;
    private final PlatoRepository platos;
    private final TenantRunner tenantRunner;
    private final TiempoRealPublisher tiempoReal;

    public JornadaService(RestauranteRepository restaurantes, PlatoRepository platos, TenantRunner tenantRunner,
                          TiempoRealPublisher tiempoReal) {
        this.restaurantes = restaurantes;
        this.platos = platos;
        this.tenantRunner = tenantRunner;
        this.tiempoReal = tiempoReal;
    }

    /** El día de trabajo al que pertenece un momento: a las 2:00 todavía es ayer. */
    public static LocalDate dia(LocalDateTime momento) {
        return momento.minusHours(HORA_DE_INICIO).toLocalDate();
    }

    /** Se mira cada poco, y no solo a las 6:00: si el servidor estaba apagado a esa hora, se pone al día al arrancar. */
    @Scheduled(fixedDelayString = "${jornada.intervalo-ms:600000}", initialDelayString = "${jornada.espera-ms:15000}")
    public void prepararAtrasados() {
        LocalDate hoy = dia(LocalDateTime.now());
        for (Long id : restaurantes.conJornadaAnteriorA(hoy)) {
            try {
                preparar(id, hoy);
            } catch (RuntimeException e) {
                log.error("No se ha podido preparar el día del restaurante {}", id, e);
            }
        }
    }

    void preparar(Long restauranteId, LocalDate hoy) {
        tenantRunner.enTenant(restauranteId, () -> {
            Restaurante r = restaurantes.bloquear(restauranteId).orElseThrow();
            LocalDate anterior = r.getJornada();
            if (anterior != null && !anterior.isBefore(hoy)) return null; // ya está
            r.setJornada(hoy);
            // La primera vez no se sabe qué quedaba de ayer: se empieza a contar desde hoy sin tocar nada.
            if (anterior == null) return null;
            // De menor a mayor id: dos que tocan varios platos no se quedan esperando el uno al otro.
            Set<Long> cambiados = platos.idsQueCambianDeDia();
            cambiados.stream().sorted().forEach(id -> platos.bloquear(id).ifPresent(p -> p.empezarDia(hoy.getDayOfWeek())));
            if (!cambiados.isEmpty()) tiempoReal.carta();
            log.info("Restaurante {}: carta preparada para el {}", restauranteId, hoy);
            return null;
        });
    }

    /** Si un menú con esos días sale hoy. */
    static boolean saleHoy(Plato menu) {
        return menu.getDiasMenu().contains(dia(LocalDateTime.now()).getDayOfWeek());
    }
}
