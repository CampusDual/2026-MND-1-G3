-- Explotación a la que pertenece un usuario ganadero (NULL para el personal de la clínica).
ALTER TABLE users ADD COLUMN farm_id BIGINT;
