-- Migración a 1.0.6 (cursos y marcha de cocina).
-- ddl-auto=update crea las columnas curso, retenida, hora_marcha y stock_descontado de lineas_comanda
-- al arrancar (las booleanas a false). Este script, después, ajusta las líneas que ya existían.
-- No borra nada y se puede repetir sin efectos.

-- Su temporizador de cocina cuenta desde el alta (la API ya lo hace así si falta).
UPDATE lineas_comanda SET hora_marcha = fecha_hora WHERE hora_marcha IS NULL AND retenida = false;

-- Lo ya despachado descontó su inventario al llegar la comanda a LISTA: recuperarlo no debe volver a descontar.
UPDATE lineas_comanda SET stock_descontado = true WHERE estado = 'LISTA';
