-- Migración a 1.0.3 (panel de plataforma).
-- ddl-auto=update crea las columnas fecha_alta, suspendido_desde y motivo_suspension
-- al arrancar; este script solo rellena la fecha de alta de los restaurantes anteriores.
-- No borra nada y se puede repetir sin efectos.
UPDATE restaurantes SET fecha_alta = NOW() WHERE fecha_alta IS NULL;
