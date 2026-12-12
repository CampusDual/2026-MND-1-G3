ALTER TABLE consultas_soap ADD COLUMN previous_weight DOUBLE;
ALTER TABLE adjuntos_clinicos ADD COLUMN deleted BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE prescripciones_clinicas ADD COLUMN annulled BOOLEAN DEFAULT FALSE NOT NULL;
