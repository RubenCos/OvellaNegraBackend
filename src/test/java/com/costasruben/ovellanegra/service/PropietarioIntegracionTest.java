package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.dto.*;
import com.costasruben.ovellanegra.entities.*;
import com.costasruben.ovellanegra.repository.*;
import com.costasruben.ovellanegra.security.JwtService;
import com.costasruben.ovellanegra.tenant.StompTenantInterceptor;
import com.costasruben.ovellanegra.tenant.TenantRunner;
import com.costasruben.ovellanegra.verifactu.VerifactuService;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Un dueño con dos locales y otro con uno, contra la BD: qué puede abrir cada uno y qué suman sus cifras. */
@SpringBootTest
@AutoConfigureMockMvc
class PropietarioIntegracionTest {

    private static final LocalDate HOY = LocalDate.now(VerifactuService.ZONA), AYER = HOY.minusDays(1);

    @Autowired private MockMvc mockMvc;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtService jwtService;
    @Autowired private TenantRunner tenantRunner;
    @Autowired private PropietarioService servicio;
    @Autowired private InformesService informes;
    @Autowired private StompTenantInterceptor stomp;
    @Autowired private PropietarioRepository propietarios;
    @Autowired private RestauranteRepository restaurantes;
    @Autowired private MesaRepository mesas;
    @Autowired private TicketRepository tickets;
    @Autowired private CierreCajaRepository cierres;
    @Autowired private DispositivoRepository dispositivos;

    private final String sufijo = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    private Propietario ana, bea;
    private Restaurante uno, dos, ajeno;
    private String deAna, deBea, plataforma;

    @BeforeEach
    void preparar() throws Exception {
        ana = propietarios.save(new Propietario("Ana", "ANA" + sufijo, passwordEncoder.encode("123456")));
        bea = propietarios.save(new Propietario("Bea", "BEA" + sufijo, passwordEncoder.encode("654321")));
        uno = local("A", ana, "B12345674", "Uno SL");
        dos = local("B", ana, "12345678Z", "Dos SL");
        ajeno = local("C", bea, null, null);
        deAna = entrar("ana" + sufijo, "123456");
        deBea = entrar(bea.getCodigo(), "654321");
        plataforma = jwtService.generarTokenPlataforma("operador");
    }

    private Restaurante local(String n, Propietario p, String nif, String razon) {
        Restaurante r = new Restaurante(n + " " + sufijo, "test-p" + n.toLowerCase() + "-" + sufijo.toLowerCase(), "P" + n + sufijo, passwordEncoder.encode("9999"), false);
        r.cambiarDatosFiscales(nif, razon, null);
        r.setPropietarioId(p.getId());
        return restaurantes.save(r);
    }

    @AfterEach
    void limpiar() {
        for (Restaurante r : List.of(uno, dos, ajeno)) {
            en(r, () -> {
                tickets.deleteAll(tickets.findAll().stream().filter(t -> t.getTicketRectificado() != null || t.getTicketOrigen() != null).toList());
                tickets.deleteAll();
                mesas.deleteAll();
                cierres.deleteAll();
                dispositivos.deleteAll();
                return null;
            });
            restaurantes.deleteById(r.getId());
        }
        propietarios.deleteAll(List.of(ana, bea));
    }

    private <T> T en(Restaurante r, Supplier<T> accion) {
        return tenantRunner.enTenant(r.getId(), accion);
    }

    private ResultActions pide(HttpMethod metodo, String ruta, String token, String cuerpo) throws Exception {
        var b = request(metodo, ruta);
        if (token != null) b.header("Authorization", "Bearer " + token);
        if (cuerpo != null) b.contentType(MediaType.APPLICATION_JSON).content(cuerpo);
        return mockMvc.perform(b);
    }

    private ResultActions ve(String ruta, String token) throws Exception {
        return pide(HttpMethod.GET, ruta, token, null);
    }

    private static String leer(ResultActions r, String ruta) throws Exception {
        return JsonPath.read(r.andReturn().getResponse().getContentAsString(), ruta).toString();
    }

