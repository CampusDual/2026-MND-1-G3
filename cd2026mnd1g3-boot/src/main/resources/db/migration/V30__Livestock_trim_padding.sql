-- V29 intentó quitar el relleno de espacios con «subtipo <> TRIM(subtipo)», pero HSQLDB ignora los espacios finales
-- al comparar texto y esa condición nunca se cumplía. Se compara por longitud, que sí cuenta los espacios.
UPDATE animals SET subtipo = TRIM(subtipo) WHERE subtipo IS NOT NULL AND CHAR_LENGTH(subtipo) <> CHAR_LENGTH(TRIM(subtipo));
UPDATE animals SET ubicacion = TRIM(ubicacion) WHERE ubicacion IS NOT NULL AND CHAR_LENGTH(ubicacion) <> CHAR_LENGTH(TRIM(ubicacion));
