package com.costasruben.ovellanegra.verifactu;

import com.costasruben.ovellanegra.entities.RegistroFacturacion;
import com.costasruben.ovellanegra.entities.Restaurante;
import com.costasruben.ovellanegra.enums.EstadoRegistro;
import com.costasruben.ovellanegra.enums.OperacionRegistro;
import com.costasruben.ovellanegra.repository.RegistroFacturacionRepository;
import com.costasruben.ovellanegra.repository.RestauranteRepository;
import com.costasruben.ovellanegra.tenant.TenantRunner;
import com.costasruben.ovellanegra.verifactu.VerifactuXml.Linea;
import com.costasruben.ovellanegra.verifactu.VerifactuXml.Respuesta;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Envía a la AEAT los registros PENDIENTES de cada restaurante, en lotes de hasta 1000 y respetando
 * el tiempo de espera entre envíos que marca cada respuesta. Sin {@code verifactu.url} no envía nada.
 * Con certificado (PKCS12) la conexión es TLS mutua: el certificado del SaaS, que presenta en nombre
 * de cada restaurante por apoderamiento o colaboración social.
 */
@Component
public class VerifactuEnvio {

    private static final Logger log = LoggerFactory.getLogger(VerifactuEnvio.class);
    static final Duration ESPERA_POR_DEFECTO = Duration.ofSeconds(60);
    /** «El registro de facturación ya ha sido dado de baja». */
    private static final String YA_ANULADA = "3001";
    static final Duration ESPERA_TRAS_RECHAZO_DEL_ENVIO = Duration.ofMinutes(15);

    private final RegistroFacturacionRepository registros;
    private final RestauranteRepository restaurantes;
    private final TenantRunner tenantRunner;
    private final URI url;
    private final HttpClient http;
    private final Clock reloj;
    // shortcut: ritmo y envío en memoria de un solo proceso; con varias instancias del backend hace falta un cerrojo compartido (p. ej. ShedLock).
    private final Map<Long, Instant> proximoEnvio = new ConcurrentHashMap<>();

    @Autowired
    public VerifactuEnvio(RegistroFacturacionRepository registros, RestauranteRepository restaurantes,
                          TenantRunner tenantRunner, @Value("${verifactu.url:}") String url,
                          @Value("${verifactu.certificado.ruta:}") String certificado,
                          @Value("${verifactu.certificado.contrasena:}") String contrasena) {
        this(registros, restaurantes, tenantRunner, url, cliente(certificado, contrasena), Clock.systemUTC());
    }

    VerifactuEnvio(RegistroFacturacionRepository registros, RestauranteRepository restaurantes,
                   TenantRunner tenantRunner, String url, HttpClient http, Clock reloj) {
        this.registros = registros;
        this.restaurantes = restaurantes;
        this.tenantRunner = tenantRunner;
        this.url = url.isBlank() ? null : URI.create(url);
        this.http = http;
        this.reloj = reloj;
    }

