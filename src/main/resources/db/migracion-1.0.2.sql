-- Migración a 1.0.2 (empleados, dispositivos, zonas, idempotencia, series de ticket).
-- ddl-auto=update crea las tablas y columnas nuevas al arrancar; este script solo
-- rellena datos. Se ejecuta una vez, después del primer arranque de 1.0.2.
-- No borra nada y se puede repetir sin efectos.

-- Una zona "Sala" para cada restaurante que aún no tenga ninguna.
INSERT INTO zonas (restaurante_id, nombre, orden)
SELECT r.id, 'Sala', 0 FROM restaurantes r
WHERE NOT EXISTS (SELECT 1 FROM zonas z WHERE z.restaurante_id = r.id);

-- Las mesas anteriores a las zonas pasan a la "Sala" de su restaurante.
UPDATE mesas m
JOIN zonas z ON z.restaurante_id = m.restaurante_id AND z.nombre = 'Sala'
SET m.zona_id = z.id
WHERE m.zona_id IS NULL;

UPDATE mesas SET forma = 'RECTANGULAR' WHERE forma IS NULL;
UPDATE mesas SET girada = FALSE WHERE girada IS NULL;
