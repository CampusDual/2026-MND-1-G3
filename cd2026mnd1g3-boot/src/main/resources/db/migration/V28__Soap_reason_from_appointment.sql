-- La consulta que nace de una cita guarda el motivo de esa cita. Es una copia a propósito: si luego recepción
-- edita el título de la cita, el historial clínico no cambia.
ALTER TABLE consultas_soap ADD COLUMN motivo VARCHAR(150);

UPDATE consultas_soap
    SET motivo = (SELECT c.title FROM citas_clinicas c WHERE c.id = consultas_soap.cita_id)
    WHERE cita_id IS NOT NULL;
