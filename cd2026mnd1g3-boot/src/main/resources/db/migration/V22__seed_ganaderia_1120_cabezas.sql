INSERT INTO farms (name, rega_code, main_species, manager_name, clinica_id)
SELECT 'Finca La Dehesa', 'ES2800100001', 'VACUNO_LECHE', 'Javier Martin', 1
FROM (VALUES (1)) AS seed(dummy)
WHERE NOT EXISTS (SELECT 1 FROM farms);

INSERT INTO animals (
    ear_tag, species, birth_date, health_status, farm_id, estado_sanitario,
    subtipo, ubicacion, cantidad_cabezas, clinica_id
)
SELECT
    'ES011000' || LPAD(CAST(seed.n AS VARCHAR(4)), 4, '0'),
    'VACUNO_LECHE',
    DATEADD('DAY', -MOD(seed.n, 3650), CURRENT_DATE),
    'SANO',
    farm.id,
    'SANO',
    CASE
        WHEN seed.n <= 450 THEN 'Vaca lechera'
        WHEN seed.n <= 700 THEN 'Novilla de recría'
        WHEN seed.n <= 900 THEN 'Ternero de cebo'
        ELSE 'Vaca nodriza'
    END,
    CASE MOD(seed.n - 1, 4)
        WHEN 0 THEN 'Nave Principal - Sector A'
        WHEN 1 THEN 'Nave Principal - Sector B'
        WHEN 2 THEN 'Pradera Norte'
        ELSE 'Pradera Sur'
    END,
    1,
    farm.clinica_id
FROM UNNEST(SEQUENCE_ARRAY(1, 1000, 1)) AS seed(n)
JOIN farms farm ON farm.id = (SELECT MIN(id) FROM farms)
WHERE NOT EXISTS (
    SELECT 1
    FROM animals animal
    WHERE animal.ear_tag = 'ES011000' || LPAD(CAST(seed.n AS VARCHAR(4)), 4, '0')
);

INSERT INTO animals (
    ear_tag, species, birth_date, health_status, farm_id, estado_sanitario,
    subtipo, ubicacion, cantidad_cabezas, clinica_id
)
SELECT
    'ES011000' || LPAD(CAST(2000 + seed.n AS VARCHAR(4)), 4, '0'),
    'VACUNO_LECHE',
    DATEADD('DAY', -MOD(seed.n, 3650), CURRENT_DATE),
    'ENFERMO',
    farm.id,
    'ENFERMO',
    CASE WHEN seed.n <= 30 THEN 'Vaca lechera' ELSE 'Ternero de cebo' END,
    CASE MOD(seed.n - 1, 2)
        WHEN 0 THEN 'Enfermería - Box 1'
        ELSE 'Enfermería - Box 2'
    END,
    1,
    farm.clinica_id
FROM UNNEST(SEQUENCE_ARRAY(1, 50, 1)) AS seed(n)
JOIN farms farm ON farm.id = (SELECT MIN(id) FROM farms)
WHERE NOT EXISTS (
    SELECT 1
    FROM animals animal
    WHERE animal.ear_tag = 'ES011000' || LPAD(CAST(2000 + seed.n AS VARCHAR(4)), 4, '0')
);

INSERT INTO animals (
    ear_tag, species, birth_date, health_status, farm_id, estado_sanitario,
    subtipo, ubicacion, cantidad_cabezas, clinica_id
)
SELECT
    'ES011000' || LPAD(CAST(3000 + seed.n AS VARCHAR(4)), 4, '0'),
    'VACUNO_LECHE',
    DATEADD('DAY', -MOD(seed.n, 3650), CURRENT_DATE),
    'EN_TRATAMIENTO',
    farm.id,
    'EN_TRATAMIENTO',
    CASE WHEN seed.n <= 40 THEN 'Vaca lechera' ELSE 'Novilla de recría' END,
    CASE MOD(seed.n - 1, 2)
        WHEN 0 THEN 'Corral de Tratamiento'
        ELSE 'Manga Sanitaria'
    END,
    1,
    farm.clinica_id
FROM UNNEST(SEQUENCE_ARRAY(1, 70, 1)) AS seed(n)
JOIN farms farm ON farm.id = (SELECT MIN(id) FROM farms)
WHERE NOT EXISTS (
    SELECT 1
    FROM animals animal
    WHERE animal.ear_tag = 'ES011000' || LPAD(CAST(3000 + seed.n AS VARCHAR(4)), 4, '0')
);
