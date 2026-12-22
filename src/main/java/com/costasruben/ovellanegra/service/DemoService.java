package com.costasruben.ovellanegra.service;

import com.costasruben.ovellanegra.entities.Mesa;
import com.costasruben.ovellanegra.entities.Plato;
import com.costasruben.ovellanegra.entities.Zona;
import com.costasruben.ovellanegra.enums.Alergeno;
import com.costasruben.ovellanegra.enums.CategoriaPlato;
import com.costasruben.ovellanegra.enums.FormaMesa;
import com.costasruben.ovellanegra.enums.Responsable;
import com.costasruben.ovellanegra.repository.MesaRepository;
import com.costasruben.ovellanegra.repository.PlatoRepository;
import com.costasruben.ovellanegra.repository.ZonaRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;

import static com.costasruben.ovellanegra.enums.Alergeno.*;
import static com.costasruben.ovellanegra.enums.CategoriaPlato.*;

/** La carta, las zonas y las mesas con las que nace un restaurante de demostración. */
@Service
public class DemoService {

    private final PlatoRepository platos;
    private final ZonaRepository zonas;
    private final MesaRepository mesas;

    public DemoService(PlatoRepository platos, ZonaRepository zonas, MesaRepository mesas) {
        this.platos = platos;
        this.zonas = zonas;
        this.mesas = mesas;
    }

    /** Va dentro de {@code TenantRunner.enTenant}: o se carga todo o nada. */
    public void cargar() {
        mesasEn(new Zona("Sala", 0), 1, 8);
        mesasEn(new Zona("Terraza", 1), 9, 4);

        plato("Croquetas de jamón", ENTRANTE, "9.50", "Seis unidades, hechas en casa", GLUTEN, LACTEOS, HUEVOS);
        plato("Ensalada mixta", ENTRANTE, "8.00", "Lechuga, tomate, huevo y atún", HUEVOS, PESCADO);
        plato("Pan con tomate", ENTRANTE, "3.50", null, GLUTEN);
        plato("Lentejas estofadas", PRIMERO, "7.50", "Con verduras de temporada", APIO);
        plato("Macarrones gratinados", PRIMERO, "8.50", null, GLUTEN, LACTEOS);
        plato("Entrecot a la brasa", SEGUNDO, "19.50", "Con patatas y pimientos");
        plato("Merluza a la plancha", SEGUNDO, "16.00", "Con ensalada", PESCADO);
        Plato pulpo = plato("Pulpo a la gallega", SEGUNDO, "18.00", "Con cachelos y pimentón", MOLUSCOS);
        pulpo.setPermiteMediaRacion(true);
        pulpo.setPrecioMediaRacion(new BigDecimal("10.50"));
        pulpo.setSugerencia(true);
        plato("Tarta de queso", POSTRE, "5.50", null, LACTEOS, HUEVOS, GLUTEN);
        plato("Fruta de temporada", POSTRE, "4.00", null);
        for (String[] b : new String[][]{{"Agua", "1.80"}, {"Refresco", "2.50"}, {"Vino de la casa (copa)", "3.00"}})
            plato(b[0], BEBIDA, b[1], null);
        for (String[] b : new String[][]{{"Caña", "2.20"}, {"Café solo", "1.40"}, {"Café con leche", "1.60"}})
            plato(b[0], BEBIDA, b[1], null).setAccesoDirecto(true);
    }

    private Plato plato(String nombre, CategoriaPlato categoria, String precio, String descripcion, Alergeno... alergenos) {
        return platos.save(Plato.builder().nombre(nombre).categoria(categoria).precio(new BigDecimal(precio))
                .descripcion(descripcion).alergenos(new HashSet<>(List.of(alergenos)))
                .responsable(categoria == BEBIDA ? Responsable.BARRA : Responsable.COCINA).build());
    }

    /** En filas de cuatro, sin que se pisen. */
    private void mesasEn(Zona zona, int primera, int cuantas) {
        zonas.save(zona);
        for (int i = 0; i < cuantas; i++)
            mesas.save(Mesa.builder().numero(primera + i).capacidad(4).zona(zona)
                    .forma(i % 2 == 0 ? FormaMesa.RECTANGULAR : FormaMesa.REDONDA)
                    .posX(8.0 + (i % 4) * 23).posY(15.0 + (i / 4) * 40).build());
    }
}
