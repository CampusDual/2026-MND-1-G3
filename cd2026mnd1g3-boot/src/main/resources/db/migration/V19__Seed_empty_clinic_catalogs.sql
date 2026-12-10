INSERT INTO propietarios (
    clinica_id, nombre, apellidos, telefono, email, nombre_normalizado
)
SELECT 1, seed.nombre, 'Demo', seed.telefono, seed.email, seed.nombre_normalizado
FROM (VALUES
    ('Tutor Demo 1', '+34000000001', 'tutor1@example.test', 'tutor demo 1 demo'),
    ('Tutor Demo 2', '+34000000002', 'tutor2@example.test', 'tutor demo 2 demo'),
    ('Tutor Demo 3', '+34000000003', 'tutor3@example.test', 'tutor demo 3 demo'),
    ('Tutor Demo 4', '+34000000004', 'tutor4@example.test', 'tutor demo 4 demo'),
    ('Tutor Demo 5', '+34000000005', 'tutor5@example.test', 'tutor demo 5 demo'),
    ('Tutor Demo 6', '+34000000006', 'tutor6@example.test', 'tutor demo 6 demo'),
    ('Tutor Demo 7', '+34000000007', 'tutor7@example.test', 'tutor demo 7 demo'),
    ('Tutor Demo 8', '+34000000008', 'tutor8@example.test', 'tutor demo 8 demo')
) AS seed(nombre, telefono, email, nombre_normalizado)
WHERE NOT EXISTS (SELECT 1 FROM propietarios)
  AND NOT EXISTS (SELECT 1 FROM pacientes_mascotas);

INSERT INTO pacientes_mascotas (
    clinica_id, propietario_id, nombre, nombre_normalizado, especie, raza,
    raza_normalizada, sexo, esterilizado, alergias, manejo_nervioso,
    patologia_cronica, activo, estado_paciente
)
SELECT 1, owner.id, seed.nombre, LOWER(seed.nombre), seed.especie, seed.raza,
       LOWER(seed.raza), 'DESCONOCIDO', 'DESCONOCIDO', FALSE, FALSE, FALSE,
       TRUE, 'ACTIVO'
FROM (VALUES
    ('tutor demo 1 demo', 'Brisa', 'PERRO', 'Mestizo'),
    ('tutor demo 1 demo', 'Nori', 'GATO', 'Comun europeo'),
    ('tutor demo 2 demo', 'Chispa', 'PERRO', 'Bodeguero'),
    ('tutor demo 2 demo', 'Lua', 'GATO', 'Comun europeo'),
    ('tutor demo 3 demo', 'Roco', 'PERRO', 'Beagle'),
    ('tutor demo 3 demo', 'Moka', 'GATO', 'Siamés'),
    ('tutor demo 4 demo', 'Duna', 'PERRO', 'Labrador'),
    ('tutor demo 4 demo', 'Kiwi', 'PAJARO', 'Ninfa'),
    ('tutor demo 5 demo', 'Pipa', 'PAJARO', 'Agapornis'),
    ('tutor demo 5 demo', 'Copo', 'OTRO', 'Conejo'),
    ('tutor demo 6 demo', 'Tango', 'PERRO', 'Pastor aleman'),
    ('tutor demo 6 demo', 'Mora', 'GATO', 'Comun europeo'),
    ('tutor demo 7 demo', 'Otto', 'PERRO', 'Bulldog frances'),
    ('tutor demo 8 demo', 'Sira', 'OTRO', 'Cobaya')
) AS seed(owner_name, nombre, especie, raza)
JOIN propietarios owner ON owner.nombre_normalizado = seed.owner_name
WHERE NOT EXISTS (SELECT 1 FROM pacientes_mascotas);

INSERT INTO medicamentos_clinica (
    clinic_id, name, name_key, unit, stock, min_stock, price
)
SELECT 1, seed.name, seed.name_key, seed.unit, seed.stock, seed.min_stock, seed.price
FROM (VALUES
    ('Meloxicam oral', 'meloxicam oral', 'ml', 11.00, 5.00, 18.00),
    ('Meloxicam inyectable', 'meloxicam inyectable', 'ml', 6.00, 3.00, 22.00),
    ('Gabapentina', 'gabapentina', 'comprimido', 2.00, 5.00, 0.35),
    ('Clorhexidina', 'clorhexidina', 'ml', NULL, NULL, 8.00),
    ('Diazepam', 'diazepam', 'ampolla', 0.00, 2.00, NULL),
    ('Vacuna antirrábica', 'vacuna antirrabica', 'ud', 14.00, 4.00, 12.00),
    ('Vacuna polivalente canina', 'vacuna polivalente canina', 'ud', 9.00, 3.00, 24.00),
    ('Nobivac Myxo-RHD Plus', 'nobivac myxo-rhd plus', 'ud', 4.00, 2.00, 15.00),
    ('Amoxicilina', 'amoxicilina', 'comprimido', 17.00, 6.00, 0.50),
    ('Prednisolona', 'prednisolona', 'comprimido', 10.00, 4.00, 0.40),
    ('Doxiciclina', 'doxiciclina', 'comprimido', 6.00, 3.00, 0.60),
    ('Maropitant', 'maropitant', 'comprimido', 5.00, 2.00, 2.50),
    ('Omeprazol', 'omeprazol', 'comprimido', 16.00, 5.00, 0.30),
    ('Metronidazol', 'metronidazol', 'comprimido', 8.00, 3.00, 0.45)
) AS seed(name, name_key, unit, stock, min_stock, price)
WHERE NOT EXISTS (SELECT 1 FROM medicamentos_clinica);
