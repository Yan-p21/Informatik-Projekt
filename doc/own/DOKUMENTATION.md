# Multiplayer Quiz-Game - Technische Dokumentation

**Projekt:** Multiplayer Trivia Quiz  
**Semester:** Wintersemester 2025/2026  
**Version:** 1.0  
**Datum:** März 2026

---

## Inhaltsverzeichnis

1. [Projektübersicht](#projektübersicht)
2. [Systemarchitektur](#systemarchitektur)
3. [Komponenten](#komponenten)
4. [Softwarearchitektur](#softwarearchitektur)
5. [Datenbankdesign](#datenbankdesign)
6. [API-Dokumentation](#api-dokumentation)
7. [MQTT-Kommunikation](#mqtt-kommunikation)
8. [Arduino/ESP32-Firmware](#arduinoesp32-firmware)
9. [Frontend-Architektur](#frontend-architektur)
10. [Installation und Inbetriebnahme](#installation-und-inbetriebnahme)
11. [Betrieb und Wartung](#betrieb-und-wartung)
12. [Dépannage](#dépannage)
13. [Technische Spezifikationen](#technische-spezifikationen)

---

## 1. Projektübersicht

### 1.1 Zielstellung

Das Projekt „Multiplayer Quiz-Game" ist ein vollständig verteiltes Quizspiel-System, das verschiedene Kommunikationstechnologien und Architekturmuster praktisch umsetzt:

- **Verteilte Systeme:** Client-Server-Architektur mit mehreren Client-Typen
- **Asynchrone Kommunikation:** MQTT-basierte Event-Verarbeitung
- **Hardware-Integration:** Einbindung von Mikrokontrollern (Arduino/ESP32)
- **State-Management:** Zustandsverwaltung für Spielfluss und Spielersessions
- **Fehlertoleranz:** Robuste Behandlung von Verbindungsabbrüchen

### 1.2 Projektziele

- Implementierung eines Multiplayer-Quizspiels mit mehreren Spielmodi (5, 10, 20 Fragen)
- Integration von zwei Controller-Typen: Hardware-Controller und Web-Controller
- Implementierung von Authentifizierung und RFID-Integration
- Entwicklung eines zuverlässigen Kommunikationssystems
- Umsetzung eines Hochscore-Systems

### 1.3 Technologie-Stack

| Komponente | Technologie | Version |
|-----------|-------------|---------|
| **Backend** | Java + Vert.x | 21 / 4.5.13 |
| **Datenbank** | MariaDB | Latest |
| **Messaging** | MQTT (Mosquitto) | Latest |
| **Microcontroller** | Arduino R4 WiFi / ESP32 | - |
| **Frontend** | HTML5, CSS3, JavaScript, Bootstrap | 5.x |
| **Container** | Docker & Docker Compose | Latest |

---

## 2. Systemarchitektur

### 2.1 Überblick der Architektur

```
┌─────────────────────────────────────────────────────────────┐
│                     Internet-Ebene                          │
├─────────────────────────────────────────────────────────────┤
│                                                             │
│  ┌──────────────────┐  ┌──────────────────┐              │
│  │  Web-Frontend    │  │  Web-Controller  │              │
│  │  (Browser)       │  │  (Browser)       │              │
│  └────────┬─────────┘  └────────┬─────────┘              │
│           │                     │                        │
│           └──────────┬──────────┘                         │
│                      │ HTTP/REST                         │
│           ┌──────────▼──────────┐                        │
│           │   HTTP-Server       │                        │
│           │   (Vert.x)          │                        │
│           └──────────┬──────────┘                        │
│                      │                                  │
└──────────────────────┼──────────────────────────────────┘
                       │
        ┌──────────────┼──────────────┐
        │              │              │
        │ REST API     │ EventBus     │
        │              │              │
        ▼              ▼              ▼
┌──────────────┐  ┌──────────────┐  ┌──────────────────┐
│   Business   │  │   GameState  │  │  MQTT-Verarbeitung
│    Logic     │  │   Manager    │  │  (MqttVerticle)
└──────────────┘  └──────────────┘  └────────┬─────────┘
                                             │
                    ┌────────────────────────┼────────────────────────┐
                    │              MQTT-Messaging                     │
                    │         (Mosquitto Broker)                      │
                    └────────┬───────────────────────────────┬────────┘
                             │                               │
                    ┌────────▼────────┐            ┌────────▼────────┐
                    │ Hardware-       │            │ Web-Controller  │
                    │ Controller      │            │ MQTT Client     │
                    │ (ESP32/Arduino) │            └─────────────────┘
                    └────────────────┘

        ┌──────────────────────────────────────────┐
        │       Persistente Ebene                  │
        │  ┌──────────────────────────────────┐   │
        │  │      MariaDB Database            │   │
        │  │  - Users/Authentifizierung       │   │
        │  │  - Questions (Fragen)            │   │
        │  │  - Game Sessions                 │   │
        │  │  - Highscores                    │   │
        │  │  - Player States                 │   │
        │  └──────────────────────────────────┘   │
        └──────────────────────────────────────────┘
```

### 2.2 Kommunikationsprotokolle

#### REST API
- **Zweck:** Synchrone HTTP-Kommunikation zwischen Frontend und Backend
- **Format:** JSON
- **Port:** 8080 (Standard)
- **Authentifizierung:** Benutzer-Session

#### MQTT
- **Zweck:** Asynchrone Event-basierte Kommunikation
- **Broker:** Mosquitto
- **Port:** 1883 (Standard), 9001 (WebSocket)
- **Themen-Struktur:** 
  - `trivia/game/*` - Spielbezogene Events
  - `trivia/player/*` - Spielerbezogene Events
  - `trivia/heartbeat/*` - Verbindungsüberwachung

### 2.3 Container-Architektur

Das System ist vollständig containerisiert:

```
┌─────────────────────────────────────────────────────────────┐
│                     Docker Compose                          │
├─────────────────────────────────────────────────────────────┤
│                                                             │
│  ┌──────────────┐  ┌──────────────┐  ┌──────────────┐    │
│  │  Mosquitto   │  │   MariaDB    │  │ Java-Backend │    │
│  │  Container   │  │  Container   │  │  Container   │    │
│  │              │  │              │  │              │    │
│  │ Port: 1883   │  │ Port: 3306   │  │ Port: 8080   │    │
│  │      9001    │  │              │  │ Port: 8081   │    │
│  └──────────────┘  └──────────────┘  └──────────────┘    │
│                                                             │
│  ┌──────────────────────────────────────┐                │
│  │   Nginx (Frontend-Server)            │                │
│  │     Port: 80, 443                    │                │
│  │     Port: 8000 (Web-Controller)      │                │
│  └──────────────────────────────────────┘                │
│                                                             │
└─────────────────────────────────────────────────────────────┘

Volumes:
- mariadb_data: Persistente Datenspeicherung
- mosquitto/config: MQTT-Konfiguration
- mosquitto/data: MQTT-Persistenz
- mosquitto/log: MQTT-Logs
```

---

## 3. Komponenten

### 3.1 Hardware-Controller (ESP32/Arduino R4 WiFi)

#### Technische Spezifikationen
- **Microcontroller:** Arduino R4 WiFi (Renesas RA4M1)
- **Speicher:** 256 KB RAM, 2 MB Flash
- **Konnektivität:** WiFi 802.11b/g/n
- **Spannungsversorgung:** USB oder externe Stromversorgung

#### Hardware-Komponenten
1. **Push-Buttons:** 4x physische Buttons für Antwortauswahl (A, B, C, D)
2. **NeoPixel LEDs:** 4x addressierbare RGB-LEDs für visuelles Feedback
3. **OLED-Display:** 128x64 Display für Informationsanzeige
4. **RFID-Reader:** MFRC522 für Kontaktloses Authentifizieren
5. **WiFi-Modul:** Integriertes WiFi für Netzwerkverbindung

#### Funktionalität
- **Authentifizierung:** RFID-Scan oder Benutzerdaten
- **Spielinteraktion:** Button-Presses für Antwortauswahl
- **Echtzeit-Feedback:** LED-Blinken und OLED-Anzeige
- **MQTT-Kommunikation:** Verbindung zum zentralen MQTT-Broker
- **Verbindungsüberwachung:** Heartbeat-Mechanismus

### 3.2 Web-Controller (Browser-basiert)

#### Features
- **Responsive Design:** Vollständig responsive Benutzeroberfläche
- **Cross-Browser-Kompatibilität:** Modern browsers (Chrome, Firefox, Safari, Edge)
- **Separate URL:** Zugreifbar über `/controller`
- **Controller-ID:** Zufällige eindeutige ID pro Browser-Instanz

#### Komponenten
- 4 große Antwort-Buttons (A, B, C, D)
- Ready/Not-Ready Toggle
- Punkte-Anzeige
- Spielerstatus-Anzeige

### 3.3 Web-Frontend

#### Features
- **Lobby:** Spieler-Management und Vorbereitung
- **Spielfluss:** Live Quiz-Anzeige und Scoring
- **Authentifizierung:** Login und Registration
- **Profilverwaltung:** RFID-Verwaltung
- **Highscores:** Ranking und Statistiken

#### Technologien
- **HTML/CSS:** Bootstrap 5 für Styling
- **JavaScript:** Vanilla JS für Interaktivität
- **WebSocket/Polling:** Echtzeit-Updates

### 3.4 Java-Backend (Vert.x)

#### Architektur
Das Backend ist als Reactive Application mit Vert.x implementiert:

```
MainVerticle (Bootstrapping)
    ├── HttpServerVerticle
    │   ├── UserController
    │   ├── PlayerController
    │   ├── LobbyController
    │   ├── GameController
    │   ├── ObjectController
    │   └── HighscoreController
    ├── MqttVerticle
    │   ├── MQTT-Client
    │   ├── Message-Handler
    │   └── Event-Publisher
    ├── GameStateManager (Singleton)
    │   ├── Game-State
    │   ├── Player-States
    │   └── Session-Management
    └── Periodic Tasks
        └── Connection-Monitoring
```

#### Hauptkomponenten

**MainVerticle:**
- Bootstrapping des Gesamtsystems
- JDBC-Pool-Initialisierung
- Deployment von Http- und MQTT-Verticles
- Periodische Überwachung offline Spieler

**HttpServerVerticle:**
- REST-API-Server
- Request-Handling
- Response-Formatting

**MqttVerticle:**
- MQTT-Verbindung zum Broker
- Topic-Subscriptions
- MQTT-Events verarbeiten
- Events an Backend publishen

**GameStateManager:**
- Verwaltung des globalen Spielzustands
- Synchronisierung zwischen Clients
- Chronologie und Sequenzierung von Spielereignissen

#### Wichtige Services
- `UserService`: Benutzerverwaltung und Authentifizierung
- `PlayerService`: Spieler-Lifecycle-Management
- `GameService`: Spiellogik und Ablauf
- `HighscoreService`: Ranking-Verwaltung
- `LobbyService`: Lobby-Verwaltung

### 3.5 Datenbank (MariaDB)

#### Struktur
- **Relationales Modell:** Normalisierte Struktur
- **Charset:** UTF-8 für internationale Unterstützung
- **Transaktionen:** InnoDB-Engine für ACID-Compliance

#### Haupttabellen
- `users`: Benutzerkonten und Authentifizierung
- `players`: Aktive Spieler in Sessions
- `game_sessions`: Spielinstanzen
- `questions`: Fragenpool
- `categories`: Fragentypen
- `answers_submitted`: Eingereichte Antworten
- `highscores`: Ranking-Daten
- `rfid_mappings`: RFID-zu-Benutzer-Zuordnung

### 3.6 Messaging-Broker (Mosquitto)

#### Konfiguration
- **Port:** 1883 (Standard), 9001 (WebSocket)
- **Authentifizierung:** Benutzername/Passwort
- **Persistenz:** Enabled für Message-Retention

#### Sicherheit
- Passwortgeschützt
- Credentials aus `.env` Datei
- Separate Benutzer pro Komponente empfohlen

---

## 4. Softwarearchitektur

### 4.1 Design-Patterns

#### Model-View-Controller (MVC)
- **Model:** Datenbankmodelle und Business-Logic
- **View:** HTML/CSS/JavaScript Frontend
- **Controller:** HTTP- und MQTT-Handler

#### Observer-Pattern
- Event-Bus für Kommunikation zwischen Components
- MQTT-basierte Subscription/Notification

#### Singleton-Pattern
- GameStateManager für globale Zustandsverwaltung
- DatabaseClient für Connection-Pooling

#### State-Machine
- Spielfluss-Verwaltung mit definierten Zuständen:
  - `LOBBY` → `STARTING` → `RUNNING` → `RESULTS` → `LOBBY`

### 4.2 Error-Handling

#### Fehlerbehandlungsstrategie
1. **Input-Validierung:** Alle API-Eingaben validieren
2. **Exception-Handling:** Try-Catch Blöcke mit Logging
3. **Graceful Degradation:** Fallbacks bei Fehler
4. **Benutzer-Feedback:** Aussagekräftige Fehlermeldungen

#### Häufige Fehlerszenarios
- **Datenbankfehler:** Connection-Fallback, Retry-Mechanismus
- **MQTT-Fehler:** Automatic Reconnection
- **Network-Fehler:** Offline-Mode und Resync
- **Spieler-Disconnect:** Markierung als offline, Fortlauf des Spiels

### 4.3 Sicherheit

#### Authentifizierung
- **Passwort-Hashing:** salted hashes erforderlich
- **Session-Management:** Token-basiert
- **RFID-Authentifizierung:** Optional, zusätzliche Sicherheit

#### Autorisierung
- **Role-Based Access Control:** Player, Admin Rollen
- **Controller-Binding:** Spieler an einen Controller gebunden

#### Datenschutz
- **Persönliche Daten:** Minimal erfasst (Benutzername, Passwort)
- **Verschlüsselte Verbindungen:** HTTPS in Produktion
- **MQTT-Passwort:** Aus Umgebungsvariablen

---

## 5. Datenbankdesign

### 5.1 Entity-Relationship-Diagramm

```
┌──────────────┐
│    users     │
├──────────────┤
│ user_id (PK) │
│ username (UK)│
│ password     │
│ created_at   │
└────┬─────────┘
     │
     │ 1:1
     │
     ├──────────────────┐
     │                  │
     │          ┌───────▼──────────┐
     │          │  rfid_mappings   │
     │          ├──────────────────┤
     │          │ id (PK)          │
     │          │ user_id (FK)     │
     │          │ rfid_id          │
     │          └──────────────────┘
     │
     │ 1:N
     │
     ▼
┌──────────────────────┐
│     players          │
├──────────────────────┤
│ player_id (PK)      │
│ user_id (FK)        │
│ session_id (FK)     │
│ controller_id       │
│ status              │
│ is_ready            │
│ joined_at           │
└────┬────────────────┘
     │ 1:N
     │
     ├──────────────────────────────┐
     │                              │
     ▼                              ▼
┌─────────────────────┐      ┌──────────────────────┐
│ answers_submitted   │      │  game_sessions       │
├─────────────────────┤      ├──────────────────────┤
│ id (PK)             │      │ session_id (PK)      │
│ player_id (FK)      │      │ question_count       │
│ question_id (FK)    │      │ current_question     │
│ answer              │      │ status               │
│ submitted_at        │      │ started_at           │
│ points_awarded      │      │ ended_at             │
└─────────────────────┘      └──────────────────────┘
     ▲
     │
     │ N:1
     │
     ├────────────────────────────────┐
     │                                │
     ▼                                ▼
┌─────────────────────┐      ┌──────────────────────┐
│    questions        │      │    highscores        │
├─────────────────────┤      ├──────────────────────┤
│ question_id (PK)   │      │ id (PK)              │
│ category_id (FK)   │      │ user_id (FK)         │
│ text               │      │ game_mode            │
│ option_a           │      │ score                │
│ option_b           │      │ achieved_at          │
│ option_c           │      │ rank                 │
│ option_d           │      └──────────────────────┘
│ correct_answer     │
│ difficulty         │
│ created_at         │
└─────────────────────┘
     ▲
     │
     │ N:1
     │
     ▼
┌──────────────────────┐
│     categories       │
├──────────────────────┤
│ category_id (PK)    │
│ name                │
│ description         │
└──────────────────────┘
```

### 5.2 Tabellenstruktur

#### Tabelle: `users`
```sql
CREATE TABLE users (
    user_id INT PRIMARY KEY AUTO_INCREMENT,
    username VARCHAR(255) UNIQUE NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_username (username)
);
```

#### Tabelle: `rfid_mappings`
```sql
CREATE TABLE rfid_mappings (
    id INT PRIMARY KEY AUTO_INCREMENT,
    user_id INT NOT NULL UNIQUE,
    rfid_id VARCHAR(100) UNIQUE NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE
);
```

#### Tabelle: `players`
```sql
CREATE TABLE players (
    player_id INT PRIMARY KEY AUTO_INCREMENT,
    user_id INT NOT NULL,
    session_id INT,
    controller_id VARCHAR(100),
    status ENUM('active', 'disconnected') DEFAULT 'active',
    is_ready BOOLEAN DEFAULT FALSE,
    joined_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE,
    FOREIGN KEY (session_id) REFERENCES game_sessions(session_id),
    INDEX idx_session (session_id),
    INDEX idx_controller (controller_id)
);
```

#### Tabelle: `game_sessions`
```sql
CREATE TABLE game_sessions (
    session_id INT PRIMARY KEY AUTO_INCREMENT,
    question_count INT NOT NULL DEFAULT 5,
    current_question INT DEFAULT 0,
    status ENUM('lobby', 'starting', 'running', 'results', 'ended') DEFAULT 'lobby',
    started_at TIMESTAMP NULL,
    ended_at TIMESTAMP NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
```

#### Tabelle: `questions`
```sql
CREATE TABLE questions (
    question_id INT PRIMARY KEY AUTO_INCREMENT,
    category_id INT NOT NULL,
    text TEXT NOT NULL,
    option_a VARCHAR(255) NOT NULL,
    option_b VARCHAR(255) NOT NULL,
    option_c VARCHAR(255) NOT NULL,
    option_d VARCHAR(255) NOT NULL,
    correct_answer ENUM('a', 'b', 'c', 'd') NOT NULL,
    difficulty ENUM('easy', 'medium', 'hard') DEFAULT 'medium',
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (category_id) REFERENCES categories(category_id),
    INDEX idx_category (category_id),
    INDEX idx_difficulty (difficulty)
);
```

#### Tabelle: `answers_submitted`
```sql
CREATE TABLE answers_submitted (
    id INT PRIMARY KEY AUTO_INCREMENT,
    player_id INT NOT NULL,
    question_id INT NOT NULL,
    session_id INT NOT NULL,
    answer ENUM('a', 'b', 'c', 'd'),
    submitted_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    points_awarded DECIMAL(10, 2) DEFAULT 0,
    FOREIGN KEY (player_id) REFERENCES players(player_id),
    FOREIGN KEY (question_id) REFERENCES questions(question_id),
    FOREIGN KEY (session_id) REFERENCES game_sessions(session_id),
    INDEX idx_player_session (player_id, session_id),
    INDEX idx_question (question_id)
);
```

#### Tabelle: `highscores`
```sql
CREATE TABLE highscores (
    id INT PRIMARY KEY AUTO_INCREMENT,
    user_id INT NOT NULL,
    game_mode INT NOT NULL,
    score DECIMAL(10, 2) NOT NULL,
    achieved_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    rank INT,
    FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE,
    INDEX idx_mode_score (game_mode, score DESC),
    INDEX idx_user (user_id)
);
```

### 5.3 Datenbank-Initialisierung

Die Datenbank wird automatisch beim Start initialisiert:
- `00-init.sql`: Tabellenerstellung
- `01-seed-categories.sql`: Fragentypen
- `02-12-seed-questions-*.sql`: Fragenpool pro Kategorie
- `13-seed-game-data.sql`: Test-Daten

---

## 6. API-Dokumentation

### 6.1 REST-Endpunkte

#### **USER CONTROLLER**

##### `POST /api/users/register`
Neue Benutzer registrieren

**Request:**
```json
{
    "username": "spieler1",
    "password": "sicherespasswort123"
}
```

**Response (201):**
```json
{
    "user_id": 1,
    "username": "spieler1",
    "message": "Benutzer erfolgreich registriert"
}
```

**Error (409):**
```json
{
    "error": "Benutzername existiert bereits"
}
```

---

##### `POST /api/users/login`
Benutzer authentifizieren

**Request:**
```json
{
    "username": "spieler1",
    "password": "sicherespasswort123"
}
```

**Response (200):**
```json
{
    "user_id": 1,
    "username": "spieler1",
    "token": "session_token_xyz"
}
```

**Error (401):**
```json
{
    "error": "Ungültige Anmeldedaten"
}
```

---

##### `GET /api/users/{user_id}`
Benutzerinformationen abrufen

**Response (200):**
```json
{
    "user_id": 1,
    "username": "spieler1",
    "rfid_id": "A1B2C3D4",
    "created_at": "2026-03-25T10:00:00Z"
}
```

---

##### `POST /api/users/{user_id}/rfid`
RFID-ID für einen Benutzer setzen

**Request:**
```json
{
    "rfid_id": "A1B2C3D4"
}
```

**Response (200):**
```json
{
    "message": "RFID erfolgreich gespeichert",
    "rfid_id": "A1B2C3D4"
}
```

---

##### `DELETE /api/users/{user_id}/rfid`
RFID-ID entfernen

**Response (200):**
```json
{
    "message": "RFID erfolgreich entfernt"
}
```

---

#### **PLAYER CONTROLLER**

##### `POST /api/players/join`
Spieler der Session hinzufügen

**Request:**
```json
{
    "user_id": 1,
    "controller_id": "web_random_id_123"
}
```

**Response (201):**
```json
{
    "player_id": 1,
    "user_id": 1,
    "controller_id": "web_random_id_123",
    "status": "active",
    "is_ready": false
}
```

---

##### `PUT /api/players/{player_id}/ready`
Ready-Status setzen

**Request:**
```json
{
    "is_ready": true
}
```

**Response (200):**
```json
{
    "player_id": 1,
    "is_ready": true,
    "message": "Ready-Status aktualisiert"
}
```

---

##### `GET /api/players/{player_id}`
Spielerinformationen abrufen

**Response (200):**
```json
{
    "player_id": 1,
    "user_id": 1,
    "username": "spieler1",
    "controller_id": "web_random_id_123",
    "status": "active",
    "is_ready": true,
    "current_points": 15,
    "joined_at": "2026-03-25T10:00:00Z"
}
```

---

#### **LOBBY CONTROLLER**

##### `GET /api/lobby`
Lobby-Zustand abrufen

**Response (200):**
```json
{
    "session_id": 1,
    "status": "lobby",
    "question_count": 10,
    "players": [
        {
            "player_id": 1,
            "username": "spieler1",
            "status": "active",
            "is_ready": true,
            "controller_type": "web"
        },
        {
            "player_id": 2,
            "username": "spieler2",
            "status": "active",
            "is_ready": false,
            "controller_type": "hardware"
        }
    ],
    "active_player_count": 2
}
```

---

##### `POST /api/lobby/exit`
Spieler aus der Lobby entfernen

**Request:**
```json
{
    "player_id": 1
}
```

**Response (200):**
```json
{
    "message": "Spieler aus Lobby entfernt"
}
```

---

#### **GAME CONTROLLER**

##### `POST /api/game/start`
Spiel starten

**Request:**
```json
{
    "question_count": 10
}
```

**Response (200):**
```json
{
    "session_id": 1,
    "status": "running",
    "question_count": 10,
    "current_question": 1,
    "message": "Spiel gestartet"
}
```

---

##### `GET /api/game/current`
Aktuelle Frage abrufen

**Response (200):**
```json
{
    "session_id": 1,
    "question_id": 1,
    "question_number": 1,
    "question_text": "Welche Programmiersprache ist plattformunabhängig?",
    "options": {
        "a": "Python",
        "b": "Java",
        "c": "C++",
        "d": "Rust"
    },
    "difficulty": "medium",
    "time_remaining": 28,
    "time_total": 30
}
```

---

##### `POST /api/game/answer`
Antwort einreichen (MQTT-primär, HTTP-Alternative)

**Request:**
```json
{
    "player_id": 1,
    "answer": "b"
}
```

**Response (200):**
```json
{
    "message": "Antwort registriert",
    "submitted_at": "2026-03-25T10:01:30Z"
}
```

---

##### `GET /api/game/results`
Aktuelle Ergebnisse abrufen

**Response (200):**
```json
{
    "question_id": 1,
    "correct_answer": "b",
    "results": [
        {
            "player_id": 1,
            "username": "spieler1",
            "answer": "b",
            "is_correct": true,
            "points_awarded": 2.7,
            "time_taken": 8
        },
        {
            "player_id": 2,
            "username": "spieler2",
            "answer": "a",
            "is_correct": false,
            "points_awarded": 0,
            "time_taken": 15
        }
    ],
    "next_question_in": 3
}
```

---

##### `POST /api/game/next`
Zur nächsten Frage fortfahren

**Response (200):**
```json
{
    "session_id": 1,
    "question_number": 2,
    "message": "Nächste Frage geladen"
}
```

---

##### `GET /api/game/end`
Spiel beenden und Gesamtergebnisse abrufen

**Response (200):**
```json
{
    "session_id": 1,
    "status": "ended",
    "final_results": [
        {
            "rank": 1,
            "username": "spieler1",
            "total_points": 25.5,
            "correct_answers": 8,
            "total_answers": 10
        },
        {
            "rank": 2,
            "username": "spieler2",
            "total_points": 18.2,
            "correct_answers": 6,
            "total_answers": 10
        }
    ],
    "ended_at": "2026-03-25T10:15:00Z"
}
```

---

#### **HIGHSCORE CONTROLLER**

##### `GET /api/highscores?mode=5`
Highscores für einen Spielmodus abrufen

**Response (200):**
```json
{
    "mode": 5,
    "highscores": [
        {
            "rank": 1,
            "user_id": 1,
            "username": "spieler1",
            "score": 15,
            "achieved_at": "2026-03-25T09:30:00Z"
        },
        {
            "rank": 2,
            "user_id": 2,
            "username": "spieler2",
            "score": 12,
            "achieved_at": "2026-03-25T09:00:00Z"
        }
    ]
}
```

---

#### **OBJECT CONTROLLER** (Hilfsfunktionen)

##### `GET /api/objects/categories`
Verfügbare Fragentypen abrufen

**Response (200):**
```json
{
    "categories": [
        {
            "category_id": 1,
            "name": "Programmieren",
            "description": "Allgemeine Programmierfragen"
        },
        {
            "category_id": 2,
            "name": "Datenbanken",
            "description": "SQL und Datenbankfragen"
        }
    ]
}
```

---

### 6.2 Fehler-Responses

Alle Endpunkte folgen einer standardisierten Fehler-Response:

**4xx Client Errors:**
```json
{
    "error": "Fehlerbeschreibung",
    "http_status": 400,
    "timestamp": "2026-03-25T10:00:00Z"
}
```

**5xx Server Errors:**
```json
{
    "error": "Interner Fehler",
    "error_id": "error_uuid",
    "http_status": 500,
    "timestamp": "2026-03-25T10:00:00Z"
}
```

---

## 7. MQTT-Kommunikation

### 7.1 Topic-Struktur

```
trivia/
├── game/
│   ├── start              # Spiel gestartet
│   ├── question/{qid}     # Neue Frage
│   ├── results/{qid}      # Frage-Ergebnisse
│   ├── end                # Spiel beendet
│   └── state              # Aktueller Spielzustand
├── player/
│   ├── {player_id}/answer    # Antwort eingereicht
│   ├── {player_id}/ready     # Ready-Status geändert
│   ├── {player_id}/joined    # Spieler beigetreten
│   └── {player_id}/left      # Spieler verlassen
├── heartbeat/
│   ├── ping               # Heartbeat Request
│   ├── {controller_id}/pong   # Heartbeat Response
│   └── {player_id}/update     # Player State Update
└── admin/
    ├── event/log          # Ereignis-Logging
    └── status             # System-Status
```

### 7.2 Message-Formate

#### Game Start Event
**Topic:** `trivia/game/start`
**Payload:**
```json
{
    "session_id": 1,
    "question_count": 10,
    "active_players": 2,
    "started_at": "2026-03-25T10:00:00Z"
}
```

#### Question Published
**Topic:** `trivia/game/question/1`
**Payload:**
```json
{
    "session_id": 1,
    "question_id": 1,
    "question_text": "Welche ist richtig?",
    "options": {
        "a": "Option A",
        "b": "Option B",
        "c": "Option C",
        "d": "Option D"
    },
    "time_limit": 30,
    "difficulty": "medium",
    "published_at": "2026-03-25T10:01:00Z"
}
```

#### Answer Submitted
**Topic:** `trivia/player/1/answer`
**Payload:**
```json
{
    "player_id": 1,
    "question_id": 1,
    "answer": "b",
    "submitted_at": "2026-03-25T10:01:15Z"
}
```

#### Question Results
**Topic:** `trivia/game/results/1`
**Payload:**
```json
{
    "question_id": 1,
    "correct_answer": "b",
    "submitted_answers": [
        {
            "player_id": 1,
            "username": "spieler1",
            "answer": "b",
            "is_correct": true,
            "time_taken": 15
        }
    ],
    "next_question_in": 3
}
```

#### Heartbeat Ping
**Topic:** `trivia/heartbeat/ping`
**Payload:**
```json
{
    "timestamp": "2026-03-25T10:00:00Z",
    "sequence": 45
}
```

#### Heartbeat Pong Response
**Topic:** `trivia/heartbeat/{controller_id}/pong`
**Payload:**
```json
{
    "controller_id": "web_abc123",
    "player_id": 1,
    "timestamp": "2026-03-25T10:00:00Z",
    "sequence": 45
}
```

#### Ready Status Change
**Topic:** `trivia/player/1/ready`
**Payload:**
```json
{
    "player_id": 1,
    "is_ready": true,
    "all_ready": false,
    "countdown_started": false,
    "changed_at": "2026-03-25T10:00:00Z"
}
```

#### Player Joined
**Topic:** `trivia/player/5/joined`
**Payload:**
```json
{
    "player_id": 5,
    "user_id": 5,
    "username": "neuer_spieler",
    "controller_id": "hw_esp32_001",
    "controller_type": "hardware",
    "joined_at": "2026-03-25T10:00:30Z"
}
```

### 7.3 Quality of Service (QoS)

- **QoS 0:** Fire-and-Forget (für Echtzeit-Events wie Heartbeats)
- **QoS 1:** At-Least-Once (für wichtige Daten wie Antworten)
- **QoS 2:** Exactly-Once (für kritische Transaktionen)

### 7.4 Verbindungsüberwachung (Heartbeat-Protokoll)

```
Server                          Client (Hardware/Web)
  │                                    │
  │────────── Ping (QoS 0) ────────────>
  │                                    │
  │                          [verarbeite Anfrage]
  │                                    │
  │<────────── Pong (QoS 1) ──────────│
  │                                    │
  [Aktualisiere Last-Seen Timestamp]  │
  
  
[Nach 20 Sekunden ohne Pong → Client als offline markieren]
```

---

## 8. Arduino/ESP32-Firmware

### 8.1 Projektstruktur

```
arduino/
├── platformio.ini              # PlatformIO-Konfiguration
├── src/
│   ├── main.cpp               # Hauptprogramm
│   ├── hardware/               # Hardware-Abstraktion
│   │   ├── buttons.cpp
│   │   ├── buttons.h
│   │   ├── neopixel.cpp
│   │   ├── neopixel.h
│   │   ├── oled.cpp
│   │   ├── oled.h
│   │   ├── rfid.cpp
│   │   └── rfid.h
│   └── net/
│       ├── wifi_mqtt.cpp       # Netzwerk-Kommunikation
│       └── wifi_mqtt.h
├── include/
│   ├── config.h               # Globale Konfiguration
│   ├── secrets.h              # WiFi/MQTT-Zugangsdaten
│   ├── hardware/
│   │   ├── buttons.h
│   │   ├── neopixel.h
│   │   ├── oled.h
│   │   └── rfid.h
│   └── net/
│       └── wifi_mqtt.h
└── lib/
    └── Adafruit_SH1106/        # OLED-Display Treiber
```

### 8.2 Hauptkomponenten

#### 8.2.1 Button-Handler

**Funktion:** Erfassung der vier Antwort-Buttons

```cpp
namespace hw::buttons {
    // Pin-Definitionen
    #define PIN_BTN_YELLOW  D0
    #define PIN_BTN_RED     D1
    #define PIN_BTN_BLUE    D2
    #define PIN_BTN_GREEN   D3
    
    void begin() {
        pinMode(PIN_BTN_YELLOW, INPUT_PULLUP);
        pinMode(PIN_BTN_RED, INPUT_PULLUP);
        pinMode(PIN_BTN_BLUE, INPUT_PULLUP);
        pinMode(PIN_BTN_GREEN, INPUT_PULLUP);
    }
    
    bool isPressed(uint8_t pin) {
        // Debouncing und Zustandsprüfung
        return digitalRead(pin) == LOW;
    }
}
```

**Eingaben:**
- Button A (Gelb): Option A
- Button B (Rot): Option B  
- Button C (Blau): Option C
- Button D (Grün): Option D

**Ausgaben:**
- MQTT-Topic: `trivia/player/{player_id}/answer`

#### 8.2.2 NeoPixel LED-Controller

**Funktion:** Visuelle Statusanzeige

```cpp
namespace hw::neopixel {
    #define NEOPIXEL_PIN    D5
    #define NUM_LEDS        4
    
    void begin() {
        strip().begin();
        strip().show();
    }
    
    void flash(uint32_t color, uint8_t duration_ms) {
        // Blinken für Feedback
        for (int i = 0; i < NUM_LEDS; i++) {
            strip().setPixelColor(i, color);
        }
        strip().show();
        delay(duration_ms);
        strip().clear();
    }
    
    void setStatus(Status status) {
        switch(status) {
            case Status::IDLE:
                // Grün blinken
                break;
            case Status::WAITING:
                // Blau leuchten
                break;
            case Status::ANSWERED:
                // Gelb leuchten
                break;
            case Status::ERROR:
                // Rot blinken
                break;
        }
    }
}
```

**Farben:**
- Grün: Bereit/Idle
- Blau: Frage aktiv
- Gelb: Antwort eingereicht
- Rot: Fehler/Disconnect

#### 8.2.3 OLED-Display

**Funktion:** Anzeige von Spielerinformationen

```cpp
namespace hw::oled {
    #define OLED_WIDTH  128
    #define OLED_HEIGHT 64
    
    void begin() {
        display.begin(SH1106_SWITCHCAPVCC, 0x3C);
        display.display();
    }
    
    void showQuestion(const String& question, 
                      const String& options[4]) {
        display.clearDisplay();
        display.setTextSize(1);
        display.setCursor(0, 0);
        display.println("Frage:");
        display.println(question);
        display.println("");
        display.println("A: " + options[0]);
        display.println("B: " + options[1]);
        display.println("C: " + options[2]);
        display.println("D: " + options[3]);
        display.display();
    }
    
    void showPlayerInfo(const String& name, 
                        int points, 
                        bool isReady) {
        display.clearDisplay();
        display.setTextSize(2);
        display.setCursor(0, 0);
        display.println(name);
        display.setTextSize(1);
        display.println("Punkte: " + String(points));
        display.println("Status: " + String(isReady ? "Ready" : "Not Ready"));
        display.display();
    }
}
```

#### 8.2.4 RFID-Reader

**Funktion:** Kontaktlose Authentifizierung

```cpp
namespace hw::rfid {
    #define RC522_SS    D6
    #define RC522_IRQ   D7
    #define RC522_MOSI  D8
    #define RC522_MISO  D9
    #define RC522_CLK   D10
    
    MFRC522 rfidReader(RC522_SS, D4); // Chip Select, Reset
    
    void begin() {
        SPI.begin();
        rfidReader.PCD_Init();
        rfidReader.PCD_SetAntennaGain(rfidReader.RxGain_max);
    }
    
    bool readCard(String& cardId) {
        if (!rfidReader.PICC_IsNewCardPresent()) {
            return false;
        }
        
        if (!rfidReader.PICC_ReadCardSerial()) {
            return false;
        }
        
        cardId = "";
        for (byte i = 0; i < rfidReader.uid.size; i++) {
            cardId += String(rfidReader.uid.uidByte[i] < 0x10 ? "0" : "");
            cardId += String(rfidReader.uid.uidByte[i], HEX);
        }
        cardId.toUpperCase();
        
        rfidReader.PICC_HaltA();
        rfidReader.PCD_StopCrypto1();
        
        return true;
    }
}
```

**Kommunikation:**
- RFID-Scan → Validierung beim Backend
- Anmeldung auf Hardware-Controller

#### 8.2.5 WiFi & MQTT

**Funktion:** Netzwerk- und MQTT-Kommunikation

```cpp
namespace net::wifi_mqtt {
    WiFiClient wifiClient;
    PubSubClient mqttClient(wifiClient);
    
    void setupWiFi(const char* ssid, const char* password) {
        WiFi.mode(WIFI_STA);
        WiFi.begin(ssid, password);
        
        int attempts = 0;
        while (WiFi.status() != WL_CONNECTED && attempts < 20) {
            delay(500);
            attempts++;
        }
    }
    
    void setupMQTT(const char* broker, 
                   const char* clientId,
                   const char* username,
                   const char* password) {
        mqttClient.setServer(broker, 1883);
        mqttClient.setCallback(onMqttMessage);
        
        if (!mqttClient.connect(clientId, username, password)) {
            // Fehlerbehandlung
            return;
        }
        
        mqttClient.subscribe("trivia/game/question/#");
        mqttClient.subscribe("trivia/heartbeat/ping");
    }
    
    void publishAnswer(int playerId, char answer) {
        String topic = "trivia/player/" + String(playerId) + "/answer";
        JsonObject payload = createJsonPayload();
        payload["answer"] = answer;
        mqttClient.publish(topic.c_str(), payload);
    }
    
    void onMqttMessage(char* topic, byte* payload, unsigned int length) {
        // Nachrichtenverarbeitung
        JsonDocument doc;
        deserializeJson(doc, payload);
        
        // Event-Verarbeitung basiert auf Topic
    }
}
```

**Pins (Arduino R4 WiFi):**
```
D0-D13: Digital I/O
A0-A5:  Analog Input
SPI:    D8 (MOSI), D9 (MISO), D10 (CLK)
I2C:    SDA, SCL
```

### 8.3 Programm-Ablauf (State-Machine)

```
┌─────────────────┐
│   INITIALIZING  │
└────────┬────────┘
         │
         ▼
┌─────────────────┐
│  WiFi Connect   │
└────────┬────────┘
         │
         ▼
┌─────────────────┐
│  MQTT Connect   │
└────────┬────────┘
         │
         ▼
┌─────────────────────────────────────┐
│   WAITING_FOR_RFID_OR_AUTH          │
│   - RFID-Scan lesen                 │
│   - Mit Backend validieren          │
└────────┬────────────────────────────┘
         │
    ┌────┴────┐
    │          │
    │ Valid    │ Invalid
    ▼          ▼
┌────────┐  ┌────────┐
│ LOBBY  │  │ ERROR  │
│ Ready- │  │ Display│
│ Status │  │ & Retry│
└────┬───┘  └────────┘
     │
     ▼
┌────────────────┐
│ GAME_ACTIVE    │
│ - Frage zeigen │
│ - Buttons      │
│   überwachen   │
└────────┬───────┘
         │
         ▼
┌────────────────┐
│ GAME_ENDED     │
│ - Ergebnisse   │
│   anzeigen     │
└────────┬───────┘
         │
         ▼
    Zurück zu LOBBY
```

### 8.4 Build und Upload

**Verwendete Tools:** PlatformIO

```bash
# Projekt initialisieren
pio init -b uno_r4_wifi

# Abhängigkeiten installieren
pio lib install

# Kompilieren
pio run -e uno_r4_wifi

# Auf Board hochladen
pio run -t upload -e uno_r4_wifi

# Monitoring
pio device monitor -b 9600
```

---

## 9. Frontend-Architektur

### 9.1 HTML-Struktur

#### Lobby (`lobby.html`)
```html
<!DOCTYPE html>
<html>
<head>
    <title>Quiz Lobby</title>
    <link rel="stylesheet" href="style.css">
</head>
<body>
    <div class="container">
        <div class="lobby-panel">
            <h1>Lobby</h1>
            
            <!-- Spielerliste -->
            <div id="playerList" class="player-grid">
                <!-- Dynamisch gefüllt -->
            </div>
            
            <!-- Game-Modi Auswahl -->
            <div class="game-mode-selector">
                <label>Fragen-Anzahl:</label>
                <select id="questionCount">
                    <option value="5">5 Fragen</option>
                    <option value="10" selected>10 Fragen</option>
                    <option value="20">20 Fragen</option>
                </select>
            </div>
            
            <!-- Start-Button -->
            <button id="startBtn" class="btn-primary" disabled>
                Spiel Starten
            </button>
        </div>
    </div>
    <script src="app.js"></script>
</body>
</html>
```

#### Game UI (`game.html`)
```html
<!DOCTYPE html>
<html>
<head>
    <title>Quiz Game</title>
</head>
<body>
    <div class="game-container">
        <!-- Frage-Display -->
        <div class="question-panel">
            <h2 id="questionText"></h2>
            <div class="question-info">
                <span id="questionNumber">1/10</span>
                <div class="progress-bar">
                    <div id="progressFill" class="progress-fill"></div>
                </div>
                <span id="timeRemaining">30s</span>
            </div>
        </div>
        
        <!-- Antwort-Buttons -->
        <div class="answers-grid">
            <button class="answer-btn" data-answer="a">
                <span class="option-label">A</span>
                <span id="optionA" class="option-text"></span>
            </button>
            <button class="answer-btn" data-answer="b">
                <span class="option-label">B</span>
                <span id="optionB" class="option-text"></span>
            </button>
            <button class="answer-btn" data-answer="c">
                <span class="option-label">C</span>
                <span id="optionC" class="option-text"></span>
            </button>
            <button class="answer-btn" data-answer="d">
                <span class="option-label">D</span>
                <span id="optionD" class="option-text"></span>
            </button>
        </div>
        
        <!-- Spieler-Punkte -->
        <div class="scores-panel">
            <h3>Live Punkte</h3>
            <div id="scoresList" class="scores-list">
                <!-- Dynamisch gefüllt -->
            </div>
        </div>
    </div>
    <script src="game.js"></script>
</body>
</html>
```

#### Web-Controller (`controller.html`)
```html
<!DOCTYPE html>
<html>
<head>
    <title>Quiz Controller</title>
    <link rel="stylesheet" href="controller.css">
</head>
<body>
    <div class="controller-panel">
        <div class="player-info">
            <h2 id="playerName"></h2>
            <div id="playerStatus" class="status-indicator"></div>
        </div>
        
        <div class="answer-buttons">
            <button class="ctrl-btn" data-answer="a">A</button>
            <button class="ctrl-btn" data-answer="b">B</button>
            <button class="ctrl-btn" data-answer="c">C</button>
            <button class="ctrl-btn" data-answer="d">D</button>
        </div>
        
        <div class="controller-info">
            <span id="points">Punkte: 0</span>
            <span id="controllerId"></span>
        </div>
        
        <button id="readyToggle" class="btn-ready">
            Nicht Bereit
        </button>
    </div>
    <script src="controller.js"></script>
</body>
</html>
```

### 9.2 JavaScript-Architektur

#### Hauptmodul (`app.js`)

```javascript
class QuizApp {
    constructor() {
        this.apiBase = '/api';
        this.mqttClient = null;
        this.userId = null;
        this.playerId = null;
        this.currentSession = null;
        this.init();
    }
    
    async init() {
        await this.setupMQTT();
        await this.loadSession();
        this.attachEventListeners();
    }
    
    async setupMQTT() {
        this.mqttClient = new Paho.MQTT.Client(
            location.hostname, 
            9001, 
            "web_" + Math.random()
        );
        
        this.mqttClient.onConnectionLost = (response) => {
            this.onMQTTDisconnected(response);
        };
        
        this.mqttClient.onMessageArrived = (message) => {
            this.onMQTTMessageArrived(message);
        };
        
        this.mqttClient.connect({ onSuccess: () => {
            this.onMQTTConnected();
        }});
    }
    
    async loadSession() {
        try {
            const response = await fetch(`${this.apiBase}/lobby`);
            this.currentSession = await response.json();
            this.renderLobby();
        } catch (error) {
            console.error('Session loading failed:', error);
        }
    }
    
    renderLobby() {
        const playerList = document.getElementById('playerList');
        playerList.innerHTML = this.currentSession.players
            .map(player => `
                <div class="player-card ${player.status}">
                    <h3>${player.username}</h3>
                    <p>Status: ${player.status}</p>
                    <p>Ready: ${player.is_ready ? '✓' : '✗'}</p>
                    <p>Controller: ${player.controller_type}</p>
                </div>
            `).join('');
    }
    
    attachEventListeners() {
        document.getElementById('startBtn')
            .addEventListener('click', () => this.startGame());
    }
    
    async startGame() {
        const questionCount = document.getElementById('questionCount').value;
        const response = await fetch(`${this.apiBase}/game/start`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ question_count: questionCount })
        });
        
        if (response.ok) {
            window.location.href = '/game.html';
        }
    }
}

// Beim Laden starten
window.addEventListener('DOMContentLoaded', () => {
    window.app = new QuizApp();
});
```

#### Game-Controller (`game.js`)

```javascript
class GameController {
    constructor() {
        this.currentQuestion = null;
        this.selectedAnswer = null;
        this.timeRemaining = 30;
        this.init();
    }
    
    async init() {
        await this.loadQuestion();
        this.startTimer();
        this.attachButtonListeners();
    }
    
    async loadQuestion() {
        const response = await fetch('/api/game/current');
        this.currentQuestion = await response.json();
        this.renderQuestion();
    }
    
    renderQuestion() {
        document.getElementById('questionText').textContent = 
            this.currentQuestion.question_text;
        
        document.getElementById('optionA').textContent = 
            this.currentQuestion.options.a;
        document.getElementById('optionB').textContent = 
            this.currentQuestion.options.b;
        document.getElementById('optionC').textContent = 
            this.currentQuestion.options.c;
        document.getElementById('optionD').textContent = 
            this.currentQuestion.options.d;
    }
    
    startTimer() {
        this.timerInterval = setInterval(() => {
            this.timeRemaining--;
            
            document.getElementById('timeRemaining').textContent = 
                this.timeRemaining + 's';
            
            const progress = (this.timeRemaining / 30) * 100;
            document.getElementById('progressFill').style.width = 
                progress + '%';
            
            if (this.timeRemaining <= 0) {
                clearInterval(this.timerInterval);
                this.submitAnswer(null);
            }
        }, 1000);
    }
    
    attachButtonListeners() {
        document.querySelectorAll('.answer-btn').forEach(btn => {
            btn.addEventListener('click', (e) => {
                const answer = e.currentTarget.dataset.answer;
                this.submitAnswer(answer);
            });
        });
    }
    
    async submitAnswer(answer) {
        clearInterval(this.timerInterval);
        
        const response = await fetch('/api/game/answer', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ answer: answer })
        });
        
        if (response.ok) {
            await this.showResults();
        }
    }
    
    async showResults() {
        const response = await fetch('/api/game/results');
        const results = await response.json();
        
        // Ergebnisse anzeigen
        const nextQuestionIn = results.next_question_in;
        setTimeout(() => this.loadQuestion(), nextQuestionIn * 1000);
    }
}

window.addEventListener('DOMContentLoaded', () => {
    window.gameController = new GameController();
});
```

### 9.3 CSS-Styling

#### Responsive Design
```css
/* Mobile First Approach */
.game-container {
    max-width: 100%;
    padding: 10px;
}

.answers-grid {
    display: grid;
    grid-template-columns: 1fr 1fr;
    gap: 10px;
    margin: 20px 0;
}

/* Tablet */
@media (min-width: 768px) {
    .answers-grid {
        grid-template-columns: 1fr 1fr;
        gap: 15px;
    }
}

/* Desktop */
@media (min-width: 1024px) {
    .game-container {
        max-width: 1200px;
        margin: 0 auto;
    }
    
    .answers-grid {
        grid-template-columns: 1fr 1fr;
        gap: 20px;
    }
}
```

---

## 10. Installation und Inbetriebnahme

### 10.1 Systemvoraussetzungen

**Hardware:**
- Linux-basiertes Betriebssystem (Ubuntu 20.04+)
- Mindestens 4 GB RAM
- 2 CPU-Kerne
- 20 GB Festplatte für Docker-Images und Daten

**Software:**
- Docker Engine 20.10+
- Docker Compose 2.0+
- Git 2.0+
- (Optional) Node.js für lokale Frontend-Entwicklung

### 10.2 Installation

#### Schritt 1: Repository klonen
```bash
git clone <project-url>
cd group-40
```

#### Schritt 2: Umgebungsvariablen konfigurieren
```bash
cp .env.example .env
```

Bearbeiten Sie `.env`:
```bash
# MQTT-Konfiguration
MQTT_USERNAME=mqtt_user
MQTT_PASSWORD=mqtt_password_123

# Datenbank-Konfiguration
DB_USER=quiz_user
DB_PASSWORD=db_password_123
DB_ROOT_PASSWORD=root_password_123
DB_NAME=trivia_db
DB_PORT=3306

# Backend
JAVA_BACKEND_PORT=8080
JAVA_BACKEND_DEBUG_PORT=5005

# Frontend
NGINX_PORT=80
NGINX_SSL_PORT=443
CONTROLLER_PORT=8000
```

#### Schritt 3: Docker-Images bauen
```bash
docker compose build
```

#### Schritt 4: Container starten
```bash
docker compose up -d
```

#### Schritt 5: Datenbank-Initialisierung prüfen
```bash
docker compose logs mariadb
```

#### Schritt 6: Backend-Status prüfen
```bash
docker compose logs java-backend
```

### 10.3 Erste Nutzung

#### 1. Frontend öffnen
- Öffnen Sie http://localhost in einem Web-Browser
- Sie sollten die Lobby-Seite sehen

#### 2. Benutzer registrieren
```bash
curl -X POST http://localhost:8080/api/users/register \
  -H "Content-Type: application/json" \
  -d '{"username":"test_user","password":"password123"}'
```

#### 3. Anmelden
- Verwenden Sie die Registrierungsdaten auf der Web-Seite

#### 4. Hardware-Controller verbinden
- Arduino/ESP32 mit WiFi verbinden
- RFID-Tag scannen oder im Web Frontend Anmelden

#### 5. Spiel starten
- Im Lobby alle Spieler auf "Ready" setzen
- "Spiel Starten" Button klicken

### 10.4 Verifikation

```bash
# Alle Services laufen?
docker compose ps

# MQTT funktioniert?
docker compose exec mosquitto mosquitto_sub -u mqtt_user -P mqtt_password_123 -t "trivia/#" -v

# Datenbank funktioniert?
docker compose exec mariadb mysql -u quiz_user -p$(grep DB_PASSWORD .env | cut -d'=' -f2) trivia_db

# Backend reagiert?
curl http://localhost:8080/api/objects/categories
```

---

## 11. Betrieb und Wartung

### 11.1 Logging

#### Backend-Logs
```bash
# Live-Logs anschauen
docker compose logs -f java-backend

# Logs der letzten N Zeilen
docker compose logs --tail=100 java-backend
```

#### Container-Logs
```bash
docker compose logs -f [service-name]
```

#### Log-Locations
- **Backend:** `/var/log/java-backend.log` (im Container)
- **MQTT:** `/mosquitto/log/mosquitto.log`
- **MariaDB:** `/var/log/mysql/error.log`

### 11.2 Monitoring

#### System-Ressourcen
```bash
docker stats

# Container-Metriken
docker container stats java-backend
```

#### Datenbank-Status
```bash
docker compose exec mariadb mysql -e "SHOW PROCESSLIST;"
```

### 11.3 Backups

#### Datenbank-Backup
```bash
# Dump erstellen
docker compose exec mariadb mysqldump -u quiz_user -p trivia_db > backup_$(date +%Y%m%d_%H%M%S).sql

# Restore aus Backup
docker compose exec -T mariadb mysql -u quiz_user -p < backup_20260325_100000.sql
```

#### Volume-Backup
```bash
docker run --rm -v mariadb_data:/data -v $(pwd):/backup alpine tar czf /backup/mariadb_backup.tar.gz /data
```

### 11.4 Wartungs-Tasks

#### Regelmäßige Reinigung
```bash
# Alte Container entfernen
docker container prune

# Ungenutzte Images entfernen
docker image prune

# Ungenutzte Volumes entfernen
docker volume prune
```

#### Security Updates
```bash
# Images aktualisieren
docker compose pull
docker compose up -d
```

---

## 12. Dépannage

### 12.1 Häufige Probleme

#### Problem: "Connection refused" beim Verbindungsversuch

**Symptom:** Backend antwortet nicht auf port 8080

**Lösungen:**
1. Container läuft?
   ```bash
   docker compose ps java-backend
   ```
2. Port richtig gemappt?
   ```bash
   docker port java-backend
   ```
3. Firewall blockiert?
   ```bash
   sudo ufw allow 8080
   ```

#### Problem: MQTT-Verbindung fehlgeschlagen

**Symptom:** Hardware-Controller verbindet sich nicht mit MQTT

**Lösungen:**
1. Benutzername/Passwort prüfen
2. MQTT-Broker läuft?
   ```bash
   docker compose logs mosquitto
   ```
3. Netzwerk-Verbindung prüfen
   ```bash
   docker exec mosquitto ping -c 1 mariadb
   ```

#### Problem: Datenbank-Fehler

**Symptom:** "Can't connect to database" in Logs

**Lösungen:**
1. MariaDB Container läuft?
   ```bash
   docker compose logs mariadb
   ```
2. Credentials prüfen (`.env` Datei)
3. Connection-Limit erreicht?
   ```bash
   docker compose exec mariadb mysql -e "SHOW VARIABLES LIKE 'max_connections';"
   ```
4. Volume-Berechtigungen prüfen
   ```bash
   docker compose down
   docker volume ls
   docker volume inspect mariadb_data
   ```

#### Problem: "Error: Game not found"

**Symptom:** Spiel-Session startet nicht

**Lösungen:**
1. Lobby-Status prüfen
   ```bash
   curl http://localhost:8080/api/lobby
   ```
2. Alle Spieler "Ready"?
3. Fragen-Pool ausreichend?
   ```bash
   curl http://localhost:8080/api/objects/categories
   ```

#### Problem: Arduino/ESP32 verbindet sich nicht

**Symptom:** Hardware-Controller offline

**Lösungen:**
1. WiFi-Konfiguration prüfen (`secrets.h`)
2. SSID und Passwort korrekt?
3. Monitor-Output prüfen
   ```bash
   pio device monitor -b 9600
   ```
4. Antenne-Verbindung prüfen
5. DNS funktioniert?
   ```bash
   nslookup <mqtt-broker-address>
   ```

### 12.2 Debug-Modus

#### Backend-Debugging

```bash
# Debug-Port aktivieren (port 5005)
docker compose exec java-backend

# Breakpoints setzen in IDE
# Remote Debugger mit localhost:5005 verbinden
```

#### MQTT-Debugging

```bash
# Alle Nachrichten monitorieren
docker exec mosquitto mosquitto_sub -v -u mqtt_user -P mqtt_password_123 -t "trivia/#"

# Spezifisches Topic monitorieren
docker exec mosquitto mosquitto_sub -u mqtt_user -P mqtt_password_123 -t "trivia/game/#"
```

#### Frontend-Debugging

- Browser Developer Tools öffnen (F12)
- Console: JavaScript-Fehler
- Network: REST-Requests
- Storage: MQTT-Verbindungsstatus

### 12.3 Performance-Optimierung

#### Bei niedriger Spieler-Performance

1. **Frontend-Optimierung:**
   - Webpack-Bundling für JavaScript
   - CSS-Minifizierung
   - Image-Kompression

2. **Backend-Optimierungen:**
   - Database-Indizes prüfen
   - Connection-Pool vergrößern
   - Caching implementieren

3. **MQTT-Optimierungen:**
   - Message-Retention minimieren
   - QoS-Levels anpassen
   - Topic-Struktur optimieren

#### Database-Query-Optimierung

```bash
# Slow Query Log aktivieren
docker compose exec mariadb mysql -e "SET GLOBAL slow_query_log = 'ON';"

# Indexes analysieren
docker compose exec mariadb mysql -e "ANALYZE TABLE players;"
```

---

## 13. Technische Spezifikationen

### 13.1 Netzwerk-Spezifikationen

| Komponente | Protokoll | Port | Format |
|-----------|-----------|------|--------|
| Frontend | HTTP/HTTPS | 80/443 | HTML/JS/CSS |
| REST API | HTTP | 8080 | JSON |
| MQTT | MQTT | 1883 | JSON |
| MQTT WebSocket | WebSocket | 9001 | JSON |
| Database | MySQL/MariaDB | 3306 | SQL |

### 13.2 Speicher-Spezifikationen

| Komponente | Type | Größe | Verwendung |
|-----------|------|-------|-----------|
| Docker Image - Backend | Image | ~400 MB | JAR + JVM |
| Docker Image - MariaDB | Image | ~250 MB | DBMS |
| Docker Image - Mosquitto | Image | ~30 MB | MQTT-Broker |
| Database-Volumen | Volume | 1-10 GB | Dynamisch |
| MQTT-Persistenz | Volume | 100-500 MB | Retention |

### 13.3 Performance-Kennwerte

| Metrik | Zielwert | Grenzwert |
|--------|----------|-----------|
| API-Response | < 100ms | < 500ms |
| MQTT-Latenz | < 50ms | < 200ms |
| Datenbank-Query | < 50ms | < 500ms |
| Heartbeat-Timeout | 20s | 30s |
| Max Spieler pro Session | 99 | - |

### 13.4 Kompatibilität

#### Browser-Kompatibilität
- Chrome 90+
- Firefox 88+
- Safari 14+
- Edge 90+

#### Hardware-Kompatibilität
- Arduino Uno R4 WiFi
- Arduino MKR WiFi 1010
- Arduino Portenta H7
- ESP32-S3
- Weitere Arduino/Espressif WiFi-Boards mit entsprechender Unterstützung

#### Betriebssystem-Kompatibilität
- Linux (Ubuntu 20.04, Debian 11+)
- macOS 11.0+ (mit Docker Desktop)
- Windows 10/11 (mit Docker Desktop + WSL2)

### 13.5 Konformität und Standards

- **REST API:** OpenAPI 3.0 kompatibel
- **MQTT:** MQTT 5.0 Protokoll
- **JSON:** JSON Schema validiert
- **HTML:** HTML5 Standard
- **CSS:** CSS3 Standard
- **JavaScript:** ECMAScript 6+
- **Java:** JDK 21 LTS

---

## Anhänge

### Anhang A: Umgebungsvariablen-Reference

```
# MQTT
MQTT_USERNAME=mqtt_user              # MQTT-Benutzer
MQTT_PASSWORD=mqtt_password_123      # MQTT-Passwort

# MariaDB
DB_USER=quiz_user                     # DB-Benutzer
DB_PASSWORD=db_password_123           # DB-Passwort
DB_ROOT_PASSWORD=root_password_123    # DB-Root-Passwort
DB_NAME=trivia_db                     # DB-Name
DB_HOST=mariadb                       # DB-Host (Docker)
DB_PORT=3306                          # DB-Port

# Backend
JAVA_BACKEND_PORT=8080                # REST API Port
```

### Anhang B: Docker Compose Referenz

```bash
# Services starten
docker compose up -d

# Services stoppen
docker compose down

# Logs anzeigen
docker compose logs -f [service]

# Services neustarten
docker compose restart

# Image neu bauen
docker compose build --no-cache java-backend

# In Container gehen
docker compose exec [service] [command]

# Shell öffnen
docker compose exec [service] bash
```

### Anhang C: MariaDB CLI Referenz

```bash
# In MariaDB gehen
docker compose exec mariadb mysql -u quiz_user -p

# Datenbank-Status
SHOW DATABASES;

# Tabellen auflisten
USE trivia_db;
SHOW TABLES;

# Tabellen-Struktur
DESCRIBE players;

# Daten abfragen
SELECT * FROM users LIMIT 5;

# Benutzer erstellen
CREATE USER 'new_user'@'%' IDENTIFIED BY 'password';
GRANT ALL PRIVILEGES ON trivia_db.* TO 'new_user'@'%';

# Prozesse anzeigen
SHOW PROCESSLIST;

# Backup
mysqldump -u quiz_user -p trivia_db > backup.sql
```

### Anhang D: MQTT CLI Referenz

```bash
# Zu Mosquitto Container
docker compose exec mosquitto bash

# Topic abonnieren
mosquitto_sub -u mqtt_user -P mqtt_password_123 -t "trivia/#" -v

# Nachricht publishen
mosquitto_pub -u mqtt_user -P mqtt_password_123 \
  -t "trivia/test/message" \
  -m "Hello MQTT"

# Username prüfen
mqtt_user=$(grep MQTT_USERNAME .env | cut -d'=' -f2)

# Password prüfen
mqtt_pass=$(grep MQTT_PASSWORD .env | cut -d'=' -f2)
```

### Anhang E: Häufig verwendete Curl-Befehle

```bash
# Benutzer registrieren
curl -X POST http://localhost:8080/api/users/register \
  -H "Content-Type: application/json" \
  -d '{"username":"user1","password":"pass123"}'

# Lobby abrufen
curl http://localhost:8080/api/lobby

# Kategorie abrufen
curl http://localhost:8080/api/objects/categories

# Highscores abrufen
curl "http://localhost:8080/api/highscores?mode=10"

# Spiel starten
curl -X POST http://localhost:8080/api/game/start \
  -H "Content-Type: application/json" \
  -d '{"question_count":10}'

# Aktuelle Frage abrufen
curl http://localhost:8080/api/game/current
```

---

## Lizenz

Dieses Projekt ist Teil des Studium-Lehrprojekts der Technischen Hochschule Mittelhessen.

---

## Support und Kontakt

Für Fragen oder Probleme:
1. Prüfen Sie zuerst den [Dépannage](#dépannage) Abschnitt
2. Konsultieren Sie die Logs: `docker compose logs -f`
3. Kontaktieren Sie Ihren Betreuer/Dozent

---

**Letzte Aktualisierung:** März 2026  
**Version:** 1.0
