package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.entities.SerieTicket;
import com.costasruben.ovellanegra.entities.Ticket;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.repository.SerieTicketRepository;
import com.costasruben.ovellanegra.repository.TicketRepository;
import com.costasruben.ovellanegra.security.Sesion;
import com.costasruben.ovellanegra.tenant.TenantContext;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Quien llame aquí va en {@code READ_COMMITTED}. Con el nivel por defecto de MySQL, buscar bloqueando algo que aún no
 * existe bloquea también el hueco: dos restaurantes que estrenan serie o cadena de Verifactu a la vez se cortan el cobro.
 * <p>
 * Numeración correlativa de tickets, una serie por dispositivo (TPV1, TPV2...) y
 * WEB para lo cobrado sin dispositivo. Al tener cada TPV su propia serie, dos
 * dispositivos sin conexión nunca generan el mismo número. Un local que comparte NIF con
 * otro lleva además su prefijo ({@link com.costasruben.ovellanegra.entities.Restaurante#serie}).
 */
@Service
public class NumeracionTicketService {

    public static final String SERIE_WEB = "WEB";

    private final SerieTicketRepository serieRepository;
    private final TicketRepository ticketRepository;
    private final RestauranteRepository restauranteRepository;

    public NumeracionTicketService(SerieTicketRepository serieRepository, TicketRepository ticketRepository,
                                   RestauranteRepository restauranteRepository) {
        this.serieRepository = serieRepository;
        this.ticketRepository = ticketRepository;
        this.restauranteRepository = restauranteRepository;
    }

    /**
     * Asigna serie y número al ticket. Con {@code numeroDispositivo} (cobro hecho sin
     * conexión) se respeta el que usó el TPV, o 409 si ya existe; sin él, toca el siguiente de la serie.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void asignar(Ticket ticket, Long numeroDispositivo) {
        if (ticket.getNumero() != null) return;
        asignarEnSerie(ticket, serieActual(), numeroDispositivo);
    }

    /** Las facturas completas llevan serie propia, la del dispositivo con una F (TPV1F-000012): la ley las separa de las simplificadas. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void asignarCompleta(Ticket completa, String serie) {
        asignarEnSerie(completa, serie.endsWith("F") ? serie : serie + "F", null);
    }

    public static String serieActual() {
        return Sesion.actual().map(Sesion::serie).orElse(SERIE_WEB);
    }

    /** Las rectificativas llevan serie propia: la de la factura original con una R (TPV1R-000003). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void asignarRectificativa(Ticket rectificativa, String serieOriginal) {
        asignarEnSerie(rectificativa, serieOriginal + "R", null);
    }

    private void asignarEnSerie(Ticket ticket, String base, Long numeroDispositivo) {
        // Un cobro a la vez por restaurante desde aquí hasta el commit: sin esto, los dos primeros cobros de
        // una serie la crean a la vez (interbloqueo en MySQL), y la cadena Verifactu que viene después también lo pide.
        String serie = restauranteRepository.bloquear(TenantContext.requerido()).map(r -> r.serie(base)).orElse(base);
        SerieTicket s = serieRepository.findBySerie(serie)
                .orElseGet(() -> serieRepository.saveAndFlush(new SerieTicket(serie)));
        long numero;
        if (numeroDispositivo != null) {
            if (ticketRepository.existsBySerieAndNumero(serie, numeroDispositivo))
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "El ticket " + formatear(serie, numeroDispositivo) + " ya existe.");
            numero = numeroDispositivo;
            s.setUltimo(Math.max(s.getUltimo(), numero));
        } else {
            numero = s.getUltimo() + 1;
            s.setUltimo(numero);
        }
        ticket.setSerie(serie);
        ticket.setNumero(numero);
        ticket.setNumeroCompleto(formatear(serie, numero));
    }

    static String formatear(String serie, long numero) {
        return serie + "-" + String.format("%06d", numero);
    }
}
