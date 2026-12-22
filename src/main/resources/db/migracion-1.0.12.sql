-- Migración a 1.0.12 (extras, alergias y menú del día).
-- ddl-auto=update crea al arrancar las tablas grupos_opciones, opciones, menu_platos, plato_grupos, linea_opciones
-- y linea_alergias, y lineas_comanda.menu_grupo.
-- Hibernate creó platos.categoria como ENUM y no lo amplía: sin este cambio no se puede guardar un menú.
-- Como texto, una categoría nueva ya no necesitará otra migración. Se puede repetir.

ALTER TABLE platos MODIFY categoria VARCHAR(20) NOT NULL;
