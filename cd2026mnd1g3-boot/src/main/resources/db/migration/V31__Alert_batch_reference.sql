-- De qué lote es un aviso de caducidad, para no repetirlo cada día. Sin clave foránea: es solo una referencia de consulta.
ALTER TABLE alertas_sistema ADD COLUMN lote_stock_id BIGINT;
CREATE INDEX idx_alertas_lote_tipo ON alertas_sistema (lote_stock_id, tipo_alerta);
