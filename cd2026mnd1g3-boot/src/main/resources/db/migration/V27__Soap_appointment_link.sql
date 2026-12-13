-- La consulta puede nacer de una cita: guardarla cierra la cita y deja constancia de cuál fue.
ALTER TABLE consultas_soap ADD COLUMN cita_id BIGINT;
ALTER TABLE consultas_soap ADD CONSTRAINT fk_soap_cita FOREIGN KEY (cita_id) REFERENCES citas_clinicas (id);
