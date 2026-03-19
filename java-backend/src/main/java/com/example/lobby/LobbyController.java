package com.example.lobby;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import com.example.database.DatabaseClient;
import com.example.http.HttpController;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;
import io.vertx.jdbcclient.JDBCPool;
import io.vertx.sqlclient.Row;
import io.vertx.sqlclient.Tuple;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class LobbyController implements HttpController {
    private static final Logger logger = LoggerFactory.getLogger(LobbyController.class);
    private final Lobby lobby;

    public LobbyController(Lobby lobby) {
        this.lobby = lobby;
    }

    @Override
    public void registerRoutes(Router router) {
        router.get("/api/lobby").handler(this::handleGetLobby);
        router.post("/api/lobby/join").handler(this::handleJoinLobby);
        router.post("/api/lobby/ready").handler(this::handleSetReady);
        router.post("/api/lobby/leave").handler(this::handleLeaveLobby);
        router.post("/api/lobby/pre-question-ping").handler(this::handlePreQuestionPing);




    }

    // API handler to get current lobby state
    private void handleGetLobby(RoutingContext ctx) {
        ctx.response()
            .putHeader("content-type", "application/json")
            .end(new JsonObject().put("players", lobby.getLobbySnapshot()).encode());
    }

    // API handler for a player joining the lobby
    private void handleJoinLobby(RoutingContext ctx) {

        // Parse and validate input
        JsonObject body = ctx.body().asJsonObject();
        if (body == null) {
            ctx.response().setStatusCode(400).end("JSON body required");
            return;
        }

        String username = body.getString("username");
        String controllerId = body.getString("controllerId");
        if (controllerId == null || controllerId.isBlank()) {
            controllerId = body.getString("controller_id");
        }

        if (username == null || controllerId == null || username.isBlank() || controllerId.isBlank()) {
            ctx.response().setStatusCode(400).end("Username and controllerId required");
            return;
        }

        username = username.trim(); // sanitize input
        controllerId = controllerId.trim();

        // Check if user is already in lobby with a different controllerId
        String currentControllerId = lobby.getPlayerControllerId(username);
        if (lobby.isPlayerConnected(username)
                && currentControllerId != null
                && !currentControllerId.equals(controllerId)) {
            ctx.response().setStatusCode(409).end("User already active in lobby");
            return;
        }

        // Add or update player in lobby

        // If it's a new player and lobby is full, reject the request
        boolean isNewPlayer = currentControllerId == null;
        if (isNewPlayer && lobby.getLobbySnapshot().size() >= lobby.getMaxPlayers()) {
            ctx.response().setStatusCode(409).end("Lobby is full");
            return;
        }

        // Create or update player in lobby and mark as connected
        boolean added = lobby.addPlayer(username, controllerId);
        if (!added) {
            ctx.response().setStatusCode(409).end("Lobby is full");
            return;
        }

        logger.info("Player '{}' joined lobby with controller '{}'", username, controllerId);

        // Respond with the player's lobby state
        JsonObject response = new JsonObject()
                .put("ok", true)
                .put("username", username)
                .put("controllerId", controllerId)
            .put("controller_id", controllerId)
                .put("connected", true)
                .put("joinedAt", LocalDateTime.now().toString());

        ctx.response()
            .putHeader("content-type", "application/json")
            .setStatusCode(isNewPlayer ? 201 : 200)
            .end(response.encode());

    }

    // API handler for a player setting their ready status
    private void handleSetReady(RoutingContext ctx) {
        JsonObject body = ctx.body().asJsonObject();
        if (body == null) {
            ctx.response().setStatusCode(400).end("JSON body required");
            return;
        }

        String username = body.getString("username");
        boolean ready = body.getBoolean("ready", false);

        if (username == null || username.isBlank()) {
            ctx.response().setStatusCode(400).end("Username required");
            return;
        }

        username = username.trim();

        boolean success = lobby.setPlayerReady(username, ready);
        if (!success) {
            ctx.response().setStatusCode(404).end("Player not found");
        } else {
            ctx.response().setStatusCode(200).end("Player ready status updated");
        }
    }

    // API handler for a player leaving the lobby (being marked as disconnected)
    private void handleLeaveLobby(RoutingContext ctx) {
        JsonObject body = ctx.body().asJsonObject();
        if (body == null) {
            ctx.response().setStatusCode(400).end("JSON body required");
            return;
        }

        String username = body.getString("username");

        if (username == null || username.isBlank()) {
            ctx.response().setStatusCode(400).end("Username required");
            return;
        }

        username = username.trim();

        boolean success = lobby.markPlayerDisconnected(username);
        if (!success) {
            ctx.response().setStatusCode(404).end("Player not found");
        } else {
            ctx.response().setStatusCode(200).end("Player disconnected");
        }
    }

    // API handler for pre-question ping to keep players active in lobby
    private void handlePreQuestionPing(RoutingContext ctx) {
        List<String> controllerIds = new ArrayList<>(lobby.getConnectedControllerIds());
        if (controllerIds.isEmpty()) {
            ctx.response()
                    .putHeader("content-type", "application/json")
                    .setStatusCode(200)
                    .end(new JsonObject()
                            .put("pingedControllers", 0)
                            .put("disconnectedControllers", 0)
                            .put("message", "No active controllers in lobby")
                            .encode());
            return;
        }

        JDBCPool db = DatabaseClient.getInstance();
        if (db == null) {
            ctx.response().setStatusCode(500).end("DB not initialized");
            return;
        }

        Vertx runtimeVertx = Vertx.currentContext() != null ? Vertx.currentContext().owner() : null;
        if (runtimeVertx == null) {
            ctx.response().setStatusCode(500).end("Vertx runtime unavailable");
            return;
        }

        LocalDateTime pingSentAt = LocalDateTime.now();
        JsonObject pingPayload = new JsonObject()
                .put("type", "pre-question-ping")
                .put("timeoutMs", 3000)
                .put("controllerIds", controllerIds);

        runtimeVertx.eventBus().publish("lobby.pre-question-ping", pingPayload);

        runtimeVertx.setTimer(3000, timerId -> {
            String placeholders = controllerIds.stream().map(id -> "?").collect(Collectors.joining(","));
            String sql = "SELECT controller_id FROM controllers WHERE controller_id IN (" + placeholders + ") "
                    + "AND (last_seen_at IS NULL OR last_seen_at < ?)";

            Tuple params = Tuple.tuple();
            controllerIds.forEach(params::addString);
            params.addLocalDateTime(pingSentAt);

            db.preparedQuery(sql).execute(params, ar -> {
                if (ar.failed()) {
                    logger.error("DB error during pre-question ping evaluation: {}", ar.cause().getMessage());
                    ctx.response().setStatusCode(500).end("DB error");
                    return;
                }

                List<String> toDisconnect = new ArrayList<>();
                for (Row row : ar.result()) {
                    String id = row.getString("controller_id");
                    if (id != null) {
                        toDisconnect.add(id);
                    }
                }

                int disconnectedUsers = lobby.markDisconnectedControllers(toDisconnect);

                JsonObject result = new JsonObject()
                        .put("pingedControllers", controllerIds.size())
                        .put("disconnectedControllers", toDisconnect.size())
                        .put("disconnectedUsers", disconnectedUsers)
                        .put("disconnectedControllerIds", toDisconnect)
                        .put("timeoutMs", 3000);

                ctx.response()
                        .putHeader("content-type", "application/json")
                        .setStatusCode(200)
                        .end(result.encode());
            });
        });
    }
}
