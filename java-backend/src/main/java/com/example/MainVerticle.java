package com.example;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.example.database.DatabaseClient;
import com.example.game.GameStateManager;
import com.example.http.HttpController;
import com.example.http.HttpServerVerticle;
import com.example.mqtt.MqttVerticle;
import com.example.object.ObjectController;
import com.example.user.UserController;
import com.example.player.PlayerController;
import com.example.player.PlayerRepository;
import com.example.player.PlayerService;
import com.example.lobby.Lobby;
import com.example.lobby.LobbyController;
import com.example.game.GameController;
import com.example.game.GameService;
import com.example.highscore.HighscoreController;
import com.example.highscore.HighscoreRepository;
import com.example.highscore.HighscoreService;

import io.vertx.core.AbstractVerticle;
import io.vertx.core.Promise;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;
import io.vertx.jdbcclient.JDBCPool;

public class MainVerticle extends AbstractVerticle {

    private static final Logger logger = LoggerFactory.getLogger(MainVerticle.class);

    @Override
    public void start(Promise<Void> startPromise) {
        setupJDBCPool();

        GameStateManager.getInstance(vertx);

        MqttVerticle mqtt = new MqttVerticle();
        HttpServerVerticle http = new HttpServerVerticle();

        vertx.deployVerticle(mqtt);
        vertx.deployVerticle(http);

        setupHttpVerticle(http);

        // Periodic heartbeat checker: every 10 seconds, mark controllers offline if 2 heartbeats missed (20s)
        vertx.setPeriodic(10_000, id -> {
            JDBCPool pool = DatabaseClient.getInstance();
            if (pool != null) {
                PlayerService playerService = new PlayerService(vertx, new PlayerRepository(pool));
                playerService.checkOfflineControllers();
            }
        });

        logger.info("🚀 Alle Verticles und GameStateManager gestartet.");

        startPromise.complete();

    }

    private void setupJDBCPool() {
        JsonObject config = new JsonObject()
                .put("DB_HOST", System.getenv("DB_HOST") != null ? System.getenv("DB_HOST") : "mariadb")
                .put("DB_PORT", System.getenv("DB_PORT") != null ? Integer.parseInt(System.getenv("DB_PORT")) : 3306)
                .put("DB_NAME", System.getenv("DB_NAME") != null ? System.getenv("DB_NAME") : "game")
                .put("DB_USER", System.getenv("DB_USER") != null ? System.getenv("DB_USER") : "user")
                .put("DB_PASSWORD", System.getenv("DB_PASSWORD") != null ? System.getenv("DB_PASSWORD") : "userpassword");

        DatabaseClient.initialize(vertx, config);
    }

    private void setupHttpVerticle(HttpServerVerticle httpVerticle) {
         JDBCPool pool = DatabaseClient.getInstance();

         // Klassen erstellen
        PlayerRepository playerRepository = new PlayerRepository(pool);
        PlayerService playerService = new PlayerService(vertx, playerRepository);
        Lobby lobby = new Lobby(vertx, vertx.eventBus());
        GameService gameService = new GameService(vertx, pool);
        HighscoreRepository highscoreRepository = new HighscoreRepository(pool);
        HighscoreService highscoreService = new HighscoreService(highscoreRepository);

        vertx.eventBus().consumer("game.mqtt.answer", msg -> {
            Object body = msg.body();
            if (!(body instanceof JsonObject payload)) {
                logger.warn("game.mqtt.answer payload is not a JsonObject");
                return;
            }

            String username = payload.getString("username");
            String answer = payload.getString("answer");

            gameService.submitAnswer(username, answer,
                    ok -> logger.debug("MQTT answer processed for user={}", username),
                    err -> logger.warn("MQTT answer rejected for user={}: {}", username, err.getMessage()));
        });

        vertx.eventBus().consumer("game.pre-question-ping-response", msg -> {
            Object body = msg.body();
            if (!(body instanceof JsonObject payload)) {
                logger.warn("game.pre-question-ping-response payload is not a JsonObject");
                return;
            }

            String username = payload.getString("username");
            gameService.recordPreQuestionPingResponse(username);
        });

        vertx.eventBus().consumer("controller.mqtt.register", msg -> {
            Object body = msg.body();
            if (!(body instanceof JsonObject payload)) {
                logger.warn("controller.mqtt.register payload is not a JsonObject");
                return;
            }

            String controllerId = payload.getString("controllerId");
            String controllerType = payload.getString("controllerType", "HARDWARE");
            playerService.registerControllerFromMqtt(controllerId, controllerType);
        });

        vertx.eventBus().consumer("controller.mqtt.pong", msg -> {
            Object body = msg.body();
            if (!(body instanceof JsonObject payload)) {
                logger.warn("controller.mqtt.pong payload is not a JsonObject");
                return;
            }

            String controllerId = payload.getString("controllerId");
            String username = payload.getString("username");

            playerService.updateHeartbeatByControllerId(controllerId);
            if (username != null && !username.isBlank()) {
                gameService.recordPreQuestionPingResponse(username);
            }
        });

        vertx.eventBus().consumer("lobby.mqtt.ready", msg -> {
            Object body = msg.body();
            if (!(body instanceof JsonObject payload)) {
                logger.warn("lobby.mqtt.ready payload is not a JsonObject");
                return;
            }

            String username = payload.getString("username");
            if (username != null) {
                username = username.trim();
            }
            String controllerId = payload.getString("controllerId");
            boolean ready = payload.getBoolean("ready", false);
            boolean success = lobby.setPlayerReady(username, ready);

            // Fallback: Falls Username nicht exakt im Lobby-Map-Key vorhanden ist,
            // versuche über controllerId den verbundenen Spieler aufzulösen.
            if (!success && controllerId != null && !controllerId.isBlank()) {
                String resolvedUsername = lobby.getConnectedUsernameByControllerId(controllerId);
                if (resolvedUsername != null && !resolvedUsername.isBlank()) {
                    success = lobby.setPlayerReady(resolvedUsername, ready);
                }
            }

            if (!success) {
                logger.warn(
                        "MQTT ready ignored: player='{}', controllerId='{}' not found in lobby",
                        username,
                        controllerId
                );
            }
        });




        final List<HttpController> controllers = List.of(
                new ObjectController(vertx),

                // controller für Benutzer-Management (Registrierung, Login, Rfid, etc.)
                new UserController(vertx),
                new PlayerController(vertx, playerService),
                new LobbyController(lobby),
                new GameController(gameService, lobby),
                new HighscoreController(highscoreService)

        );

        controllers.forEach(it -> it.registerRoutes(httpVerticle.router));
    }

    public static void main(String[] args) {
        Vertx vertx = Vertx.vertx();
        vertx.deployVerticle(new MainVerticle(), res -> {
            if (res.succeeded()) {
                logger.info("Verticle deployment succeeded");
            } else {
                logger.error("Verticle deployment failed: {}", res.cause().getMessage());
            }
        });
    }
}
