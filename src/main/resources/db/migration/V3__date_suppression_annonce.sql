CREATE TABLE catalogue_annonces (
    id INTEGER PRIMARY KEY CHECK (id = 1),
    derniere_suppression TIMESTAMP WITH TIME ZONE NOT NULL
);

INSERT INTO catalogue_annonces (id, derniere_suppression) VALUES (1, CURRENT_TIMESTAMP);