    private static HttpClient cliente(String certificado, String contrasena) {
        HttpClient.Builder b = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20));
        if (certificado.isBlank()) return b.build();
        try (InputStream in = Files.newInputStream(Path.of(certificado))) {
            KeyStore ks = KeyStore.getInstance("PKCS12");
            ks.load(in, contrasena.toCharArray());
            KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            kmf.init(ks, contrasena.toCharArray());
            SSLContext ssl = SSLContext.getInstance("TLS");
            ssl.init(kmf.getKeyManagers(), null, null);
            return b.sslContext(ssl).build();
        } catch (Exception e) {
            // Sin el certificado no hay envío posible: mejor no arrancar que acumular registros sin avisar.
            throw new IllegalStateException("No se puede cargar el certificado de Verifactu: " + e.getMessage(), e);
        }
    }

    @Scheduled(fixedDelayString = "${verifactu.intervalo-ms:30000}", initialDelayString = "${verifactu.intervalo-ms:30000}")
    public void enviarPendientes() {
        if (url == null) return;
        for (Long id : registros.restaurantesConPendientes()) {
            try {
                enviar(id);
            } catch (RuntimeException e) {
                log.error("Verifactu: fallo enviando los registros del restaurante {}", id, e);
            }
        }
    }

    private record Lote(String nif, String razon, List<Long> ids, String sobre) {}

    /** Un envío del restaurante si ya pasó su tiempo de espera. La llamada HTTP va fuera de transacción. */
    void enviar(Long restauranteId) {
        Instant ahora = reloj.instant();
        if (proximoEnvio.getOrDefault(restauranteId, Instant.MIN).isAfter(ahora)) return;
        Lote lote = tenantRunner.enTenant(restauranteId, () -> {
            Restaurante r = restaurantes.findById(restauranteId).orElseThrow();
            List<RegistroFacturacion> pendientes = registros.findByEstadoOrderByIdAsc(EstadoRegistro.PENDIENTE, Limit.of(1000));
            if (pendientes.isEmpty()) return null;
            // Un envío lleva un único obligado: si el restaurante cambió de NIF, los del NIF viejo van primero y solos.
            String nif = pendientes.getFirst().getNifEmisor();
            List<RegistroFacturacion> mismos = pendientes.stream().takeWhile(g -> g.getNifEmisor().equals(nif)).toList();
            return new Lote(nif, r.getRazonSocial(), mismos.stream().map(RegistroFacturacion::getId).toList(),
                    VerifactuXml.sobre(nif, r.getRazonSocial(), mismos.stream().map(RegistroFacturacion::getXml).toList()));
        });
        if (lote == null) return;

        Respuesta respuesta;
        try {
            HttpResponse<String> res = http.send(HttpRequest.newBuilder(url)
                            .timeout(Duration.ofSeconds(60))
                            .header("Content-Type", "text/xml; charset=UTF-8")
                            .header("SOAPAction", "\"\"")
                            .POST(HttpRequest.BodyPublishers.ofString(lote.sobre(), StandardCharsets.UTF_8)).build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            respuesta = leer(res);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        } catch (Exception e) {
            fallo(restauranteId, lote, "Sin respuesta de la AEAT: " + e.getMessage(), ESPERA_POR_DEFECTO);
            return;
        }
        if (respuesta.fault() != null) {
            // Un SOAP Fault rechaza el envío entero (esquema, certificado, apoderamiento...): los registros
            // siguen PENDIENTES con el motivo a la vista, y se reintenta más tarde.
            boolean delCliente = respuesta.fault().contains("Client");
            fallo(restauranteId, lote, "Envío rechazado por la AEAT: " + respuesta.faultString(),
                    delCliente ? ESPERA_TRAS_RECHAZO_DEL_ENVIO : ESPERA_POR_DEFECTO);
            return;
        }
        proximoEnvio.put(restauranteId, ahora.plusSeconds(
                respuesta.tiempoEsperaSegundos() == null ? ESPERA_POR_DEFECTO.toSeconds() : respuesta.tiempoEsperaSegundos()));
        // Un envío puede llevar el alta y la anulación de la misma factura: el número solo no basta para emparejar.
        Map<String, Linea> porRegistro = respuesta.lineas().stream()
                .collect(Collectors.toMap(l -> clave(l.numSerie(), "Anulacion".equals(l.operacion())), Function.identity(), (a, b) -> b));
        tenantRunner.enTenant(restauranteId, () -> {
            for (RegistroFacturacion g : registros.findAllById(lote.ids())) aplicar(g, porRegistro.get(clave(g.getNumSerieFactura(), esAnulacion(g))), respuesta.csv());
            return null;
        });
        log.info("Verifactu: restaurante {} envió {} registros ({})", restauranteId, lote.ids().size(), respuesta.estadoEnvio());
    }

    private static boolean esAnulacion(RegistroFacturacion g) {
        return g.getOperacion() == OperacionRegistro.ANULACION;
    }

    private static String clave(String numSerie, boolean anulacion) {
        return (anulacion ? "Anulacion " : "Alta ") + numSerie;
    }

    private static Respuesta leer(HttpResponse<String> res) {
        try {
            return VerifactuXml.leerRespuesta(res.body());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("HTTP " + res.statusCode() + " sin respuesta SOAP legible", e);
        }
    }

    static void aplicar(RegistroFacturacion g, Linea linea, String csv) {
        if (linea == null) {
            g.fallo("La respuesta de la AEAT no trae este registro");
            return;
        }
        String error = linea.codigoError() == null ? null : linea.codigoError() + ": " + linea.descripcionError();
        String estado = linea.estado();
        // Reenvío de algo que la AEAT ya tenía (p. ej. se perdió la respuesta): vale su estado original.
        if (esAnulacion(g)) {
            if ("Incorrecto".equals(estado) && ("Anulada".equals(linea.estadoDuplicado()) || YA_ANULADA.equals(linea.codigoError())))
                estado = "Correcto";
        } else if ("Incorrecto".equals(estado) && linea.estadoDuplicado() != null)
            estado = switch (linea.estadoDuplicado()) {
                case "Correcta" -> "Correcto";
                case "AceptadaConErrores" -> "AceptadoConErrores";
                default -> estado;
            };
        switch (estado) {
            case "Correcto" -> g.resultado(EstadoRegistro.ACEPTADO, csv, null);
            case "AceptadoConErrores" -> g.resultado(EstadoRegistro.ACEPTADO_CON_ERRORES, csv, error);
            default -> g.resultado(EstadoRegistro.RECHAZADO, null, error);
        }
    }

    private void fallo(Long restauranteId, Lote lote, String error, Duration espera) {
        log.warn("Verifactu: restaurante {}: {}", restauranteId, error);
        proximoEnvio.put(restauranteId, reloj.instant().plus(espera));
        tenantRunner.enTenant(restauranteId, () -> {
            registros.findAllById(lote.ids()).forEach(g -> g.fallo(error));
            return null;
        });
    }
}
