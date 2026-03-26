# Script de présentation – MQTT & Mosquitto (Projet Quiz Multiplayer)

## 1) Pitch (30 secondes)

Bonjour, dans notre architecture, **REST** gère les opérations CRUD et l’état persistant (auth, lobby, game config, highscores), tandis que **MQTT** gère le **temps réel**:
- réponses des joueurs,
- états de jeu,
- heartbeat/ping,
- synchronisation contrôleurs.

Le broker est **Mosquitto** dans Docker, et tous les topics sont préfixés par **`group-40/`** pour isoler notre groupe.

---

## 2) Architecture MQTT en 1 minute

### Composants
- **Mosquitto** (broker): ports `1883` (MQTT TCP) et `9001` (WebSocket).
- **Java Backend (Vert.x)**:
  - `MqttVerticle` = connexion broker.
  - `MqttController` = routage MQTT <-> EventBus.
  - `MqttService` = publication des topics.
- **Web Controller**:
  - Se connecte en WebSocket MQTT.
  - Publie les réponses.
  - Répond aux pings backend.

### Principe de flux
`Web/Hardware Controller -> MQTT topic -> MqttController -> EventBus -> Game/Lobby Service`

`Game/Lobby Service -> EventBus -> MqttService -> MQTT topic -> Controllers`

---

## 3) Mosquitto: ce qui est implémenté

## Docker Compose
- Service `mosquitto` avec:
  - `1883:1883` (MQTT)
  - `9001:9001` (MQTT over WebSocket)
- Auth activée (`allow_anonymous false`) avec `password_file`.

## Config Mosquitto
- `port 1883`
- `listener 9001`
- `protocol websockets`

Donc:
- Backend Java se connecte en **TCP 1883**.
- Web controller se connecte en **WS 9001**.

---

## 4) Topics MQTT (version actuelle, conforme proposition prof)

Préfixe global: **`group-40/`**

### A) Controller & Status
- `group-40/controller/{controllerId}/register`
  - Sens: controller -> backend
  - Usage: auto-enregistrement controller côté backend.

- `group-40/controller/{controllerId}/ping`
  - Sens: backend -> controller
  - Usage: pre-question ping ciblé.

- `group-40/controller/{controllerId}/pong`
  - Sens: controller -> backend
  - Usage: heartbeat/ping response, maintien actif.

### B) Player & Ready
- `group-40/player/{playerId}/ready`
  - Entrant controller -> backend (toggle ready)
  - Sortant backend -> clients (propagation ready state)

- `group-40/player/{playerId}/status`
  - Sortant backend -> clients (statut joueur: connected/ready/controller).

### C) Game Events
- `group-40/game/state`
  - backend -> clients (LOBBY/COUNTDOWN/QUESTION/EVALUATION/END)

- `group-40/game/question`
  - backend -> clients (question, options, durée)

- `group-40/player/{playerId}/answer`
  - controller -> backend (selectedOption/timestamp)

- `group-40/player/{playerId}/result`
  - backend -> joueur (correct, points, etc.)

### D) Compatibilité conservée
En plus, on garde des topics historiques pour compatibilité interne:
- `group-40/game/answer`
- `group-40/game/pre-question-ping-response`
- `group-40/game/events/{event}`
- `group-40/lobby/events/{event}`

---

## 5) Mapping code -> fonctionnalité

## Backend Java
- `MqttVerticle`
  - Connecte le client MQTT avec user/pass.

- `MqttController`
  - **Consumers EventBus** pour publier vers MQTT.
  - **publishHandler MQTT** pour convertir les messages entrants en événements EventBus:
    - `game.mqtt.answer`
    - `lobby.mqtt.ready`
    - `controller.mqtt.register`
    - `controller.mqtt.pong`

- `MainVerticle`
  - Branche les consumers EventBus vers les services métier:
    - `game.mqtt.answer` -> `gameService.submitAnswer(...)`
    - `lobby.mqtt.ready` -> `lobby.setPlayerReady(...)`
    - `controller.mqtt.register` -> `playerService.registerControllerFromMqtt(...)`
    - `controller.mqtt.pong` -> `playerService.updateHeartbeatByControllerId(...)`

