-- Una cita puede nacer de un aviso: así el aviso sabe cuándo se atendió, canceló o faltaron.
ALTER TABLE citas_clinicas ADD COLUMN aviso_id BIGINT;
ALTER TABLE citas_clinicas ADD CONSTRAINT fk_cita_aviso FOREIGN KEY (aviso_id) REFERENCES avisos_clinicos (id);

