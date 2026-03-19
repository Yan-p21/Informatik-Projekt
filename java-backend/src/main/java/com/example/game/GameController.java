package com.example.game;

import com.example.http.HttpController;
import com.example.lobby.Lobby;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
public class GameController implements HttpController {

    private static final Logger logger = LoggerFactory.getLogger(GameController.class);

    private final GameService gameService;
    private final Lobby lobby;

    public GameController(GameService gameService, Lobby lobby) {
        this.gameService = gameService;
        this.lobby = lobby;
    }
    @Override
    public void registerRoutes(Router router) {
        router.get("/api/game/options").handler(this::handleGetOptions);
    }
    private void handleGetOptions(RoutingContext ctx) {
        gameService.getGameOptions(
                options -> ctx.response()
                        .setStatusCode(200)
                        .putHeader("content-type", "application/json")
                        .end(options.encode()),
                err -> ctx.response()
                        .setStatusCode(500)
                        .putHeader("content-type", "application/json")
                        .end(new JsonObject().put("error", err.getMessage()).encode())
        );
    }
}