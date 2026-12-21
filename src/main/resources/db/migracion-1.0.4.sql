-- Migración a 1.0.4 (cierre de caja Z, movimientos de efectivo y arqueo ciego).
-- ddl-auto=update crea la tabla movimientos_caja y las columnas nuevas de cierres_caja
-- y restaurantes al arrancar; este script, después, rellena lo que los cierres antiguos no tienen.
-- No borra nada y se puede repetir sin efectos.

-- Valor por defecto para las columnas nuevas: una versión anterior que siga arrancada puede seguir cerrando caja.
ALTER TABLE cierres_caja ALTER entradas SET DEFAULT 0, ALTER salidas SET DEFAULT 0, ALTER mesas_abiertas SET DEFAULT 0;

-- Número de Z correlativo por restaurante para los cierres anteriores, por orden de cierre.
UPDATE cierres_caja c
JOIN (
    SELECT id, ROW_NUMBER() OVER (PARTITION BY restaurante_id ORDER BY fecha_fin, id) AS n
    FROM cierres_caja
) numerados ON numerados.id = c.id
SET c.numero = numerados.n
WHERE c.numero IS NULL;

-- Los cierres anteriores no tenían movimientos: lo esperado era el fondo más el efectivo cobrado.
UPDATE cierres_caja SET efectivo_esperado = fondo_caja + total_efectivo WHERE efectivo_esperado IS NULL;
UPDATE cierres_caja SET mesas_abiertas = 0 WHERE mesas_abiertas IS NULL;

UPDATE restaurantes SET arqueo_ciego = FALSE WHERE arqueo_ciego IS NULL;
