package com.costasruben.ovellanegra.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * Frena a quien prueba el PIN de un restaurante a ciegas. Desde el quinto fallo seguido hay que esperar, el doble cada
 * vez, hasta una hora: así recorrer los PIN de 4 cifras lleva más de un año. Solo afecta a entrar; los TPV
 * registrados y las sesiones abiertas siguen. Vive en memoria: vale mientras haya un solo proceso.
 */
@Component
public class IntentosPin {

    static final int FALLOS_LIBRES = 4;
    static final Duration ESPERA_MAXIMA = Duration.ofHours(1);
    /** Sin fallos en este tiempo se empieza de cero: los despistes sueltos no se acumulan. */
    static final Duration OLVIDO = Duration.ofHours(24);

    private record Intentos(int fallos, Instant ultimo, Instant bloqueadoHasta) {}

    /** Por id de restaurante o por {@link #propietario}. Solo los que existen: no crece con lo que se invente quien llama. */
    private final Map<Object, Intentos> porAcceso = new HashMap<>();
    private final Clock reloj;

    @Autowired
    public IntentosPin() {
        this(Clock.systemUTC());
    }

    IntentosPin(Clock reloj) {
        this.reloj = reloj;
    }

    /** La clave de un dueño: sus ids se repiten con los de los restaurantes. */
    static Object propietario(Long id) {
        return "P" + id;
    }

    /** Si el PIN es bueno; 423 si toca esperar, sin llegar a mirarlo. */
    public boolean comprobar(Object acceso, BooleanSupplier pinBueno) {
        Intentos intento = apuntar(acceso);
        if (pinBueno.getAsBoolean()) {
            olvidar(acceso);
            return true;
        }
        if (intento.fallos() > FALLOS_LIBRES) throw bloqueado(intento);
        return false;
    }

    public synchronized void olvidar(Object acceso) {
        porAcceso.remove(acceso);
    }

    /** Cuenta el intento como fallo antes de mirar el PIN: muchas peticiones a la vez no se saltan el límite. */
    private synchronized Intentos apuntar(Object acceso) {
        Instant ahora = reloj.instant();
        Intentos previo = porAcceso.get(acceso);
        if (previo != null && previo.bloqueadoHasta().isAfter(ahora)) throw bloqueado(previo);
        int fallos = previo == null || previo.ultimo().plus(OLVIDO).isBefore(ahora) ? 1 : previo.fallos() + 1;
        Intentos intento = new Intentos(fallos, ahora, ahora.plus(espera(fallos)));
        porAcceso.put(acceso, intento);
        return intento;
    }

    static Duration espera(int fallos) {
        if (fallos <= FALLOS_LIBRES) return Duration.ZERO;
        long minutos = 1L << Math.min(fallos - FALLOS_LIBRES - 1, 6);
        return Duration.ofMinutes(Math.min(minutos, ESPERA_MAXIMA.toMinutes()));
    }

    private ResponseStatusException bloqueado(Intentos i) {
        long segundos = (Duration.between(reloj.instant(), i.bloqueadoHasta()).toMillis() + 999) / 1000;
        return new ResponseStatusException(HttpStatus.LOCKED, "Demasiados intentos. Prueba en "
                + (segundos <= 90 ? segundos + " s." : (segundos + 59) / 60 + " min."));
    }
}
