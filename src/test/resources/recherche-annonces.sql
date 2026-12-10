-- Le test transactionnel restaure le catalogue après chaque scénario.
update annonce set statut = 'DONNEE';
insert into utilisateur (id, nom, email, mot_de_passe_hash, date_creation)
values (10000, 'Camille', 'recherche@example.org', 'inutilisé', CURRENT_TIMESTAMP);

insert into annonce (id, titre, description, etat_objet, statut, date_publication, date_modification,
                     zone_geographique, main_propre, envoi_possible, donneur_id)
values
(10001, 'vélo', 'Cadre 100%_alu', 'BON', 'DISPONIBLE', '2024-01-01', '2024-01-01', 'Riom Nord', true, false, 10000),
(10002, 'Antivol', 'Pour VÉLO', 'NEUF', 'DISPONIBLE', '2024-01-02', '2024-01-02', 'Riom Sud', false, true, 10000),
(10003, 'casque', 'Pour cycliste', 'BON', 'DISPONIBLE', '2024-01-02', '2024-01-02', 'Issoire', true, true, 10000),
(10004, 'Sacoche', 'Pour vélo', 'BON', 'RESERVEE', '2024-01-03', '2024-01-03', 'Riom Nord', true, false, 10000);
insert into annonce_mot_cle (annonce_id, mot_cle) values
(10001, 'Sport'), (10001, 'roue'), (10001, 'ville,route'),
(10002, 'sport'), (10002, 'roue'), (10003, 'sport'), (10004, 'sport'), (10004, 'roue'),
(10001, 'été & A+B'), (10002, 'été & A+B'), (10003, 'été & A+B');
