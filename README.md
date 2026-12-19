# Plateforme de dons - TP Web Serveur

Application web autonome Spring Boot (Java 21) permettant de publier et rechercher des dons d'objets, regrouper des annonces en lots, enregistrer des favoris et recherches sauvegardees avec notifications automatiques, et echanger via une messagerie interne.

## Binome

- Muhamed Hodzic (`https://github.com/muhamedhdz`)
- Oumar Kebe (`https://github.com/Oumar-kebe`)

## Prerequis

- Java 21 (le projet embarque le Maven Wrapper `./mvnw`)
- PostgreSQL (uniquement pour le profil `prod`)

## Lancement et tests

- Demarrer en developpement (base H2 embarquee en mode PostgreSQL, port `8080` par defaut, surchargeable via `PORT`) :
  ```bash
  ./run.sh
  ```
- Lancer la suite complete de tests (150 tests unitaires, d'integration et HTTP) :
  ```bash
  ./run.sh test
  ```
- Construire le JAR autonome :
  ```bash
  ./run.sh build
  ```
- Demarrer en production (PostgreSQL + migrations Flyway automatiques) :
  ```bash
  export SPRING_DATASOURCE_URL="jdbc:postgresql://localhost:5432/dons"
  export SPRING_DATASOURCE_USERNAME="dons"
  export SPRING_DATASOURCE_PASSWORD="secret"
  export DONS_JWT_SECRET="secret-production-32-octets-minimum"
  ./run.sh prod
  ```

## Architecture et principes

- **Stateless** : authentification par JWT HS256 (cookie `DONS_TOKEN` `HttpOnly; SameSite=Lax` ou en-tete `Authorization: Bearer`), aucune session HTTP serveur.
- **Negociation de contenu** : les memes URL canoniques (`/`, `/annonces`, `/lots`, `/favoris`, `/recherches`, `/notifications`, `/conversations`, `/moi`) servent du HTML (Thymeleaf) ou du HAL+JSON selon l'en-tete `Accept`.
- **Cache HTTP et concurrence optimiste** : `ETag`, `Last-Modified`, revalidation `304 Not Modified`, protection des modifications par `If-Match` / `412 Precondition Failed`, `Cache-Control` adapte et `Vary: Accept, Cookie, Authorization`.
- **Reverse proxy** : `server.forward-headers-strategy=framework` actif (`Forwarded`, `X-Forwarded-Proto`, `X-Forwarded-Host`, `X-Forwarded-Prefix`).
