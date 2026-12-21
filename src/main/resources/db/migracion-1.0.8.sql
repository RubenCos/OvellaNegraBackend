-- Migración a 1.0.8 (Verifactu y facturas rectificativas).
-- ddl-auto=update crea al arrancar las tablas registros_facturacion y lineas_devueltas y las columnas
-- restaurantes.nif/razon_social/domicilio y tickets.tipo_factura/ticket_rectificado_id/fecha_expedicion.
-- Este script rellena los tickets que ya existían. Se puede repetir.

-- Todo lo emitido hasta ahora son facturas simplificadas.
UPDATE tickets SET tipo_factura = 'F2' WHERE tipo_factura IS NULL;

-- Día de expedición: el del último cobro del ticket (la hora del TPV si fue sin conexión).
UPDATE tickets t
SET fecha_expedicion = (SELECT DATE(MAX(COALESCE(p.fecha_cliente, p.fecha))) FROM pagos p WHERE p.ticket_id = t.id)
WHERE t.numero IS NOT NULL AND t.fecha_expedicion IS NULL;

-- Los NIF de los restaurantes los da de alta la plataforma (PATCH /api/plataforma/restaurantes/{id}/fiscal):
-- hasta entonces sus facturas no generan registros Verifactu.
