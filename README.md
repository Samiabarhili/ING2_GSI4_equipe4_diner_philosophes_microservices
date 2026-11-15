# Le dîner des philosophes en microservices

Java 21 · Spring Boot 3.3.5 · Maven multi-modules. 
Support de soutenance : voir [RAPPORT.txt](./RAPPORT.txt).

    mvn -B verify                                   # build + tous les tests
    mvn -B -pl token-philosopher test               # un seul module
    docker compose --profile token up --build       # protocole à jetons (5 pairs, ports 8200..8204)
    kubectl apply -f k8s/                           # après `kind load docker-image philo/<module>:latest`

Modules : philosopher-service, monitor-service, supervisor-service, token-philosopher, zk-philosopher,
graph-common, graph-master, graph-worker.
