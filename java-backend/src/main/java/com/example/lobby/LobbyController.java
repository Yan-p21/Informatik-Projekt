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
    private final JDBCPool db;

    public LobbyController(Lobby lobby) {
        this.lobby = lobby;
        this.db = DatabaseClient.getInstance();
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

        String usernameRaw = body.getString("username");
        String controllerIdRaw = body.getString("controllerId");
        if (controllerIdRaw == null || controllerIdRaw.isBlank()) {
            controllerIdRaw = body.getString("controller_id");
        }

        // Basic validation
        if (usernameRaw == null || controllerIdRaw == null || usernameRaw.isBlank() || controllerIdRaw.isBlank()) {
            ctx.response().setStatusCode(400).end("Username and controllerId required");
            return;
        }

        // Effective final versions for lambda capture
        final String username = usernameRaw.trim();
        final String controllerId = controllerIdRaw.trim();

        // Check if user is already in lobby with a different controllerId
        String currentControllerId = lobby.getPlayerControllerId(username);
        if (lobby.isPlayerConnected(username)
                && currentControllerId != null
                && !currentControllerId.equals(controllerId)) {
            ctx.response().setStatusCode(409).end("User already active in lobby");
            return;
        }

        // Validate DB state: user exists, controller exists/available, and handle binding
        if (db == null) {
            logger.error("Database not initialized");
            ctx.response().setStatusCode(500).end("DB not initialized");
            return;
        }

        //
        String sql = """
            SELECT u.id AS user_id, c.controller_id, c.assigned_user_id, c.status
            FROM users u
            LEFT JOIN controllers c ON c.controller_id = ?
            WHERE u.username = ?
            LIMIT 1
            """;

        db.preparedQuery(sql).execute(Tuple.of(controllerId, username), ar -> {
            if (ar.failed()) {
                logger.error("DB error during join validation: {}", ar.cause().getMessage());
                ctx.response().setStatusCode(500).end("DB error");
                return;
            }

            Row row = ar.result().iterator().hasNext() ? ar.result().iterator().next() : null;
            if (row == null) {
                ctx.response().setStatusCode(404).end("User not found");
                return;
            }

            Long userId = row.getLong("user_id");
            String foundControllerId = row.getString("controller_id");
            Long assignedUserId = row.getLong("assigned_user_id");
            String controllerStatus = row.getString("status");

            // Controller not found
            if (foundControllerId == null) {
                ctx.response().setStatusCode(404).end("Controller not found");
                return;
            }

            // Controller offline
            if ("OFFLINE".equals(controllerStatus)) {
                ctx.response().setStatusCode(409).end("Controller offline");
                return;
            }

            // Controller assigned to another user, or auto-bind if free
            if (assignedUserId != null && !assignedUserId.equals(userId)) {
                ctx.response().setStatusCode(409).end("Controller is assigned to another user");
                return;
            }

            if (assignedUserId == null) {
                // Try to auto-bind controller to this user
                String bindSql = """
                    UPDATE controllers
                    SET assigned_user_id = ?, status = 'ASSIGNED'
                    WHERE controller_id = ?
                      AND assigned_user_id IS NULL
                      AND status <> 'OFFLINE'
                    """;

                db.preparedQuery(bindSql).execute(Tuple.of(userId, controllerId), bindAr -> {
                    if (bindAr.failed()) {
                        logger.error("DB error during auto-bind: {}", bindAr.cause().getMessage());
                        ctx.response().setStatusCode(500).end("DB error");
                        return;
                    }

                    if (bindAr.result().rowCount() == 0) {
                        ctx.response().setStatusCode(409).end("Controller not available for binding");
                        return;
                    }

                    addPlayerToLobby(ctx, username, controllerId);
                });
                return;
            }

            // Controller is already assigned to this user, proceed to join
            addPlayerToLobby(ctx, username, controllerId);
        });
    }

    private void addPlayerToLobby(RoutingContext ctx, String username, String controllerId) {
        boolean isNewPlayer = !lobby.isPlayerConnected(username);

        boolean added = lobby.addPlayer(username, controllerId);
        if (!added) {
            ctx.response().setStatusCode(409).end("Lobby is full");
            return;
        }

        logger.info("Player '{}' joined lobby with controller '{}'", username, controllerId);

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
