-- Une recherche sauvegardée reproduit fidèlement /annonces : statut filtré et tous les mots-clés.
ALTER TABLE recherche_sauvegardee ADD COLUMN statut VARCHAR(32);

CREATE TABLE recherche_sauvegardee_mot_cle (
    recherche_id BIGINT NOT NULL REFERENCES recherche_sauvegardee(id),
    rang INTEGER NOT NULL,
    mot_cle VARCHAR(255) NOT NULL,
    PRIMARY KEY (recherche_id, rang)
);

INSERT INTO recherche_sauvegardee_mot_cle (recherche_id, rang, mot_cle)
SELECT id, 0, mot_cle FROM recherche_sauvegardee WHERE mot_cle IS NOT NULL;

ALTER TABLE recherche_sauvegardee DROP COLUMN mot_cle;

-- Date du dernier changement visible propre à l’utilisateur (favoris, notifications non lues) :
-- elle borne le Last-Modified des pages HTML personnalisées.
ALTER TABLE utilisateur ADD COLUMN date_personnalisation TIMESTAMP WITH TIME ZONE;
