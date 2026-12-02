-- Socle initial Flyway (compatible H2 en mode PostgreSQL et PostgreSQL en production).
CREATE TABLE IF NOT EXISTS info_schema (
    cle VARCHAR(64) PRIMARY KEY,
    valeur VARCHAR(255) NOT NULL
);
INSERT INTO info_schema (cle, valeur) VALUES ('version_socle', '1');
