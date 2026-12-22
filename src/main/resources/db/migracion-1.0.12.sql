-- Migración a 1.0.12 (extras, alergias y menú del día).
-- ddl-auto=update crea al arrancar las tablas grupos_opciones, opciones, menu_platos, plato_grupos, linea_opciones
-- y linea_alergias, y lineas_comanda.menu_grupo.
-- platos.categoria era un ENUM; pasa a texto para que Hibernate no lo cambie en cada arranque ni al añadir una
-- categoría. Suele hacerlo él solo al arrancar esta versión: este script lo asegura. Se puede repetir.

ALTER TABLE platos MODIFY categoria VARCHAR(20) NOT NULL;
