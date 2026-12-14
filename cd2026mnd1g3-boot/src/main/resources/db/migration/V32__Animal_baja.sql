-- Baja de animales (muerte, venta, sacrificio, traslado). El animal no se borra: conserva su crotal y su historial.
ALTER TABLE animals ADD COLUMN fecha_baja DATE;
ALTER TABLE animals ADD COLUMN motivo_baja VARCHAR(20);
