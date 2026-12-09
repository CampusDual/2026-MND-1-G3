ALTER TABLE pacientes_mascotas
    ADD COLUMN deleted BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE pacientes_mascotas
    ADD COLUMN deleted_at TIMESTAMP;

ALTER TABLE consultas_soap
    ADD COLUMN deleted BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE consultas_soap
    ADD COLUMN deleted_at TIMESTAMP;
