-- Migración a 1.0.9 (factura completa, corrección y anulación de registros Verifactu).
-- ddl-auto=update crea al arrancar las columnas tickets.cliente_*, ticket_origen_id, fecha_anulacion y
-- motivo_anulacion, y registros_facturacion.operacion.
-- Este script rellena los registros que ya existían. Se puede repetir.

-- Hasta la 1.0.8 todos los registros eran altas.
UPDATE registros_facturacion SET operacion = 'ALTA' WHERE operacion IS NULL;
