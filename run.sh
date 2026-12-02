#!/usr/bin/env bash
# Script de compilation, d'execution et de tests - Plateforme de dons (Spring Boot)
set -euo pipefail
cd "$(dirname "$0")"

MVN="./mvnw"
if [ ! -x "$MVN" ]; then
  MVN="mvn"
fi

case "${1:-run}" in
  test)
    "$MVN" -B test
    ;;
  build)
    "$MVN" -B clean package -DskipTests
    ;;
  prod)
    "$MVN" -B spring-boot:run -Dspring-boot.run.profiles=prod
    ;;
  run)
    "$MVN" -B spring-boot:run
    ;;
  *)
    echo "Usage : $0 [run|prod|test|build]" >&2
    exit 2
    ;;
esac
