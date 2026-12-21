package com.costasruben.ovellanegra.verifactu;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Servicio VerifactuSOAP de pruebas: valida cada envío contra los XSD oficiales y responde con el
 * formato de RespuestaSuministro.xsd. Un envío que no cumple el esquema recibe un SOAP Fault 4102.
 */
final class SimuladorAeat implements AutoCloseable {

    private static final Pattern NUM_SERIE = Pattern.compile(
            "<sum1:RegistroAlta>.*?<sum1:NumSerieFactura>(.*?)</sum1:NumSerieFactura>", Pattern.DOTALL);

    private final HttpServer server;
    final List<String> recibidos = new CopyOnWriteArrayList<>();
    volatile Set<String> incorrectos = Set.of();
    volatile boolean caido;
    volatile int tiempoEspera = 60;

    SimuladorAeat() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/wlpl/TIKE-CONT/ws/SistemaFacturacion/VerifactuSOAP", this::atender);
        server.start();
    }

    String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/wlpl/TIKE-CONT/ws/SistemaFacturacion/VerifactuSOAP";
    }

    private void atender(HttpExchange ex) throws IOException {
        String sobre = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        recibidos.add(sobre);
        if (caido) {
            ex.sendResponseHeaders(503, -1);
            ex.close();
            return;
        }
        String respuesta;
        int estado = 200;
        try {
            EsquemaAeat.validarSobre(sobre);
            respuesta = respuesta(sobre);
        } catch (Exception e) {
            estado = 500;
            respuesta = "<env:Envelope xmlns:env=\"http://schemas.xmlsoap.org/soap/envelope/\"><env:Body><env:Fault>"
                    + "<faultcode>env:Client</faultcode><faultstring>Codigo[4102].El XML no cumple el esquema. "
                    + escapar(e.getMessage()) + "</faultstring></env:Fault></env:Body></env:Envelope>";
        }
        byte[] cuerpo = respuesta.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "text/xml; charset=UTF-8");
        ex.sendResponseHeaders(estado, cuerpo.length);
        ex.getResponseBody().write(cuerpo);
        ex.close();
    }

    private String respuesta(String sobre) {
        StringBuilder lineas = new StringBuilder();
        int malos = 0, total = 0;
        Matcher m = NUM_SERIE.matcher(sobre);
        while (m.find()) {
            total++;
            boolean mal = incorrectos.contains(m.group(1));
            if (mal) malos++;
            lineas.append("<tikR:RespuestaLinea><tikR:IDFactura><tik:NumSerieFactura>").append(m.group(1))
                    .append("</tik:NumSerieFactura></tikR:IDFactura><tikR:EstadoRegistro>")
                    .append(mal ? "Incorrecto</tikR:EstadoRegistro><tikR:CodigoErrorRegistro>1100</tikR:CodigoErrorRegistro>"
                            + "<tikR:DescripcionErrorRegistro>Valor o tipo incorrecto</tikR:DescripcionErrorRegistro>"
                            : "Correcto</tikR:EstadoRegistro>")
                    .append("</tikR:RespuestaLinea>");
        }
        String estado = malos == 0 ? "Correcto" : malos == total ? "Incorrecto" : "ParcialmenteCorrecto";
        return "<env:Envelope xmlns:env=\"http://schemas.xmlsoap.org/soap/envelope/\"><env:Body>"
                + "<tikR:RespuestaRegFactuSistemaFacturacion xmlns:tikR=\"https://www2.agenciatributaria.gob.es/static_files/common/internet/dep/aplicaciones/es/aeat/tike/cont/ws/RespuestaSuministro.xsd\""
                + " xmlns:tik=\"" + VerifactuXml.NS_SI + "\">"
                + (malos == total ? "" : "<tikR:CSV>SIM" + recibidos.size() + "</tikR:CSV>")
                + "<tikR:TiempoEsperaEnvio>" + tiempoEspera + "</tikR:TiempoEsperaEnvio>"
                + "<tikR:EstadoEnvio>" + estado + "</tikR:EstadoEnvio>" + lineas
                + "</tikR:RespuestaRegFactuSistemaFacturacion></env:Body></env:Envelope>";
    }

    private static String escapar(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
