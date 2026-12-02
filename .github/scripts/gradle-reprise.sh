#!/usr/bin/env bash
# 2026-12-02 — lance `./gradlew` avec les arguments donnés, et le relance si l'échec vient d'une DÉPENDANCE que le
# dépôt Maven n'a pas servie : téléchargement interrompu, 404 ou 429 passagers, erreur 5xx. Toute autre erreur
# (lint, test, compilation) échoue aussitôt, avec le code de Gradle.
#
# Pourquoi : les 1er et 2 décembre 2026, cinq runs ont échoué sur une dépendance que le dépôt n'a pas servie
# (« Could not find io.mockk:mockk:1.14.12 », « Could not GET … nativeruntime-dist-compat-1.0.20.jar », « could not
# resolve plugin artifact … ksp »), alors que les mêmes versions passaient avant et après. La cause qui les rendait
# FRÉQUENTS (un cache Gradle partagé par deux jobs, enregistré incomplet) est corrigée par `setup-gradle` ; il reste
# des téléchargements légitimes — une version nouvelle, une PR, la version précédente du test de mise à jour — et
# une panne passagère du dépôt ne doit pas rougir la CI sans défaut dans le code.
#
# L'attente croît à chaque essai (1 min, puis 2). Sur un 429 (« Too Many Requests »), elle part de 3 min (3, puis
# 6) : Maven Central limite le débit par adresse, et les runners de GitHub partagent les leurs. Le 2 décembre, les
# trois essais à 60 s d'intervalle d'un même run sont tous tombés dans la fenêtre de la limite, sur un fichier de
# 165 Mo (`nativeruntime-dist-compat`, de Robolectric).
#
# Réglages : GRADLE_REPRISE_ESSAIS (3 par défaut), GRADLE_REPRISE_ATTENTE et GRADLE_REPRISE_ATTENTE_429 en secondes
# (60 et 180 par défaut).
set -uo pipefail

essais="${GRADLE_REPRISE_ESSAIS:-3}"
attente="${GRADLE_REPRISE_ATTENTE:-60}"
attente_429="${GRADLE_REPRISE_ATTENTE_429:-180}"
motif='Could not (GET|HEAD|download|resolve all (files|dependencies)|find [^ ]+:[^ ]+:[^ ]+)|[Cc]ould not resolve plugin artifact|Received status code (408|429|5[0-9][0-9])|Read timed out|Connection reset'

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
  # Un plugin non servi a droit à la même attente : Gradle n'en donne pas le code HTTP, mais le portail des plugins
  # renvoie vers Maven Central pour les artefacts qui y sont publiés (Kotlin) — même limite de débit (le 2 décembre,
  # trois essais à 1 puis 2 min n'ont pas suffi pour `org.jetbrains.kotlin.plugin.compose`).
  if grep -qE 'status code 429|[Cc]ould not resolve plugin artifact' "$journal"; then
    pause=$((attente_429 * essai))
  else
    pause=$((attente * essai))
  fi
  rm -f "$journal"
  if [ "$essai" -lt "$essais" ]; then
    echo "::warning::Dépendance non servie par le dépôt Maven (essai $essai/$essais) : nouvel essai dans ${pause} s."
    sleep "$pause"
  fi
done
echo "::error::Dépendance toujours non servie après $essais essais."
exit "$code"
