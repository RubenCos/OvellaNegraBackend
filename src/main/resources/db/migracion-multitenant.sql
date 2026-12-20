-- Migración 1.0.0 -> 1.0.1 (multi-tenant) para una BD que ya tenía datos.
-- Hibernate (ddl-auto=update) añade la columna restaurante_id con valor 0 a las filas
-- existentes y crea los índices únicos compuestos, pero no borra los antiguos.
-- Ejecutar UNA vez, después del primer arranque de la 1.0.1 (RestauranteSeeder ya
-- habrá creado el restaurante inicial). Los nombres de índice pueden variar: SHOW INDEX FROM mesas;
SET @rid := (SELECT MIN(id) FROM restaurantes);
UPDATE platos             SET restaurante_id = @rid WHERE restaurante_id = 0;
UPDATE mesas              SET restaurante_id = @rid WHERE restaurante_id = 0;
UPDATE comandas           SET restaurante_id = @rid WHERE restaurante_id = 0;
UPDATE lineas_comanda     SET restaurante_id = @rid WHERE restaurante_id = 0;
UPDATE tickets            SET restaurante_id = @rid WHERE restaurante_id = 0;
UPDATE pagos              SET restaurante_id = @rid WHERE restaurante_id = 0;
UPDATE pago_lineas        SET restaurante_id = @rid WHERE restaurante_id = 0;
UPDATE cierres_caja       SET restaurante_id = @rid WHERE restaurante_id = 0;
UPDATE inventario         SET restaurante_id = @rid WHERE restaurante_id = 0;
UPDATE plato_ingredientes SET restaurante_id = @rid WHERE restaurante_id = 0;
-- Índices únicos de una sola columna que impedían repetir número de mesa / ingrediente entre restaurantes:
ALTER TABLE mesas      DROP INDEX UKj0e0hutvqcecq56ogqll8feqw;      -- (numero)
ALTER TABLE inventario DROP INDEX UK33au0q02ocjbvmc41px2uticm;      -- (nombre_ingrediente)