- `GameService`
  - Pre-question ping lancé avant chaque question.
  - Timeout 3 secondes: non-réponse -> retrait des active players.

## Web Controller
- Subscribe:
  - `group-40/game/#`
  - `group-40/player/{controllerId}/result`
  - `group-40/controller/{controllerId}/ping`
- Publish:
  - `group-40/player/{controllerId}/answer`
  - `group-40/controller/{controllerId}/pong`

---

## 6) Règles heartbeat/ping (à expliquer au prof)

## Heartbeat régulier (10s / 20s)
- Le controller web envoie un heartbeat REST toutes les 10s.
- Backend exécute un check périodique toutes les 10s.
- Si 2 heartbeats manqués (~20s), controller marqué `OFFLINE`.

## Pre-question ping (3s)
- Avant chaque nouvelle question:
  1. backend publie ping,
  2. controllers répondent `pong`,
  3. après 3s, non-répondants exclus des active players.
- Le rythme de partie n’est pas rallongé.

---

## 7) Script oral prêt à dire (2-3 min)

1. « Nous avons séparé REST et MQTT: REST pour la persistance, MQTT pour le temps réel. »
2. « Mosquitto tourne dans Docker avec auth, port 1883 pour backend et 9001 WS pour navigateur. »
3. « Tous les topics sont préfixés `group-40/` pour isolation inter-groupes. »
4. « Le backend reçoit `player/{id}/answer`, transforme en EventBus, puis `GameService.submitAnswer`. »
5. « Les événements de jeu sont republies vers `game/state`, `game/question` et `player/{id}/result`. »
6. « Pour la robustesse, on a deux mécanismes: heartbeat régulier 10s/20s et pre-question ping 3s. »
7. « Si un controller ne répond pas, il est marqué déconnecté et ne bloque pas le flow. »

---

## 8) Démo live (checklist)

## Préparation
```bash
docker compose up -d --build
```

## Observer tous les topics du groupe
```bash
mosquitto_sub -h localhost -p 1883 -u test -P test1234 -t 'group-40/#' -v
```

## Simuler un register controller
```bash
mosquitto_pub -h localhost -p 1883 -u test -P test1234 \
  -t 'group-40/controller/hw-01/register' \
  -m '{"controllerType":"HARDWARE","ts":1704534000000}'
```

## Simuler un ready player
```bash
mosquitto_pub -h localhost -p 1883 -u test -P test1234 \
  -t 'group-40/player/alice/ready' \
  -m '{"ready":true,"username":"alice","ts":1704534000000}'
```

## Simuler une answer player
```bash
mosquitto_pub -h localhost -p 1883 -u test -P test1234 \
  -t 'group-40/player/alice/answer' \
  -m '{"selectedOption":"A","questionId":12,"timestamp":1704534000000,"username":"alice"}'
```

## Simuler un pong controller
```bash
mosquitto_pub -h localhost -p 1883 -u test -P test1234 \
  -t 'group-40/controller/hw-01/pong' \
  -m '{"requestId":"uuid-123","ts":1704534000000,"username":"alice"}'
```

---

## 9) Points forts à mettre en avant

- Isolation inter-groupes (`group-40/`).
- Compatibilité progressive (anciens topics gardés).
- Event-driven propre avec Vert.x EventBus.
- Gestion robuste des déconnexions (heartbeat + pre-question ping).
- Tests backend passants.

---

## 10) Questions probables du prof (et réponse courte)

- **Pourquoi garder des topics legacy ?**
  - Pour migration sans casser les clients existants.

- **Pourquoi heartbeat REST + MQTT pong ?**
  - REST couvre le web-controller actuel, MQTT pong couvre les contrôleurs orientés topic.

- **Que se passe-t-il si un joueur tombe pendant la partie ?**
  - Il ne compte plus comme actif, la partie continue sans blocage.

- **Comment garantissez-vous le timing 3 secondes ?**
  - Timer backend strict, ping lancé en parallèle de l’évaluation.

---

Fin du script.