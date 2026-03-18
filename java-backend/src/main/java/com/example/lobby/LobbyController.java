package com.example.lobby;

import java.time.LocalDateTime;

import com.example.http.HttpController;
import com.example.player.PlayerState;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;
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

        // Create or update player state and mark as connected
        PlayerState playerState = new PlayerState(username, controllerId);
        playerState.setConnected(true);
        lobby.addPlayer(playerState);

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
}
