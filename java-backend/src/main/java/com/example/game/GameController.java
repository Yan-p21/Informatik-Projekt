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
         router.post("/api/game/start").handler(this::handleStartGame);
         router.post("/api/game/answer").handler(this::handleSubmitAnswer);
         router.get("/api/game/status").handler(this::handleGetStatus);
         router.post("/api/game/reset").handler(this::handleResetToLobby);
    } 
    // gibt verfügbare Spielmodi, Schwierigkeitsgrade und Kategorien zurück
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
    // startet ein neues Spiel mit den angegebenen Parametern, validiert die Eingaben und prüft, ob alle Spieler bereit sind
    private void handleStartGame(RoutingContext ctx) {
        JsonObject body = ctx.body().asJsonObject();
        if (body == null) body = new JsonObject();

        if (!lobby.areAllActivePlayersReady()) {
            ctx.response()
                    .setStatusCode(409)
                    .putHeader("content-type", "application/json")
                    .end(new JsonObject()
                            .put("error", "Spielstart nicht erlaubt: Nicht alle aktiven Spieler sind Ready.")
                            .encode());
            return;
        }

        // roundLength aus Body lesen – pflichtfeld, kein Default
        String roundLength = body.getString("roundLength");
        if (roundLength == null || !List.of("Q5", "Q10", "Q20").contains(roundLength)) {
            ctx.response()
                    .setStatusCode(400)
                    .putHeader("content-type", "application/json")
                    .end(new JsonObject()
                            .put("error", "roundLength ist erforderlich: Q5, Q10 oder Q20")
                            .encode());
            return;
        }

        // difficulties optional validieren (akzeptiert auch legacy "difficulty" string)
        List<String> difficulties = new ArrayList<>();
        JsonArray difficultiesArray = body.getJsonArray("difficulties");
        String legacyDifficulty = body.getString("difficulty");
        if (difficultiesArray != null) {
            for (Object v : difficultiesArray) {
                if (!(v instanceof String) || !List.of("EASY", "MEDIUM", "HARD").contains(v)) {
                    ctx.response().setStatusCode(400).putHeader("content-type", "application/json")
                        .end(new JsonObject().put("error", "difficulties muss EASY, MEDIUM oder HARD enthalten").encode());
                    return;
                }
                difficulties.add((String) v);
            }
        } else if (legacyDifficulty != null) {
            if (!List.of("EASY", "MEDIUM", "HARD").contains(legacyDifficulty)) {
                ctx.response().setStatusCode(400).putHeader("content-type", "application/json")
                    .end(new JsonObject().put("error", "difficulty muss EASY, MEDIUM oder HARD sein").encode());
                return;
            }
            difficulties.add(legacyDifficulty);
        }

        // categories optional validieren
        List<Long> categories = List.of();
        JsonArray categoriesArray = body.getJsonArray("categories");
        if (categoriesArray != null) {
            List<Long> parsedCategories = new ArrayList<>();
            for (Object value : categoriesArray) {
                if (!(value instanceof Number)) {
                    ctx.response()
                            .setStatusCode(400)
                            .putHeader("content-type", "application/json")
                            .end(new JsonObject()
                                    .put("error", "categories muss eine Liste von Zahlen sein")
                                    .encode());
                    return;
                }
                long categoryId = ((Number) value).longValue();
                if (categoryId <= 0) {
                    ctx.response()
                            .setStatusCode(400)
                            .putHeader("content-type", "application/json")
                            .end(new JsonObject()
                                    .put("error", "category_id muss > 0 sein")
                                    .encode());
                    return;
                }
                parsedCategories.add(categoryId);
            }
            categories = parsedCategories;
        }

        // Spielerliste aus Body lesen, Default = leere Liste
        List<String> players = List.of();
        JsonArray playersArray = body.getJsonArray("players");
        if (playersArray != null) {
            players = playersArray.stream()
                    .filter(o -> o instanceof String)
                    .map(Object::toString)
                    .toList();
        }

        try {
            gameService.startGame(roundLength, difficulties, categories, players,
                    game -> {
                        logger.info("Spiel gestartet: sessionId={}", game.getGameSessionId());
                        ctx.response()
                                .setStatusCode(201)
                                .putHeader("content-type", "application/json")
                                .end(game.toJson().encode());
                    },
                    cause -> {
                        int status;
                        if (cause instanceof IllegalArgumentException) {
                            status = 400;
                        } else if (cause instanceof IllegalStateException) {
                            status = 409;
                        } else {
                            status = 500;
                        }
                        logger.warn("Spiel konnte nicht gestartet werden: {}", cause.getMessage());
                        ctx.response()
                                .setStatusCode(status)
                                .putHeader("content-type", "application/json")
                                .end(new JsonObject().put("error", cause.getMessage()).encode());
                    }
            );

        } catch (Exception e) {
            logger.error("Unerwarteter Fehler beim Spielstart", e);
            ctx.response()
                    .setStatusCode(500)
                    .putHeader("content-type", "application/json")
                    .end(new JsonObject().put("error", e.getMessage()).encode());
        }
    }
    // verarbeitet die Antwort eines Spielers, validiert die Eingaben und aktualisiert den Spielstatus entsprechend
    private void handleSubmitAnswer(RoutingContext ctx) {
        JsonObject body = ctx.body().asJsonObject();
        if (body == null) body = new JsonObject();

        String username = body.getString("username");
        String answer = body.getString("answer");

        if (username == null || username.isBlank()) {
            ctx.response()
                    .setStatusCode(400)
                    .putHeader("content-type", "application/json")
                    .end(new JsonObject().put("error", "username ist erforderlich").encode());
            return;
        }

        gameService.submitAnswer(username, answer,
                ok -> ctx.response()
                        .setStatusCode(200)
                        .putHeader("content-type", "application/json")
                        .end(new JsonObject().put("message", ok).encode()),
                err -> {
                    int status = err instanceof IllegalArgumentException ? 400 : 409;
                    ctx.response()
                            .setStatusCode(status)
                            .putHeader("content-type", "application/json")
                            .end(new JsonObject().put("error", err.getMessage()).encode());
                }
        );
    }
    // gibt den aktuellen Status des Spiels zurück, einschließlich aller relevanten Informationen wie Spielergebnisse, aktuelle Frage und verbleibende Zeit
    private void handleGetStatus(RoutingContext ctx) {
        GameModel game = gameService.getCurrentGame();

        ctx.response()
                .setStatusCode(200)
                .putHeader("content-type", "application/json")
                .end(game != null
                        ? game.toJson().encode()
                        : new JsonObject().put("state", "NO_GAME").encode());
    }
    private void handleResetToLobby(RoutingContext ctx) {
        GameModel game = gameService.getCurrentGame();

        // Reset ist aus END und ABORTED erlaubt (beide sind Endzustände).
        boolean canReset = game != null &&
                (game.getState() == GameModel.GameState.END
                || game.getState() == GameModel.GameState.ABORTED);

        if (!canReset) {
            String currentState = game == null ? "NO_GAME" : game.getState().name();
            ctx.response()
                    .setStatusCode(409)
                    .putHeader("content-type", "application/json")
                    .end(new JsonObject()
                            .put("error", "Reset ist nur im Zustand END oder ABORTED möglich")
                            .put("currentState", currentState)
                            .encode());
            return;
        }

        gameService.resetToLobby();
        logger.info("Spiel wurde über REST zurückgesetzt (END → LOBBY)");

        ctx.response()
                .setStatusCode(200)
                .putHeader("content-type", "application/json")
                .end(new JsonObject()
                        .put("message", "Spiel wurde zurückgesetzt")
                        .put("state", "LOBBY")
                        .encode());
    }


}