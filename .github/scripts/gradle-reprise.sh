#!/usr/bin/env bash
# 2026-12-02 — lance `./gradlew` avec les arguments donnés, et le relance si l'échec vient d'une DÉPENDANCE que le
# dépôt Maven n'a pas servie : téléchargement interrompu, 404 ou 429 passagers, erreur 5xx. Toute autre erreur
# (lint, test, compilation) échoue aussitôt, avec le code de Gradle.
#
# Pourquoi : les 1er et 2 décembre 2026, trois runs ont échoué à l'étape Lint — la première à résoudre les
# dépendances de test — sur « Could not find io.mockk:mockk:1.14.12 » (deux fois) puis « Could not GET …
# nativeruntime-dist-compat-1.0.20.jar », alors que les mêmes versions passaient avant et après. Le cache Gradle
# (`actions/cache`, clé tirée des fichiers de build) n'est jamais réenregistré quand il est trouvé à l'identique :
# ce qui lui manque est retéléchargé chez Maven Central à CHAQUE run, et une panne passagère du dépôt rougit la CI
# sans défaut dans le code.
#
# Réglages : GRADLE_REPRISE_ESSAIS (3 par défaut), GRADLE_REPRISE_ATTENTE en secondes (60 par défaut).
set -uo pipefail

essais="${GRADLE_REPRISE_ESSAIS:-3}"
attente="${GRADLE_REPRISE_ATTENTE:-60}"
motif='Could not (GET|HEAD|download|resolve all (files|dependencies)|find [^ ]+:[^ ]+:[^ ]+)|Received status code (408|429|5[0-9][0-9])|Read timed out|Connection reset'

code=1
for essai in $(seq 1 "$essais"); do
  journal="$(mktemp)"
  ./gradlew "$@" 2>&1 | tee "$journal"
  code="${PIPESTATUS[0]}"
  if [ "$code" -eq 0 ]; then
    rm -f "$journal"
    exit 0
  fi
  if ! grep -qE "$motif" "$journal"; then
    rm -f "$journal"
    exit "$code"
  fi
  rm -f "$journal"
  if [ "$essai" -lt "$essais" ]; then
    echo "::warning::Dépendance non servie par le dépôt Maven (essai $essai/$essais) : nouvel essai dans ${attente} s."
    sleep "$attente"
  fi
done
echo "::error::Dépendance toujours non servie après $essais essais."
exit "$code"