    private String entrar(String codigo, String pin) throws Exception {
        return leer(pide(HttpMethod.POST, "/api/auth/login", null, "{\"codigo\":\"" + codigo + "\",\"pin\":\"" + pin + "\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.propietario").value(true)), "$.token");
    }

    private ResultActions abrir(Restaurante r, String token) throws Exception {
        return pide(HttpMethod.POST, "/api/propietario/locales/" + r.getId() + "/entrar", token, null);
    }

    // ── Quién abre qué ──────────────────────────────────────────

    @Test
    void elDuenoVeSoloSusLocales_yEntraEnElQueElige() throws Exception {
        ve("/api/propietario", deAna).andExpect(status().isOk())
                .andExpect(jsonPath("$.locales.length()").value(2)).andExpect(jsonPath("$.locales[0].nombre").value(uno.getNombre()));
        String token = leer(abrir(dos, deAna).andExpect(status().isOk()).andExpect(jsonPath("$.propietario").value(false)), "$.token");
        ve("/api/config/marca", token).andExpect(status().isOk()).andExpect(jsonPath("$.nombre").value(dos.getNombre()));
    }

    @Test
    void elLocalDeOtro_noSeAbreNiSeSuma() throws Exception {
        abrir(ajeno, deAna).andExpect(status().isNotFound());
        venta(ajeno, HOY, "F2", 1, "50.00", null);
        assertThat(servicio.ventas(ana.getId(), AYER, HOY).total().total()).isEqualByComparingTo("0");
        assertThat(servicio.facturas(ana.getId(), HOY)).isEmpty();
        assertThat(servicio.facturasCsv(ana.getId(), AYER, HOY)).doesNotContain(ajeno.getNombre());
    }

    @Test
    void cadaTokenSoloSirveParaLoSuyo() throws Exception {
        for (String ruta : List.of("/api/informes/resumen", "/api/caja/hoy", "/api/mesas", "/api/carta", "/api/config/marca", "/api/plataforma/restaurantes", "/api/plataforma/propietarios"))
            ve(ruta, deAna).andExpect(status().isForbidden());
        String admin = jwtService.generarToken(uno.getCodigo(), uno.getId());
        String dentro = leer(abrir(uno, deAna), "$.token");
        for (String token : List.of(admin, dentro, plataforma)) ve("/api/propietario", token).andExpect(status().isForbidden());
        ve("/api/propietario", null).andExpect(status().isUnauthorized());
        ve("/api/plataforma/propietarios", admin).andExpect(status().isForbidden());
    }

    @Test
    void alQuitarleUnLocalODarloDeBaja_susSesionesSeCortan() throws Exception {
        String dentro = leer(abrir(uno, deAna), "$.token"), otra = leer(abrir(dos, deAna), "$.token");
        ve("/api/mesas", dentro).andExpect(status().isOk());

        pide(HttpMethod.PATCH, "/api/plataforma/restaurantes/" + uno.getId() + "/propietario", plataforma, "{\"propietarioId\":null}").andExpect(status().isOk());
        ve("/api/mesas", dentro).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.codigo").value("ACCESO_RETIRADO"));
        ve("/api/mesas", otra).andExpect(status().isOk());

        pide(HttpMethod.PATCH, "/api/plataforma/propietarios/" + ana.getId(), plataforma, "{\"activo\":false}").andExpect(status().isOk());
        ve("/api/mesas", otra).andExpect(status().isUnauthorized());
        ve("/api/propietario", deAna).andExpect(status().isUnauthorized());
        pide(HttpMethod.POST, "/api/auth/login", null, "{\"codigo\":\"" + ana.getCodigo() + "\",\"pin\":\"123456\"}").andExpect(status().isUnauthorized());
        // El local sigue: se entra con su propio código.
        pide(HttpMethod.POST, "/api/auth/login", null, "{\"codigo\":\"" + dos.getCodigo() + "\",\"pin\":\"9999\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.propietario").value(false));
    }

    @Test
    void pinMalo_mismoMensajeYSeBloquea() throws Exception {
        String malo = "{\"codigo\":\"" + ana.getCodigo() + "\",\"pin\":\"000000\"}";
        for (int i = 0; i < 4; i++)
            pide(HttpMethod.POST, "/api/auth/login", null, malo).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error").value("Código o PIN incorrectos"));
        pide(HttpMethod.POST, "/api/auth/login", null, malo).andExpect(status().isLocked());
        pide(HttpMethod.POST, "/api/auth/login", null, malo.replace("000000", "123456")).andExpect(status().isLocked());
        // Que la plataforma le ponga otro PIN lo desbloquea.
        pide(HttpMethod.POST, "/api/plataforma/propietarios/" + ana.getId() + "/pin", plataforma, "{\"pin\":\"777777\"}").andExpect(status().isNoContent());
        entrar(ana.getCodigo(), "777777");
    }

    @Test
    void cambiarSuPin_pideElActualYSeisCifras() throws Exception {
        pide(HttpMethod.PATCH, "/api/propietario/pin", deAna, "{\"actual\":\"999999\",\"nuevo\":\"888888\"}").andExpect(status().isBadRequest());
        pide(HttpMethod.PATCH, "/api/propietario/pin", deAna, "{\"actual\":\"123456\",\"nuevo\":\"8888\"}").andExpect(status().isBadRequest());
        pide(HttpMethod.PATCH, "/api/propietario/pin", deAna, "{\"actual\":\"123456\",\"nuevo\":\"888888\"}").andExpect(status().isNoContent());
        entrar(ana.getCodigo(), "888888");
    }

    @Test
    void unTokenDeDueno_noSeConectaAlCanalEnVivo() {
        StompHeaderAccessor acc = StompHeaderAccessor.create(StompCommand.CONNECT);
        acc.setSessionAttributes(new HashMap<>());
        acc.setNativeHeader("Authorization", "Bearer " + deAna);
        acc.setLeaveMutable(true);
        assertThatThrownBy(() -> stomp.preSend(MessageBuilder.createMessage(new byte[0], acc.getMessageHeaders()), null))
                .isInstanceOf(MessagingException.class).hasMessageContaining("establecimiento");
    }

    @Test
    void registrarUnEquipo_preguntaElLocalSiTieneVarios() throws Exception {
        String cuerpo = "{\"codigo\":\"%s\",\"pin\":\"%s\",\"nombre\":\"Cocina\",\"tipo\":\"COCINA\"%s}";
        pide(HttpMethod.POST, "/api/auth/dispositivo", null, cuerpo.formatted(ana.getCodigo(), "123456", "")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.codigo").value("ELIGE_LOCAL")).andExpect(jsonPath("$.locales.length()").value(2));
        pide(HttpMethod.POST, "/api/auth/dispositivo", null, cuerpo.formatted(ana.getCodigo(), "123456", ",\"restauranteId\":" + ajeno.getId())).andExpect(status().isBadRequest());
        pide(HttpMethod.POST, "/api/auth/dispositivo", null, cuerpo.formatted(ana.getCodigo(), "123456", ",\"restauranteId\":" + dos.getId()))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.slug").value(dos.getSlug()));
        assertThat((long) this.<Long>en(dos, dispositivos::count)).isEqualTo(1);
        assertThat((long) this.<Long>en(uno, dispositivos::count)).isZero();
        // Con uno solo no hay nada que preguntar.
        pide(HttpMethod.POST, "/api/auth/dispositivo", null, cuerpo.formatted(bea.getCodigo(), "654321", "")).andExpect(status().isCreated());
    }

    // ── Desde la plataforma ─────────────────────────────────────

    @Test
    void plataforma_noRepiteCodigosNiMezclaDemos() throws Exception {
        String nuevo = "{\"nombre\":\"X\",\"codigo\":\"%s\",\"pin\":\"%s\"}";
        pide(HttpMethod.POST, "/api/plataforma/propietarios", plataforma, nuevo.formatted(uno.getCodigo().toLowerCase(), "123456")).andExpect(status().isBadRequest());
        pide(HttpMethod.POST, "/api/plataforma/propietarios", plataforma, nuevo.formatted(ana.getCodigo(), "123456")).andExpect(status().isBadRequest());
        pide(HttpMethod.POST, "/api/plataforma/propietarios", plataforma, nuevo.formatted("X" + sufijo, "1234")).andExpect(status().isBadRequest());
        pide(HttpMethod.POST, "/api/plataforma/restaurantes", plataforma, "{\"nombre\":\"X\",\"slug\":\"x-" + sufijo.toLowerCase() + "\",\"codigo\":\""
                + ana.getCodigo() + "\",\"pin\":\"1234\",\"inventarioHabilitado\":false}").andExpect(status().isBadRequest());
        ajeno.marcarDemo();
        restaurantes.save(ajeno);
        pide(HttpMethod.PATCH, "/api/plataforma/restaurantes/" + ajeno.getId() + "/propietario", plataforma, "{\"propietarioId\":" + ana.getId() + "}").andExpect(status().isBadRequest());
        ve("/api/plataforma/propietarios", plataforma).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + ana.getId() + ")].locales.length()").value(2));
    }

    // ── Las cifras ──────────────────────────────────────────────

    private Ticket venta(Restaurante r, LocalDate dia, String tipo, long numero, String total, java.util.function.Consumer<Ticket> mas) {
        return en(r, () -> {
            Mesa mesa = mesas.findByNumero(1).orElseGet(() -> mesas.save(Mesa.builder().numero(1).capacidad(4).build()));
            BigDecimal t = new BigDecimal(total);
            Ticket f = Ticket.builder().mesa(mesa).serie("TPV1").numero(numero).numeroCompleto("TPV1-" + numero).tipoFactura(tipo).fechaExpedicion(dia)
                    .totalConIva(t).subtotal(Iva.base(t, new BigDecimal("10.00"))).pagado(true).metodoPago("TARJETA").build();
            if (mas != null) mas.accept(f);
            else f.getPagos().add(Pago.builder().ticket(f).importe(t).metodoPago(numero % 2 == 0 ? "EFECTIVO" : "TARJETA").fecha(dia.atTime(14, 0)).build());
            return tickets.save(f);
        });
    }

    @Test
    void elTotalEsLaSumaExactaDeCadaLocal_conDevolucionesAnuladasYCanjes() throws Exception {
        venta(uno, HOY, "F2", 1, "33.33", null);
        venta(uno, AYER, "F2", 2, "10.01", null);
        Ticket canjeada = venta(uno, HOY, "F2", 3, "20.00", null);
        venta(uno, HOY, "F3", 4, "20.00", f -> f.setTicketOrigen(canjeada)); // la misma venta: no suma
        venta(dos, HOY, "F2", 1, "66.67", null);
        Ticket devuelta = venta(dos, HOY, "F2", 2, "5.55", null);
        venta(dos, HOY, "R5", 3, "-5.55", f -> f.setTicketRectificado(devuelta));
        venta(dos, HOY, "F1", 4, "99.99", f -> f.setFechaAnulacion(LocalDateTime.now())); // anulada: no suma
        en(dos, () -> cierres.save(CierreCaja.builder().numero(7L).fechaInicio(AYER.atStartOfDay()).fechaFin(HOY.atTime(1, 0)).totalGeneral(new BigDecimal("66.67"))
                .fondoCaja(BigDecimal.ZERO).efectivoContado(BigDecimal.ZERO).descuadre(new BigDecimal("-2.00")).responsable("Leo").build()));

        VentasLocalesDto v = servicio.ventas(ana.getId(), AYER, HOY);
        InformeVentasDto a = en(uno, () -> informes.ventas(AYER, HOY)), b = en(dos, () -> informes.ventas(AYER, HOY));

        assertThat(v.locales()).extracting(VentasLocalDto::ventas).containsExactly(a, b); // lo mismo que ve cada local
        assertThat(v.total().total()).isEqualByComparingTo("130.01").isEqualByComparingTo(a.total().add(b.total()));
        assertThat(v.total().base()).isEqualByComparingTo(a.base().add(b.base()));
        assertThat(v.total().cuota()).isEqualByComparingTo(a.cuota().add(b.cuota())).isEqualByComparingTo(v.total().total().subtract(v.total().base()));
        assertThat(v.total().ventas()).isEqualTo(a.ventas() + b.ventas());
        assertThat(v.total().dias()).extracting(d -> d.total().toPlainString()).containsExactly("10.01", "120.00");
        assertThat(v.porNif()).extracting(VentasNifDto::nif).containsExactly("B12345674", "12345678Z");
        assertThat(v.porNif().stream().map(VentasNifDto::total).reduce(BigDecimal.ZERO, BigDecimal::add)).isEqualByComparingTo(v.total().total());
        assertThat(v.cobrado().total()).isEqualByComparingTo("135.56"); // la devolución de este ejemplo no lleva cobro
        assertThat(v.cobrado().efectivo().add(v.cobrado().tarjeta())).isEqualByComparingTo(v.cobrado().total());
        assertThat(v.locales().get(1).cierres()).singleElement().satisfies(c -> assertThat(c.descuadre()).isEqualByComparingTo("-2.00"));

        List<String> filas = Arrays.asList(servicio.facturasCsv(ana.getId(), AYER, HOY).split("\r\n"));
        assertThat(filas.getFirst()).startsWith("\uFEFFEstablecimiento;NIF del emisor;Número;");
        BigDecimal csv = filas.stream().skip(1).map(f -> f.split(";")).filter(f -> f[f.length - 1].equals("Sí"))
                .map(f -> new BigDecimal(f[10].replace(',', '.'))).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(csv).isEqualByComparingTo(v.total().total());
        assertThat(servicio.facturas(ana.getId(), HOY)).hasSize(7).extracting(FacturaLocalDto::local).containsOnly(uno.getNombre(), dos.getNombre());
        // Y por la API, con su token.
        ve("/api/propietario/ventas?desde=" + AYER + "&hasta=" + HOY, deAna).andExpect(status().isOk()).andExpect(jsonPath("$.total.total").value(130.01));
        ve("/api/propietario/ventas?desde=" + HOY + "&hasta=" + AYER, deAna).andExpect(status().isBadRequest());
    }

    @Test
    void unLocalSuspendido_saleEnLaListaPeroNoSeAbreNiSuma() throws Exception {
        venta(uno, HOY, "F2", 1, "10.00", null);
        venta(dos, HOY, "F2", 1, "20.00", null);
        dos.suspender("Impago");
        restaurantes.save(dos);
        ve("/api/propietario", deAna).andExpect(jsonPath("$.locales[1].activo").value(false));
        abrir(dos, deAna).andExpect(status().isBadRequest());
        assertThat(servicio.ventas(ana.getId(), HOY, HOY).total().total()).isEqualByComparingTo("10.00");
    }
}
