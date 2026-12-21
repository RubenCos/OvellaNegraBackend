package com.costasruben.ovellanegra.verifactu;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;
import java.io.ByteArrayInputStream;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * Formato Verifactu según los documentos de la AEAT: huella (especificaciones v0.1.2),
 * registros de alta y de anulación, sobre SOAP del envío (SuministroLR.xsd) y respuesta (RespuestaSuministro.xsd).
 */
public final class VerifactuXml {

    public static final String NS_LR =
            "https://www2.agenciatributaria.gob.es/static_files/common/internet/dep/aplicaciones/es/aeat/tike/cont/ws/SuministroLR.xsd";
    public static final String NS_SI =
            "https://www2.agenciatributaria.gob.es/static_files/common/internet/dep/aplicaciones/es/aeat/tike/cont/ws/SuministroInformacion.xsd";
    private static final String NS_SOAP = "http://schemas.xmlsoap.org/soap/envelope/";
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd-MM-yyyy");
    private static final DateTimeFormatter FECHA_HORA_HUSO = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX");

    private VerifactuXml() {}

    /** Identificador de una factura: emisor, serie y número, fecha de expedición. */
    public record IdFactura(String nif, String numSerie, LocalDate fecha) {}

    /** Eslabón anterior de la cadena; null en el primer registro. */
    public record Anterior(IdFactura factura, String huella) {}

    public record Sistema(String nombreRazon, String nif, String version, String numeroInstalacion) {}

    /** Cliente de una factura completa: con {@code tipoId} null, un NIF español; si no, su código en la AEAT y el país. */
    public record Destinatario(String nombre, String tipoId, String pais, String identificacion) {}

    /**
     * Lo que relaciona una factura con otras y con su cliente; null lo que no lleva.
     * {@code fechaOperacion} solo cuando la venta fue otro día que la expedición.
     */
    public record Relacion(IdFactura rectificada, IdFactura sustituida, LocalDate fechaOperacion,
                           Destinatario destinatario) {
        public static final Relacion NINGUNA = new Relacion(null, null, null, null);
    }

    /**
     * Alta que corrige otra de la misma factura. {@code rechazoPrevio}: X si la AEAT no tiene la factura,
     * S si la tiene y rechazó la corrección anterior, null en los demás casos.
     */
    public record Subsanacion(String rechazoPrevio) {}

    /**
     * Datos de un registro de alta con un solo tipo de IVA. En una rectificativa por
     * diferencias los importes van en negativo. {@code subsanacion} es null en el alta inicial.
     */
    public record Alta(IdFactura factura, String razonEmisor, Subsanacion subsanacion, String tipoFactura,
                       Relacion relacion, String descripcion, BigDecimal tipoIva, BigDecimal base, BigDecimal cuota,
                       BigDecimal importeTotal, Anterior anterior, Sistema sistema, String fechaHoraHuso) {}

    /**
     * Anulación de una factura registrada. {@code sinRegistroPrevio}: la AEAT no llegó a tener su alta;
     * {@code rechazoPrevio}: ya se intentó anular y la AEAT lo rechazó.
     */
    public record Anulacion(IdFactura factura, boolean sinRegistroPrevio, boolean rechazoPrevio, Anterior anterior,
                            Sistema sistema, String fechaHoraHuso) {}

    public static String fecha(LocalDate fecha) {
        return FECHA.format(fecha);
    }

    public static String fechaHoraHuso(OffsetDateTime instante) {
        return FECHA_HORA_HUSO.format(instante.truncatedTo(ChronoUnit.SECONDS));
    }

