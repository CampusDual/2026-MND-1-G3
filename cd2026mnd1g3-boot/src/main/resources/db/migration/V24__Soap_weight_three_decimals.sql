-- Las aves y exóticos pesan decenas de gramos: 0,035 kg no cabe en DECIMAL(6,2).
ALTER TABLE consultas_soap DROP CONSTRAINT ck_soap_weight_positive;
ALTER TABLE consultas_soap ALTER COLUMN weight_kg SET DATA TYPE DECIMAL(8, 3);
ALTER TABLE consultas_soap ADD CONSTRAINT ck_soap_weight_positive CHECK (weight_kg IS NULL OR weight_kg > 0);
