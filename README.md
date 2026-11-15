# Le dîner des philosophes en microservices — ING2 GSI4 (Équipe 4)

Java 21 · Spring Boot 3.3.5 · Maven multi-modules. Support de soutenance : voir [RAPPORT.txt](./RAPPORT.txt).

    mvn -B verify                                   # build + tous les tests
    mvn -B -pl token-philosopher test               # un seul module
    docker compose --profile token up --build       # protocole à jetons (5 pairs, ports 8200..8204)
    kubectl apply -f k8s/                           # après `kind load docker-image philo/<module>:latest`

> **Note sur le superviseur centralisé :** `SUPERVISOR_LOCKING` vaut `false` par défaut dans `supervisor-service` (pour démontrer la condition de course). Pour exécuter le mode atomique sans interblocage (`PHILO_MODE_SUP=ATOMIC`), démarrer le superviseur avec `SUPERVISOR_LOCKING=true`.

Modules : `philosopher-service`, `monitor-service`, `supervisor-service`, `token-philosopher`, `zk-philosopher`, `graph-common`, `graph-master`, `graph-worker`.