    public static String importe(BigDecimal importe) {
        return importe.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    /** SHA-256 en hexadecimal y mayúsculas de la cadena «campo=valor&...» de un registro de alta. */
    public static String huella(Alta a) {
        return sha256("IDEmisorFactura=" + a.factura().nif().trim()
                + "&NumSerieFactura=" + a.factura().numSerie().trim()
                + "&FechaExpedicionFactura=" + fecha(a.factura().fecha())
                + "&TipoFactura=" + a.tipoFactura()
                + "&CuotaTotal=" + importe(a.cuota())
                + "&ImporteTotal=" + importe(a.importeTotal())
                + "&Huella=" + (a.anterior() == null ? "" : a.anterior().huella())
                + "&FechaHoraHusoGenRegistro=" + a.fechaHoraHuso());
    }

    /** Huella de un registro de anulación: sus propios campos y su propio orden. */
    public static String huella(Anulacion a) {
        return sha256("IDEmisorFacturaAnulada=" + a.factura().nif().trim()
                + "&NumSerieFacturaAnulada=" + a.factura().numSerie().trim()
                + "&FechaExpedicionFacturaAnulada=" + fecha(a.factura().fecha())
                + "&Huella=" + (a.anterior() == null ? "" : a.anterior().huella())
                + "&FechaHoraHusoGenRegistro=" + a.fechaHoraHuso());
    }

    static String sha256(String cadena) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(cadena.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().withUpperCase().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Elemento RegistroAlta con prefijo sum1 y sin declarar espacios de nombres: lo declara el sobre. */
    public static String registroAlta(Alta a, String huella) {
        return escribir(w -> {
            abrir(w, "RegistroAlta");
            hoja(w, "IDVersion", "1.0");
            factura(w, "IDFactura", a.factura());
            hoja(w, "NombreRazonEmisor", a.razonEmisor());
            if (a.subsanacion() != null) {
                hoja(w, "Subsanacion", "S");
                if (a.subsanacion().rechazoPrevio() != null) hoja(w, "RechazoPrevio", a.subsanacion().rechazoPrevio());
            }
            hoja(w, "TipoFactura", a.tipoFactura());
            Relacion rel = a.relacion();
            if (rel.rectificada() != null) {
                hoja(w, "TipoRectificativa", "I");
                abrir(w, "FacturasRectificadas");
                factura(w, "IDFacturaRectificada", rel.rectificada());
                w.writeEndElement();
            }
            if (rel.sustituida() != null) {
                abrir(w, "FacturasSustituidas");
                factura(w, "IDFacturaSustituida", rel.sustituida());
                w.writeEndElement();
            }
            if (rel.fechaOperacion() != null) hoja(w, "FechaOperacion", fecha(rel.fechaOperacion()));
            hoja(w, "DescripcionOperacion", a.descripcion());
            if (rel.destinatario() != null) destinatario(w, rel.destinatario());
            abrir(w, "Desglose");
            abrir(w, "DetalleDesglose");
            hoja(w, "Impuesto", "01");
            hoja(w, "ClaveRegimen", "01");
            hoja(w, "CalificacionOperacion", "S1");
            hoja(w, "TipoImpositivo", importe(a.tipoIva()));
            hoja(w, "BaseImponibleOimporteNoSujeto", importe(a.base()));
            hoja(w, "CuotaRepercutida", importe(a.cuota()));
            w.writeEndElement();
            w.writeEndElement();
            hoja(w, "CuotaTotal", importe(a.cuota()));
            hoja(w, "ImporteTotal", importe(a.importeTotal()));
            eslabon(w, a.anterior(), a.sistema(), a.fechaHoraHuso(), huella);
            w.writeEndElement();
        });
    }

    /** Elemento RegistroAnulacion, con el mismo formato que {@link #registroAlta}. */
    public static String registroAnulacion(Anulacion a, String huella) {
        return escribir(w -> {
            abrir(w, "RegistroAnulacion");
            hoja(w, "IDVersion", "1.0");
            abrir(w, "IDFactura");
            hoja(w, "IDEmisorFacturaAnulada", a.factura().nif());
            hoja(w, "NumSerieFacturaAnulada", a.factura().numSerie());
            hoja(w, "FechaExpedicionFacturaAnulada", fecha(a.factura().fecha()));
            w.writeEndElement();
            if (a.sinRegistroPrevio()) hoja(w, "SinRegistroPrevio", "S");
            if (a.rechazoPrevio()) hoja(w, "RechazoPrevio", "S");
            eslabon(w, a.anterior(), a.sistema(), a.fechaHoraHuso(), huella);
            w.writeEndElement();
        });
    }

    private static void factura(XMLStreamWriter w, String elemento, IdFactura f) throws XMLStreamException {
        abrir(w, elemento);
        hoja(w, "IDEmisorFactura", f.nif());
        hoja(w, "NumSerieFactura", f.numSerie());
        hoja(w, "FechaExpedicionFactura", fecha(f.fecha()));
        w.writeEndElement();
    }

    private static void destinatario(XMLStreamWriter w, Destinatario d) throws XMLStreamException {
        abrir(w, "Destinatarios");
        abrir(w, "IDDestinatario");
        hoja(w, "NombreRazon", d.nombre());
        if (d.tipoId() == null) {
            hoja(w, "NIF", d.identificacion());
        } else {
            abrir(w, "IDOtro");
            if (d.pais() != null) hoja(w, "CodigoPais", d.pais());
            hoja(w, "IDType", d.tipoId());
            hoja(w, "ID", d.identificacion());
            w.writeEndElement();
        }
        w.writeEndElement();
        w.writeEndElement();
    }

    /** El final común de todo registro: a cuál se encadena, qué programa lo generó, cuándo y su huella. */
    private static void eslabon(XMLStreamWriter w, Anterior anterior, Sistema sistema, String fechaHoraHuso,
                                String huella) throws XMLStreamException {
        abrir(w, "Encadenamiento");
        if (anterior == null) {
            hoja(w, "PrimerRegistro", "S");
        } else {
            abrir(w, "RegistroAnterior");
            hoja(w, "IDEmisorFactura", anterior.factura().nif());
            hoja(w, "NumSerieFactura", anterior.factura().numSerie());
            hoja(w, "FechaExpedicionFactura", fecha(anterior.factura().fecha()));
            hoja(w, "Huella", anterior.huella());
            w.writeEndElement();
        }
        w.writeEndElement();
        abrir(w, "SistemaInformatico");
        hoja(w, "NombreRazon", sistema.nombreRazon());
        hoja(w, "NIF", sistema.nif());
        hoja(w, "NombreSistemaInformatico", "OvellaNegra TPV");
        hoja(w, "IdSistemaInformatico", "ON");
        hoja(w, "Version", sistema.version());
        hoja(w, "NumeroInstalacion", sistema.numeroInstalacion());
        hoja(w, "TipoUsoPosibleSoloVerifactu", "S");
        hoja(w, "TipoUsoPosibleMultiOT", "S");
        hoja(w, "IndicadorMultiplesOT", "N");
        w.writeEndElement();
        hoja(w, "FechaHoraHusoGenRegistro", fechaHoraHuso);
        hoja(w, "TipoHuella", "01");
        hoja(w, "Huella", huella);
    }

    /** Sobre SOAP de RegFactuSistemaFacturacion con hasta 1000 registros de un mismo obligado. */
    public static String sobre(String nifObligado, String razonObligado, List<String> registros) {
        String cabecera = escribir(w -> {
            w.writeStartElement("sum", "Cabecera", NS_LR);
            abrir(w, "ObligadoEmision");
            hoja(w, "NombreRazon", razonObligado);
            hoja(w, "NIF", nifObligado);
            w.writeEndElement();
            w.writeEndElement();
        });
        StringBuilder sb = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
                .append("<soapenv:Envelope xmlns:soapenv=\"").append(NS_SOAP)
                .append("\" xmlns:sum=\"").append(NS_LR).append("\" xmlns:sum1=\"").append(NS_SI).append("\">")
                .append("<soapenv:Header/><soapenv:Body><sum:RegFactuSistemaFacturacion>").append(cabecera);
        for (String r : registros) sb.append("<sum:RegistroFactura>").append(r).append("</sum:RegistroFactura>");
        return sb.append("</sum:RegFactuSistemaFacturacion></soapenv:Body></soapenv:Envelope>").toString();
    }

    /** Resultado de un registro en la respuesta: Correcto, AceptadoConErrores o Incorrecto. {@code operacion}: Alta o Anulacion. */
    public record Linea(String numSerie, String operacion, String estado, String codigoError, String descripcionError,
                        String estadoDuplicado) {}

    /**
     * Respuesta de la AEAT. {@code fault} es el faultcode de un SOAP Fault (sin líneas);
     * si no, {@code estadoEnvio}, el CSV, el tiempo de espera y una línea por registro.
     */
    public record Respuesta(String fault, String faultString, String estadoEnvio, String csv,
                            Integer tiempoEsperaSegundos, List<Linea> lineas) {}

    public static Respuesta leerRespuesta(String xml) {
        Document doc = parsear(xml);
        Element fault = primero(doc.getDocumentElement(), "Fault");
        if (fault != null)
            return new Respuesta(texto(fault, "faultcode"), texto(fault, "faultstring"), null, null, null, List.of());
        String espera = texto(doc.getDocumentElement(), "TiempoEsperaEnvio");
        List<Linea> lineas = new ArrayList<>();
        NodeList nodos = doc.getElementsByTagNameNS("*", "RespuestaLinea");
        for (int i = 0; i < nodos.getLength(); i++) {
            Element l = (Element) nodos.item(i);
            Element duplicado = primero(l, "RegistroDuplicado");
            lineas.add(new Linea(texto(l, "NumSerieFactura"), texto(l, "TipoOperacion"), texto(l, "EstadoRegistro"),
                    texto(l, "CodigoErrorRegistro"), texto(l, "DescripcionErrorRegistro"),
                    duplicado == null ? null : texto(duplicado, "EstadoRegistroDuplicado")));
        }
        return new Respuesta(null, null, texto(doc.getDocumentElement(), "EstadoEnvio"),
                texto(doc.getDocumentElement(), "CSV"),
                espera == null || espera.isBlank() ? null : Integer.valueOf(espera.trim()), lineas);
    }

    private static Document parsear(String xml) {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            f.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            return f.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalArgumentException("Respuesta de la AEAT ilegible: " + e.getMessage(), e);
        }
    }

    private static Element primero(Element padre, String nombre) {
        NodeList n = padre.getElementsByTagNameNS("*", nombre);
        if (n.getLength() == 0) n = padre.getElementsByTagName(nombre); // faultcode y faultstring van sin espacio de nombres
        return n.getLength() == 0 ? null : (Element) n.item(0);
    }

    private static String texto(Element padre, String nombre) {
        Element e = primero(padre, nombre);
        return e == null ? null : e.getTextContent().trim();
    }

    private interface Escritura {
        void en(XMLStreamWriter w) throws XMLStreamException;
    }

    private static String escribir(Escritura escritura) {
        try {
            StringWriter out = new StringWriter();
            XMLStreamWriter w = XMLOutputFactory.newInstance().createXMLStreamWriter(out);
            escritura.en(w);
            w.close();
            return out.toString();
        } catch (XMLStreamException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void abrir(XMLStreamWriter w, String nombre) throws XMLStreamException {
        w.writeStartElement("sum1", nombre, NS_SI);
    }

    private static void hoja(XMLStreamWriter w, String nombre, String valor) throws XMLStreamException {
        abrir(w, nombre);
        w.writeCharacters(valor == null ? "" : valor);
        w.writeEndElement();
    }
}
