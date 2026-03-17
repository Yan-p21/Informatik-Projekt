package com.example.lobby;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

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
    private final Vertx vertx;

    public LobbyController(Vertx vertx, Lobby lobby, JDBCPool db) {
        this.lobby = lobby;
        this.db = db;
        this.vertx = vertx;
    }

    @Override
    public void registerRoutes(Router router) {
        router.get("/api/lobby").handler(this::handleGetLobby);
    }

    private void handleGetLobby(RoutingContext ctx) {
        ctx.response()
            .putHeader("content-type", "application/json")
            .end(new JsonObject().put("players", lobby.getLobbySnapshot()).encode());
    }
}
