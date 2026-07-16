# 🎮 Game Matchmaking Engine

A scalable, real-time game matchmaking engine built with **Java 21** and **Spring Boot 3**. 

This system queues players, pairs them based on MMR (Matchmaking Rating), Ping, and Region, and notifies them in real-time when a match is found. It includes a **premium web UI** to easily interact with the engine.

---

## 🚀 Quick Start Guide

Follow these steps to run the application on your local machine.

### Prerequisites
- **Java 21** or higher
- **Maven** (`mvnw` is included in the project)
- **Podman** (or Docker) installed and running

### Step 1: Start the Infrastructure (Kafka & Redis)
The matchmaking engine relies on Kafka for message queuing and Redis for in-memory queue management and Pub/Sub.

1. Open your terminal in the project root directory.
2. Run the following command to start the containers in the background:
   ```bash
   podman-compose up -d
   ```
   *(If you are using Docker, you can run `docker-compose up -d` instead).*

3. Verify the containers (`matchmaker-kafka` and `matchmaker-redis`) are running:
   ```bash
   podman ps
   ```

### Step 2: Start the Spring Boot Application
Once the infrastructure is up, start the main Java application.

1. In the terminal, run:
   ```bash
   ./mvnw spring-boot:run
   ```
   *(On Windows, you can use `.\mvnw.cmd spring-boot:run`)*

2. Wait for the application to start. You should see `Started MatchmakingEngineApplication` in the logs.

### Step 3: Open the Matchmaking Web UI
The application includes a built-in web frontend to test the matchmaking flow!

1. Open your browser and navigate to:
   👉 **[http://localhost:8080](http://localhost:8080)**
2. Open a **second tab** or window to the same URL.
3. In **Tab 1**, enter a Player ID (e.g., `Player1`), set an MMR, select a Region and Game Mode, and click "Enter Matchmaking Queue".
4. In **Tab 2**, enter a different Player ID (e.g., `Player2`), set a similar MMR (within 100 points), select the **same Region and Game Mode**, and join the queue.
5. Watch the real-time match notification pop up in both tabs when the backend pairs you up!

---

## 🏗️ Architecture

```text
Client (REST)
     │
     ▼
┌─────────────────────┐
│   Player Service    │  POST /api/queue/join
│   (Spring MVC)      │
└────────┬────────────┘
         │  publish JSON
         ▼
┌─────────────────────┐
│       Kafka         │  topic: player-matchmaking-queue
│  (durable queue)    │
└────────┬────────────┘
         │  @KafkaListener
         ▼
┌─────────────────────┐
│ Matchmaking Kafka   │  stores player into Redis ZSet
│    Consumer         │  (queue:{mode}:{region})
└────────┬────────────┘
         │
         ▼
┌─────────────────────┐
│ Matchmaking Worker  │  @Scheduled every 3s
│  (CanMatch logic)   │  reads ZSet → forms pairs
└────────┬────────────┘
         │  publish to Redis Pub/Sub
         ▼
┌─────────────────────┐
│   Redis Pub/Sub     │  channel: matchmaking:events
│  (matchmaking:      │
│   events)           │
└────────┬────────────┘
         │  MessageListener
         ▼
┌─────────────────────┐
│ Match Event         │  pushes JSON to player's
│  Listener           │  WebSocket session
└────────┬────────────┘
         │  TextMessage
         ▼
┌─────────────────────┐
│  WebSocket Client   │  ws://localhost:8080/ws?player_id=X
└─────────────────────┘
```

---

## ⚙️ Matchmaking Logic

### Rules for a Match (`CanMatch`)
1. **Region** must match exactly (e.g., `asia` == `asia`).
2. **MMR Gap** must be ≤ `100 + (waitTimeSecs / 30) × 10`. 
   *(This expands the tolerance the longer a player waits in the queue).*
3. **Ping** must be ≤ 100 ms for both players.

### Redis Data Structures
| Key | Type | Purpose |
|---|---|---|
| `queue:{mode}:{region}` | ZSet | Waiting players, scored by `joinedAt` (Unix timestamp) |
| `{playerId}` | String | Player JSON for quick lookup |
| `match:{id}` | String | Full match JSON |
| `match_players:{id}` | Set | Player IDs involved in a specific match |

---

## 📂 Project Structure

```text
src/main/java/com/matchmaker/
├── MatchmakingEngineApplication.java   # Entry point
├── config/
│   ├── KafkaConfig.java               # Kafka Consumer/Producer settings
│   ├── RedisConfig.java               # RedisTemplate + Pub/Sub container
│   └── WebSocketConfig.java           # /ws endpoint registration
├── player/
│   ├── Player.java                    # Data model
│   ├── PlayerController.java          # POST /api/queue/join
│   └── PlayerService.java             # Kafka producer
├── matchmaking/
│   ├── Match.java                     # Data model
│   ├── MatchmakingKafkaConsumer.java  # Kafka → Redis ZSet bridge
│   ├── MatchmakingService.java        # Match validation & queue removal
│   └── MatchmakingWorker.java         # Polling worker that pairs players
├── notification/
│   ├── MatchEventListener.java        # Redis Pub/Sub → WebSocket notification
│   ├── WebSocketHandler.java          # WebSocket connection lifecycle
│   └── WebSocketSessionManager.java   # In-memory session registry
└── util/
    └── JsonUtil.java                  # Jackson wrapper
```

---

## 🔧 Configuration

All tunables live in `application.yml` or can be overridden via environment variables.

| Property | Default | Description |
|---|---|---|
| `KAFKA_BOOTSTRAP_SERVERS` | `localhost:9092` | Kafka broker address |
| `REDIS_HOST` | `localhost` | Redis host |
| `REDIS_PORT` | `6379` | Redis port |
| `matchmaking.regions` | `asia,europe,na,sa` | Supported regions |
| `matchmaking.modes` | `solo` | Supported game modes |
| `matchmaking.mmr-base-gap` | `100` | Base MMR tolerance |
| `matchmaking.mmr-gap-per-30s` | `10` | Extra MMR allowed per 30s wait |
| `matchmaking.ping-limit` | `100` | Max ping (ms) allowed |
| `matchmaking.worker-interval-ms` | `3000` | Matchmaking worker poll interval (ms) |
