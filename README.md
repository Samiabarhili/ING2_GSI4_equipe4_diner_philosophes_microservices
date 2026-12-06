# Dining Philosophers
> Réalisé par Barhili Samia, Izza Nassim et Tirsane Maïssa

## Rapport
- [Rapport - Dining Philosophers](Rapport%20_%20dining_philosophers.pdf)

## Prérequis
- Java 21
- Maven 3.9+
- Docker & Docker Compose

## 1. Lancer l'infrastructure (Kafka & ZooKeeper)
```bash
docker compose up -d
```
## 2. Compiler et lancer les tests

```bash
# Tout compiler
mvn -pl philosopher-service test-compile

# Lancer les tests principaux (jetons, concurrence, ZooKeeper, Master–Worker)
mvn -pl philosopher-service test -Dtest=TokenStateTest,TokenNodeTest,TokenProtocolConcurrencyTest,TokenIntegrationTest,TokenStrategyTest,ZooKeeperStrategyTest,MasterWorkerTest

# Lancer le benchmark Master–Worker
mvn -pl philosopher-service test -Dtest=DegreeBenchmarkTest
```

## 3. Lancer un nœud en local
```bash
mvn -pl philosopher-service spring-boot:run
```

## 4. Arrêter les conteneurs
```bash
docker compose down
```

## Ports / localhost
- ZooKeeper : `localhost:2181`
- Kafka : `localhost:9092`
- Service philosophe : `http://localhost:8080`
