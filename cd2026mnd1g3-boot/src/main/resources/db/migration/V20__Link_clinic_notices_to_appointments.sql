ALTER TABLE citas_clinicas
    ADD COLUMN aviso_id BIGINT;

ALTER TABLE citas_clinicas
    ADD CONSTRAINT fk_appointment_notice
        FOREIGN KEY (aviso_id) REFERENCES avisos_clinicos (id);

CREATE INDEX idx_appointment_notice
    ON citas_clinicas (aviso_id, starts_at, id);
