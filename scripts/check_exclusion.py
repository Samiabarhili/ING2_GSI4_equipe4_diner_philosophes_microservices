#!/usr/bin/env python3
import json, sys, urllib.request
from datetime import datetime

N = int(sys.argv[1]) if len(sys.argv) > 1 else 5
OFFSET = int(sys.argv[2]) if len(sys.argv) > 2 else 2
URL = "http://localhost:8090/api/history/philo-{}"

def ts(s):  # "2026-12-05T10:38:33.466039811Z" -> secondes (flottant)
    base, frac = s.rstrip("Z").split(".")
    return datetime.fromisoformat(base).timestamp() + float("0." + frac)

def intervals(events):
    """Associe chaque EATING au DONE suivant."""
    out, start = [], None
    for e in sorted(events, key=lambda e: e["clock"]):
        if e["type"] == "EATING":
            start = ts(e["at"])
        elif e["type"] == "DONE" and start is not None:
            out.append((start, ts(e["at"])))
            start = None
    return out

forks = {i: {i, (i + OFFSET) % N} for i in range(N)}
hist = {}
for i in range(N):
    with urllib.request.urlopen(URL.format(i)) as r:
        hist[i] = intervals(json.load(r))

print("Repas par philosophe :", {i: len(v) for i, v in hist.items()})

violations = 0
for a in range(N):
    for b in range(a + 1, N):
        shared = forks[a] & forks[b]
        if not shared:
            continue
        for (s1, e1) in hist[a]:
            for (s2, e2) in hist[b]:
                overlap = min(e1, e2) - max(s1, s2)
                if overlap > 0:
                    violations += 1
                    print(f"CHEVAUCHEMENT P{a}/P{b} sur fourchette(s) {sorted(shared)} : {overlap*1000:.1f} ms")

# max de mangeurs simultanés
points = []
for v in hist.values():
    for s, e in v:
        points += [(s, 1), (e, -1)]
cur = best = 0
for _, d in sorted(points):
    cur += d
    best = max(best, cur)

paires = sorted((a, b) for a in range(N) for b in range(a + 1, N) if forks[a] & forks[b])
print("Paires qui partagent une fourchette :", paires)
print("Max de mangeurs simultanés :", best)
print("RÉSULTAT :", "OK, aucune fourchette partagée en même temps" if violations == 0
      else f"{violations} violation(s) d'exclusion mutuelle")