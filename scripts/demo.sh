#!/usr/bin/env bash
# Demonstrations rapides (apres docker compose up). Exemples :
set -e
echo "== Interblocage (superviseur naif) =="; curl -s localhost:8110/state; echo
echo "== Chronologie reordonnee par Lamport =="; curl -s localhost:8100/timeline | head -c 600; echo
echo "== Protocole a jetons : statut des 5 pairs =="; for i in 0 1 2 3 4; do curl -s localhost:820$i/status; echo; done
echo "== Master-Worker =="; curl -s "localhost:8300/degrees?nodes=5000&edges=50000&partitions=6"; echo
curl -s "localhost:8300/reach?nodes=5000&edges=8000&s=0&t=42"; echo
