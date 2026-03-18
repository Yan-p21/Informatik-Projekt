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
    
    public void bindController(RoutingContext ctx) {
    JsonObject body = ctx.body().asJsonObject();
    
    Long userId = body.getLong("user_id");
    String controllerId = body.getString("controller_id");

    if (userId == null || controllerId == null) {
        ctx.response().setStatusCode(400).end("user_id and controller_id required");
        return;
    }

    bindUserToController(userId, controllerId, ctx);
    }

    private void bindUserToController(Long userId, String controllerId, RoutingContext ctx) {
    // 1) Controller prüfen
    db.preparedQuery("""
        SELECT status, assigned_user_id 
        FROM controllers 
        WHERE controller_id = ?
    """).execute(Tuple.of(controllerId), ar1 -> {
        if (ar1.failed() || !ar1.result().iterator().hasNext()) {
            ctx.response().setStatusCode(404).end("Controller not found");
            return;
        }

        Row ctrl = ar1.result().iterator().next();
        String status = ctrl.getString("status");
        Long assignedUser = ctrl.getLong("assigned_user_id");

        if ("OFFLINE".equals(status)) {
            ctx.response().setStatusCode(409).end("Controller offline");
            return;
        }

        if (assignedUser != null && !assignedUser.equals(userId)) {
            ctx.response().setStatusCode(409).end("Controller already in use");
            return;
        }
         // 2) Mehrfach-Login prüfen
        db.preparedQuery("""
            SELECT COUNT(*) AS cnt 
            FROM controllers 
            WHERE assigned_user_id = ? 
              AND controller_id <> ? 
              AND status <> 'OFFLINE'
        """).execute(Tuple.of(userId, controllerId), ar2 -> {
            if (ar2.failed()) {
                ctx.response().setStatusCode(500).end("DB error");
                return;
            }

            long count = ar2.result().iterator().next().getLong("cnt");
            if (count > 0) {
                ctx.response().setStatusCode(409).end("User already active on another controller");
                return;
            }

            // 3) Binden
            db.preparedQuery("""
                UPDATE controllers 
                SET assigned_user_id = ?, status = 'ASSIGNED', last_seen_at = NOW()
                WHERE controller_id = ?
            """).execute(Tuple.of(userId, controllerId), ar3 -> {
                if (ar3.failed()) {
                    ctx.response().setStatusCode(500).end("DB error");
                    return;
                }

                ctx.response()
                    .putHeader("Content-Type", "application/json")
                    .setStatusCode(200)
                    .end(new JsonObject()
                     .put("ok", true)
                     .put("user_id", userId)
                     .put("controller_id", controllerId)
                     .encode());
            });
        });
    });
    }
    // Alle Controller zurückgeben, außer OFFLINE, sortiert nach last_seen_at
    public void getControllers(RoutingContext ctx) {
        String sql = """
            SELECT controller_id, controller_type, status, assigned_user_id
            FROM controllers
            WHERE status != 'OFFLINE'
            ORDER BY last_seen_at DESC
            """;

        db.preparedQuery(sql).execute(ar -> {
            if (ar.failed()) {
                logger.error("DB error while fetching controllers: {}", ar.cause().getMessage());
                ctx.response().setStatusCode(500).end("DB error");
                return;
            }

            JsonArray controllers = new JsonArray();
            for (Row row : ar.result()) {
                controllers.add(new JsonObject()
                    .put("controller_id", row.getString("controller_id"))
                    .put("controller_type", row.getString("controller_type"))
                    .put("status", row.getString("status"))
                    .put("assigned_user_id", row.getLong("assigned_user_id"))
                );
            }

            ctx.response()
                .putHeader("Content-Type", "application/json")
                .setStatusCode(200)
                .end(new JsonObject().put("controllers", controllers).encode());
        });
    }
    public void checkOfflineControllers() {
        String sql = """
            UPDATE controllers
            SET status = 'OFFLINE'
            WHERE last_seen_at IS NOT NULL
              AND last_seen_at < (NOW() - INTERVAL 20 SECOND)
              AND status <> 'OFFLINE'
            """;

        db.preparedQuery(sql).execute(ar -> {
            if (ar.failed()) {
                logger.error("DB error while marking offline controllers: {}", ar.cause().getMessage());
                return;
            }

            if (ar.result().rowCount() > 0) {
                logger.warn("Marked {} controller(s) as OFFLINE", ar.result().rowCount());
            }
        });
    }

    public void registerControllerFromMqtt(String controllerId, String controllerType) {
        if (controllerId == null || controllerId.isBlank()) {
            return;
        }

        String normalizedType = "HARDWARE".equalsIgnoreCase(controllerType) ? "HARDWARE" : "WEB";
        String sql = """
            INSERT INTO controllers (controller_id, controller_type, status, last_seen_at)
            VALUES (?, ?, 'FREE', NOW())
            ON DUPLICATE KEY UPDATE
                last_seen_at = NOW(),
                status = CASE
                    WHEN assigned_user_id IS NULL THEN 'FREE'
                    ELSE 'ASSIGNED'
                END
            """;

        db.preparedQuery(sql).execute(Tuple.of(controllerId, normalizedType), ar -> {
            if (ar.failed()) {
                logger.error("DB error while MQTT-registering controller {}: {}", controllerId, ar.cause().getMessage());
            }
        });
    }
    public void updateHeartbeatByControllerId(String controllerId) {
        if (controllerId == null || controllerId.isBlank()) {
            return;
        }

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
                logger.error("DB error while updating MQTT heartbeat for {}: {}", controllerId, ar.cause().getMessage());
            }
        });
    }



}