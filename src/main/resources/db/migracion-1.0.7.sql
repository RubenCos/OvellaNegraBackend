-- Migración a 1.0.7 (cobros sin conexión).
-- ddl-auto=update crea al arrancar la columna pagos.fecha_cliente (nula en los pagos que ya existían,
-- que se cobraron en línea). No hace falta tocar datos: este script no hace nada y se puede repetir.
SELECT 1;
