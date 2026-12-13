-- V22 guardó subtipos y ubicaciones con relleno de espacios (el CASE de HSQLDB iguala la longitud).
UPDATE animals SET subtipo = TRIM(subtipo) WHERE subtipo IS NOT NULL AND subtipo <> TRIM(subtipo);
UPDATE animals SET ubicacion = TRIM(ubicacion) WHERE ubicacion IS NOT NULL AND ubicacion <> TRIM(ubicacion);

-- V9 dejó el texto «Sin clasificar» / «Sin ubicacion» como valor; el sentido correcto es «sin valor» (NULL).
UPDATE animals SET subtipo = NULL WHERE LOWER(TRIM(subtipo)) = 'sin clasificar';
UPDATE animals SET ubicacion = NULL WHERE LOWER(TRIM(ubicacion)) IN ('sin ubicacion', 'sin ubicación');

-- El alta ganadera guardaba MAYUSCULAS_CON_GUION: se pasa a texto legible para que no haya grupos duplicados.
UPDATE animals SET subtipo = 'Ordeño' WHERE subtipo = 'ORDEÑO';
UPDATE animals SET subtipo = 'Recría' WHERE subtipo = 'RECRIA';
UPDATE animals SET subtipo = 'Terneros' WHERE subtipo = 'TERNEROS';
UPDATE animals SET subtipo = 'Secas' WHERE subtipo = 'SECAS';
UPDATE animals SET subtipo = 'Cebo' WHERE subtipo = 'CEBO';
UPDATE animals SET subtipo = 'Madres' WHERE subtipo = 'MADRES';
UPDATE animals SET subtipo = 'Transición' WHERE subtipo = 'TRANSICION';
UPDATE animals SET ubicacion = 'Nave 1' WHERE ubicacion = 'NAVE_1';
UPDATE animals SET ubicacion = 'Nave 2' WHERE ubicacion = 'NAVE_2';
UPDATE animals SET ubicacion = 'Corral A' WHERE ubicacion = 'CORRAL_A';
UPDATE animals SET ubicacion = 'Parcela norte' WHERE ubicacion = 'PARCELA_NORTE';
UPDATE animals SET ubicacion = 'Enfermería' WHERE ubicacion = 'ENFERMERIA';
UPDATE animals
SET subtipo = UPPER(SUBSTRING(REPLACE(subtipo, '_', ' '), 1, 1)) || LOWER(SUBSTRING(REPLACE(subtipo, '_', ' '), 2))
WHERE subtipo = UPPER(subtipo) AND POSITION('_' IN subtipo) > 0;
UPDATE animals
SET ubicacion = UPPER(SUBSTRING(REPLACE(ubicacion, '_', ' '), 1, 1)) || LOWER(SUBSTRING(REPLACE(ubicacion, '_', ' '), 2))
WHERE ubicacion = UPPER(ubicacion) AND POSITION('_' IN ubicacion) > 0;

-- Un lote no tiene fecha de nacimiento: el alta ya no inventa «hoy».
ALTER TABLE animals ALTER COLUMN birth_date SET NULL;
