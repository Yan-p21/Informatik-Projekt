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
 // RFID-Login: Prüfen ob RFID-UID einem User zugeordnet ist, wenn ja Controller erstellen und zuweisen, wenn nein Fehler zurückgeben
    public void rfidLogin(RoutingContext ctx) {
        JsonObject body = ctx.body().asJsonObject();
        if (body == null || body.getString("rfid_uid") == null || body.getString("rfid_uid").isBlank()) {
            ctx.response().setStatusCode(400).end("rfid_uid required");
            return;
        }

        String rfidUid = body.getString("rfid_uid");

        String sqlUser = "SELECT id, username FROM users WHERE rfid_uid = ?";
        db.preparedQuery(sqlUser).execute(Tuple.of(rfidUid), userAr -> {
            if (userAr.failed()) {
                logger.error("DB error during RFID lookup: {}", userAr.cause().getMessage());
                ctx.response().setStatusCode(500).end("DB error");
                return;
            }

            Row userRow = userAr.result().iterator().hasNext() ? userAr.result().iterator().next() : null;
            if (userRow == null) {
                ctx.response().setStatusCode(404).end("RFID card not recognized");
                return;
            }

            Long userId = userRow.getLong("id");
            String username = userRow.getString("username");

           // Check for existing assigned controller

            String sqlExisting = """
                SELECT controller_id, status
                FROM controllers
                WHERE assigned_user_id = ? AND controller_type = 'HARDWARE'
                LIMIT 1
                """;

            db.preparedQuery(sqlExisting).execute(Tuple.of(userId), existingAr -> {
                if (existingAr.failed()) {
                    logger.error("DB error during controller lookup: {}", existingAr.cause().getMessage());
                    ctx.response().setStatusCode(500).end("DB error");
                    return;
                }

                Row existing = existingAr.result().iterator().hasNext() ? existingAr.result().iterator().next() : null;
                if (existing != null) {
                    JsonObject response = new JsonObject()
                            .put("controller_id", existing.getString("controller_id"))
                            .put("user_id", userId)
                            .put("username", username)
                            .put("status", existing.getString("status"));

                    ctx.response()
                       .setStatusCode(200)
                       .putHeader("Content-Type", "application/json")
                       .end(response.encode());
                    return;
                }
                // No existing controller, create new one

                String controllerId = UUID.randomUUID().toString();
                String sqlCreate = """
                    INSERT INTO controllers (controller_id, controller_type, status, assigned_user_id, last_seen_at)
                    VALUES (?, 'HARDWARE', 'ASSIGNED', ?, NOW())
                    """;

                db.preparedQuery(sqlCreate).execute(Tuple.of(controllerId, userId), createAr -> {
                    if (createAr.failed()) {
                        logger.error("Failed to create hardware controller: {}", createAr.cause().getMessage());
                        ctx.response().setStatusCode(500).end("Failed to register controller");
                        return;
                    }

                    JsonObject response = new JsonObject()
                            .put("controller_id", controllerId)
                            .put("user_id", userId)
                            .put("username", username)
                            .put("status", "ASSIGNED");

                    ctx.response()
                       .setStatusCode(201)
                       .putHeader("Content-Type", "application/json")
                       .end(response.encode());
                });
            });
        });
    }

     public void updateHeartbeat(RoutingContext ctx) {
        JsonObject body = ctx.body().asJsonObject();
        if (body == null) {
            ctx.response().setStatusCode(400).end("JSON body required");
            return;
        }

        String controllerId = body.getString("controller_id");
        if (controllerId == null || controllerId.isBlank()) {
            ctx.response().setStatusCode(400).end("controller_id required");
            return;
        }

        // UPSERT: Controller anlegen falls nicht vorhanden, sonst aktualisieren
        String sql = """
            INSERT INTO controllers (controller_id, controller_type, status, last_seen_at)
            VALUES (?, 'WEB', 'FREE', NOW())
            ON DUPLICATE KEY UPDATE
                last_seen_at = NOW(),
                status = CASE
                    WHEN assigned_user_id IS NULL THEN 'FREE'
                    ELSE 'ASSIGNED'
                END
            """;
        db.preparedQuery(sql).execute(Tuple.of(controllerId), ar -> {
            if (ar.failed()) {
                logger.error("DB error while updating heartbeat: {}", ar.cause().getMessage());
                ctx.response().setStatusCode(500).end("DB error");
                return;
            }

            ctx.response().setStatusCode(200).end("Heartbeat updated");
        });
    }


}