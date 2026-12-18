-- Lote y cantidad de un tratamiento programado: el stock se descuenta al aplicarlo, no al programarlo.
ALTER TABLE protocol_events ADD COLUMN planned_lot_id BIGINT;
ALTER TABLE protocol_events ADD COLUMN planned_quantity DOUBLE PRECISION;
