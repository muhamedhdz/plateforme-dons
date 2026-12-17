ALTER TABLE conversation ADD CONSTRAINT uq_conversation_demandeur_annonce UNIQUE (demandeur_id, annonce_id);
ALTER TABLE conversation ADD CONSTRAINT uq_conversation_demandeur_lot UNIQUE (demandeur_id, lot_id);
