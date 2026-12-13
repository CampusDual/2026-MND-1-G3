-- El estado pasa a ser la única fuente de verdad del aviso (alert_status se deriva de él).
-- Se alinean las filas antiguas conservando lo que estaba cerrado, para que no reaparezca nada en la cola.
UPDATE avisos_clinicos SET estado = 'DESCARTADA'
    WHERE alert_status = 'DISCARDED' AND estado <> 'DESCARTADA';
UPDATE avisos_clinicos SET estado = 'COMPLETADO'
    WHERE alert_status = 'COMPLETED' AND estado <> 'COMPLETADO';
UPDATE avisos_clinicos SET alert_status = 'DISCARDED'
    WHERE alert_status = 'ACTIVE' AND estado = 'DESCARTADA';
