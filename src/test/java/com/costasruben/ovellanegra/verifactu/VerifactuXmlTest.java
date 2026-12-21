package com.costasruben.ovellanegra.verifactu;

import com.costasruben.ovellanegra.verifactu.VerifactuXml.*;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VerifactuXmlTest {

    private static final Sistema SISTEMA = new Sistema("Productor SL", "B12345674", "1.0.8", "7");
    private static final LocalDate DIA = LocalDate.of(2024, 1, 1);

    private static Alta alta(String numSerie, String tipo, String cuota, String total, Anterior anterior, String fh) {
        return new Alta(new IdFactura("89890001K", numSerie, DIA), "Emisor & Cía", null, tipo, Relacion.NINGUNA, "Restauración",
                new BigDecimal("10"), new BigDecimal(total).subtract(new BigDecimal(cuota)), new BigDecimal(cuota),
                new BigDecimal(total), anterior, SISTEMA, fh);
    }

    // Ejemplos 6.1 y 6.2 del documento de la AEAT «especificaciones técnicas para generación de la huella» v0.1.2.
    @Test
    void huella_primerRegistro_coincideConElEjemploOficial() {
        Alta a = alta("12345678/G33", "F1", "12.35", "123.45", null, "2024-01-01T19:20:30+01:00");
        assertThat(VerifactuXml.huella(a)).isEqualTo("3C464DAF61ACB827C65FDA19F352A4E3BDC2C640E9E9FC4CC058073F38F12F60");
    }

    @Test
    void huella_registroEncadenado_coincideConElEjemploOficial() {
        Anterior anterior = new Anterior(new IdFactura("89890001K", "12345678/G33", DIA),
                "3C464DAF61ACB827C65FDA19F352A4E3BDC2C640E9E9FC4CC058073F38F12F60");
        Alta a = alta("12345679/G34", "F1", "12.35", "123.45", anterior, "2024-01-01T19:20:35+01:00");
        assertThat(VerifactuXml.huella(a)).isEqualTo("F7B94CFD8924EDFF273501B01EE5153E4CE8F259766F88CF6ACB8935802A2B97");
    }

    @Test
    void huella_cambiaSiCambiaCualquierDato() {
        Alta a = alta("A-1", "F2", "1.00", "11.00", null, "2024-01-01T19:20:30+01:00");
        Alta otroImporte = alta("A-1", "F2", "1.00", "11.01", null, "2024-01-01T19:20:30+01:00");
        assertThat(VerifactuXml.huella(a)).hasSize(64).isNotEqualTo(VerifactuXml.huella(otroImporte));
    }

    @Test
    void formatos_fechaImporteYHuso() {
        assertThat(VerifactuXml.fecha(LocalDate.of(2026, 3, 9))).isEqualTo("09-03-2026");
        assertThat(VerifactuXml.importe(new BigDecimal("-5.5"))).isEqualTo("-5.50");
        assertThat(VerifactuXml.fechaHoraHuso(OffsetDateTime.of(2026, 7, 1, 9, 5, 7, 900, ZoneOffset.ofHours(2))))
                .isEqualTo("2026-07-01T09:05:07+02:00");
    }

    @Test
    void sobre_conAltaF2YRectificativaR5_cumpleElEsquemaOficial() throws Exception {
        Alta f2 = alta("TPV1-000001", "F2", "1.00", "11.00", null, "2026-12-21T19:20:30+01:00");
        String h1 = VerifactuXml.huella(f2);
        Alta r5 = new Alta(new IdFactura("89890001K", "TPV1R-000001", DIA), "Emisor & Cía", null, "R5",
                new Relacion(f2.factura(), null, null, null), "Devolución", new BigDecimal("10"), new BigDecimal("-5.00"), new BigDecimal("-0.50"),
                new BigDecimal("-5.50"), new Anterior(f2.factura(), h1), SISTEMA, "2026-12-21T19:25:00+01:00");
        String sobre = VerifactuXml.sobre("89890001K", "Emisor & Cía",
                List.of(VerifactuXml.registroAlta(f2, h1), VerifactuXml.registroAlta(r5, VerifactuXml.huella(r5))));

        EsquemaAeat.validarSobre(sobre);
        assertThat(sobre).contains("Emisor &amp; Cía").contains("<sum1:PrimerRegistro>S</sum1:PrimerRegistro>")
                .contains("<sum1:TipoRectificativa>I</sum1:TipoRectificativa>")
                .contains("<sum1:Huella>" + h1 + "</sum1:Huella>");
    }

    // Ejemplo 6.3 del mismo documento: anulación encadenada.
    @Test
    void huella_anulacion_coincideConElEjemploOficial() {
        Anulacion a = new Anulacion(new IdFactura("89890001K", "12345679/G34", DIA), false, false,
                new Anterior(new IdFactura("89890001K", "12345679/G34", DIA),
                        "F7B94CFD8924EDFF273501B01EE5153E4CE8F259766F88CF6ACB8935802A2B97"),
                SISTEMA, "2024-01-01T19:20:40+01:00");
        assertThat(VerifactuXml.huella(a)).isEqualTo("177547C0D57AC74748561D054A9CEC14B4C4EA23D1BEFD6F2E69E3A388F90C68");
    }

    private static final IdFactura SIMPLIFICADA = new IdFactura("89890001K", "TPV1-000001", DIA);

    private static String completa(String tipo, Subsanacion subsanacion, Relacion relacion) {
        String signo = tipo.startsWith("R") ? "-" : "";
        Alta a = new Alta(new IdFactura("89890001K", "TPV1F-000001", DIA.plusDays(3)), "Emisor", subsanacion, tipo, relacion,
                "Servicio de restauración", BigDecimal.TEN, new BigDecimal(signo + "10.00"), new BigDecimal(signo + "1.00"),
                new BigDecimal(signo + "11.00"), null, SISTEMA, "2026-12-21T19:20:30+01:00");
        return VerifactuXml.registroAlta(a, VerifactuXml.huella(a));
    }

    @Test
    void completas_canje_devolucionYSubsanacion_cumplenElEsquemaOficial() throws Exception {
        Destinatario espanol = new Destinatario("Cliente & Hijos SL", null, "ES", "B12345674");
        Destinatario frances = new Destinatario("Client SARL", "02", null, "FR12345678901");
        Destinatario pasaporte = new Destinatario("John Smith", "03", "US", "X1234567");
        Destinatario noCensado = new Destinatario("Pepe", "07", "ES", "12345678Z");
        List<String> registros = List.of(
                completa("F1", null, new Relacion(null, null, null, espanol)),
                completa("F3", null, new Relacion(null, SIMPLIFICADA, DIA, frances)),
                completa("R1", null, new Relacion(SIMPLIFICADA, null, DIA, pasaporte)),
                completa("F1", new Subsanacion("X"), new Relacion(null, null, null, noCensado)),
                completa("F2", new Subsanacion(null), Relacion.NINGUNA));

        EsquemaAeat.validarSobre(VerifactuXml.sobre("89890001K", "Emisor", registros));
        assertThat(registros.get(0)).contains("<sum1:NombreRazon>Cliente &amp; Hijos SL</sum1:NombreRazon><sum1:NIF>B12345674</sum1:NIF>")
                .doesNotContain("Subsanacion").doesNotContain("FechaOperacion");
        assertThat(registros.get(1)).contains("<sum1:FacturasSustituidas><sum1:IDFacturaSustituida>")
                .contains("<sum1:FechaOperacion>01-01-2024</sum1:FechaOperacion>")
                .contains("<sum1:IDOtro><sum1:IDType>02</sum1:IDType><sum1:ID>FR12345678901</sum1:ID></sum1:IDOtro>");
        assertThat(registros.get(2)).contains("<sum1:CodigoPais>US</sum1:CodigoPais><sum1:IDType>03</sum1:IDType>");
        assertThat(registros.get(3)).contains("<sum1:Subsanacion>S</sum1:Subsanacion><sum1:RechazoPrevio>X</sum1:RechazoPrevio>");
        assertThat(registros.get(4)).contains("<sum1:Subsanacion>S</sum1:Subsanacion><sum1:TipoFactura>");
    }

    @Test
    void anulacion_cumpleElEsquemaOficial() throws Exception {
        Anulacion a = new Anulacion(SIMPLIFICADA, true, true, null, SISTEMA, "2026-12-21T19:20:30+01:00");
        String xml = VerifactuXml.registroAnulacion(a, VerifactuXml.huella(a));
        EsquemaAeat.validarSobre(VerifactuXml.sobre("89890001K", "Emisor", List.of(xml)));
        assertThat(xml).contains("<sum1:SinRegistroPrevio>S</sum1:SinRegistroPrevio><sum1:RechazoPrevio>S</sum1:RechazoPrevio>");
        Anulacion normal = new Anulacion(SIMPLIFICADA, false, false, null, SISTEMA, "2026-12-21T19:20:30+01:00");
        assertThat(VerifactuXml.registroAnulacion(normal, "X")).doesNotContain("SinRegistroPrevio").doesNotContain("RechazoPrevio");
    }

    @Test
    void sobre_sinNifDelProductor_noCumpleElEsquema() {
        Alta mal = new Alta(new IdFactura("89890001K", "A-1", DIA), "E", null, "F2", Relacion.NINGUNA, "R", BigDecimal.TEN,
                BigDecimal.TEN, BigDecimal.ONE, new BigDecimal("11"), null, new Sistema("P", "", "1", "1"),
                "2026-12-21T19:20:30+01:00");
        String sobre = VerifactuXml.sobre("89890001K", "E", List.of(VerifactuXml.registroAlta(mal, "X")));
        assertThatThrownBy(() -> EsquemaAeat.validarSobre(sobre)).hasMessageContaining("NIF");
    }

    @Test
    void leerRespuesta_conLineas() {
        Respuesta r = VerifactuXml.leerRespuesta("""
                <env:Envelope xmlns:env="http://schemas.xmlsoap.org/soap/envelope/"><env:Body>
                <tikR:RespuestaRegFactuSistemaFacturacion xmlns:tikR="urn:r" xmlns:tik="urn:i">
                <tikR:CSV>A-B-C</tikR:CSV><tikR:TiempoEsperaEnvio>90</tikR:TiempoEsperaEnvio>
                <tikR:EstadoEnvio>ParcialmenteCorrecto</tikR:EstadoEnvio>
                <tikR:RespuestaLinea><tikR:IDFactura><tik:IDEmisorFactura>X</tik:IDEmisorFactura>
                  <tik:NumSerieFactura>TPV1-000001</tik:NumSerieFactura></tikR:IDFactura>
                  <tikR:EstadoRegistro>Correcto</tikR:EstadoRegistro></tikR:RespuestaLinea>
                <tikR:RespuestaLinea><tikR:IDFactura><tik:NumSerieFactura>TPV1-000002</tik:NumSerieFactura></tikR:IDFactura>
                  <tikR:EstadoRegistro>Incorrecto</tikR:EstadoRegistro><tikR:CodigoErrorRegistro>1100</tikR:CodigoErrorRegistro>
                  <tikR:DescripcionErrorRegistro>Valor no permitido</tikR:DescripcionErrorRegistro></tikR:RespuestaLinea>
                </tikR:RespuestaRegFactuSistemaFacturacion></env:Body></env:Envelope>""");
        assertThat(r.fault()).isNull();
        assertThat(r.csv()).isEqualTo("A-B-C");
        assertThat(r.tiempoEsperaSegundos()).isEqualTo(90);
        assertThat(r.lineas()).extracting(Linea::numSerie, Linea::estado, Linea::codigoError)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("TPV1-000001", "Correcto", null),
                        org.assertj.core.groups.Tuple.tuple("TPV1-000002", "Incorrecto", "1100"));
    }

    @Test
    void leerRespuesta_soapFault() {
        Respuesta r = VerifactuXml.leerRespuesta("""
                <env:Envelope xmlns:env="http://schemas.xmlsoap.org/soap/envelope/"><env:Body><env:Fault>
                <faultcode>env:Client</faultcode><faultstring>Codigo[4102].El XML no cumple el esquema</faultstring>
                </env:Fault></env:Body></env:Envelope>""");
        assertThat(r.fault()).isEqualTo("env:Client");
        assertThat(r.faultString()).contains("4102");
    }

    @Test
    void leerRespuesta_rechazaDoctype() {
        assertThatThrownBy(() -> VerifactuXml.leerRespuesta("<!DOCTYPE x [<!ENTITY e SYSTEM \"file:///etc/passwd\">]><x>&e;</x>"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
