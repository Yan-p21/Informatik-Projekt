package com.example.player;
import java.util.UUID;

import io.vertx.core.Future;
import io.vertx.core.Promise;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.RoutingContext;
import io.vertx.sqlclient.Pool;
import io.vertx.sqlclient.Row;
import io.vertx.sqlclient.Tuple;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
public class PlayerRepository {
    private final Pool db;
    private static final Logger logger = LoggerFactory.getLogger(PlayerRepository.class);

    public PlayerRepository(Pool db) {
        this.db = db;
    }
   //controller id zufällige erstellen, in DB speichern mit Status FREE oder ASSIGNED (je nachdem ob user_id übergeben wurde) und zurückgeben
    public void registerController(RoutingContext ctx) {
        JsonObject body = ctx.body().asJsonObject();
        if (body == null) {
            ctx.response().setStatusCode(400).end("JSON body required");
            return;
        }

        String controllerType = body.getString("controllerType", "WEB");
        Long userId = body.getLong("user_id");

        if (!"WEB".equals(controllerType) && !"HARDWARE".equals(controllerType)) {
            ctx.response().setStatusCode(400).end("controllerType must be WEB or HARDWARE");
            return;
        }

        String controllerId = UUID.randomUUID().toString();
        String status = userId == null ? "FREE" : "ASSIGNED";

        String sql = """
            INSERT INTO controllers (controller_id, controller_type, status, assigned_user_id, last_seen_at)
            VALUES (?, ?, ?, ?, NOW())
            """;

        db.preparedQuery(sql)
            .execute(Tuple.of(controllerId, controllerType, status, userId), ar -> {
                if (ar.failed()) {
                    logger.error("Failed to register controller: {}", ar.cause().getMessage());
                    ctx.response().setStatusCode(500).end("Failed to register controller");
                    return;
                }

                JsonObject response = new JsonObject()
                        .put("controller_id", controllerId)
                        .put("controller_type", controllerType)
                        .put("status", status)
                        .put("user_id", userId);

                ctx.response()
                   .putHeader("Content-Type", "application/json")
                   .setStatusCode(201)
                   .end(response.encode());
            });
    }

}