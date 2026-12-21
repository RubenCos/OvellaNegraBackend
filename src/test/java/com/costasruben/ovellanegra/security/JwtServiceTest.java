package com.costasruben.ovellanegra.security;

import com.costasruben.ovellanegra.enums.TipoDispositivo;

import com.costasruben.ovellanegra.enums.RolEmpleado;
import com.costasruben.ovellanegra.enums.TipoToken;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;

import java.util.Base64;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final byte[] CLAVE = "clave-de-test-de-al-menos-32-bytes!!".getBytes();
    private final JwtService jwt = new JwtService(Base64.getEncoder().encodeToString(CLAVE), 60_000);

    @Test
    void tokenAdmin_llevaRestauranteYTipoAdmin() {
        Sesion s = jwt.leerSesion(jwt.validar(jwt.generarToken("OVELLA", 7L)));
        assertThat(s.restauranteId()).isEqualTo(7L);
        assertThat(s.tipo()).isEqualTo(TipoToken.ADMIN);
        assertThat(s.empleadoId()).isNull();
    }

    @Test
    void tokenDispositivo_llevaSuSerie() {
        Sesion s = jwt.leerSesion(jwt.validar(jwt.generarTokenDispositivo(7L, 3L, "TPV2", TipoDispositivo.TPV)));
        assertThat(s.tipo()).isEqualTo(TipoToken.DISPOSITIVO);
        assertThat(s.dispositivoId()).isEqualTo(3L);
        assertThat(s.serie()).isEqualTo("TPV2");
    }

    @Test
    void tokenEmpleado_heredaDispositivoYLlevaRol() {
        Sesion disp = jwt.leerSesion(jwt.validar(jwt.generarTokenDispositivo(7L, 3L, "TPV2", TipoDispositivo.TPV)));
        Sesion s = jwt.leerSesion(jwt.validar(jwt.generarTokenEmpleado(disp, TipoDispositivo.COCINA, 9L, "Xosé", RolEmpleado.ENCARGADO)));
        assertThat(s.tipo()).isEqualTo(TipoToken.EMPLEADO);
        assertThat(s.restauranteId()).isEqualTo(7L);
        assertThat(s.serie()).isEqualTo("TPV2");
        assertThat(s.empleadoId()).isEqualTo(9L);
        assertThat(s.empleadoNombre()).isEqualTo("Xosé");
        assertThat(s.rol()).isEqualTo(RolEmpleado.ENCARGADO);
    }

    @Test
    void tokens_llevanLaEstacionDelDispositivo() {
        String tokDisp = jwt.generarTokenDispositivo(7L, 3L, "BAR1", TipoDispositivo.BARRA);
        assertThat(jwt.validar(tokDisp).get("estacion", String.class)).isEqualTo("BARRA");
        Sesion disp = jwt.leerSesion(jwt.validar(tokDisp));
        String tokEmp = jwt.generarTokenEmpleado(disp, TipoDispositivo.BARRA, 9L, "Xosé", RolEmpleado.BARRA);
        assertThat(jwt.validar(tokEmp).get("estacion", String.class)).isEqualTo("BARRA");
    }

    @Test
    void tokenAntiguoSinTipo_cuentaComoAdmin() {
        String antiguo = Jwts.builder().subject("OVELLA").claim("rid", 7L)
                .expiration(new Date(System.currentTimeMillis() + 60_000)).signWith(Keys.hmacShaKeyFor(CLAVE)).compact();
        assertThat(jwt.leerSesion(jwt.validar(antiguo)).tipo()).isEqualTo(TipoToken.ADMIN);
    }

    @Test
    void tokenSinFirmaOFirmadoConOtraClave_seRechaza() {
        String sinFirma = Jwts.builder().subject("OVELLA").claim("rid", 7L).compact();
        String otraClave = Jwts.builder().subject("OVELLA").claim("rid", 7L)
                .signWith(Keys.hmacShaKeyFor("otra-clave-de-test-de-al-menos-32-bytes".getBytes())).compact();
        assertThatThrownBy(() -> jwt.validar(sinFirma)).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> jwt.validar(otraClave)).isInstanceOf(JwtException.class);
    }

    @Test
    void tokenSinRestaurante_seRechaza() {
        String sinRid = Jwts.builder().subject("X").signWith(Keys.hmacShaKeyFor(CLAVE)).compact();
        assertThatThrownBy(() -> jwt.leerSesion(jwt.validar(sinRid))).isInstanceOf(JwtException.class);
    }

    @Test
    void tokenPlataforma_noLlevaRestaurante() {
        Sesion s = jwt.leerSesion(jwt.validar(jwt.generarTokenPlataforma("operador")));
        assertThat(s.tipo()).isEqualTo(TipoToken.PLATAFORMA);
        assertThat(s.restauranteId()).isNull();
        assertThat(s.subject()).isEqualTo("operador");
    }
}
