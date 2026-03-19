package com.example.game;

import io.vertx.core.Handler;
import io.vertx.core.Vertx;
import io.vertx.core.json.JsonObject;
import io.vertx.jdbcclient.JDBCPool;
import io.vertx.sqlclient.Row;
import io.vertx.sqlclient.Tuple;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import io.vertx.core.json.JsonArray;

import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import static java.math.BigDecimal.*;
public class GameService {

	private static final Logger logger = LoggerFactory.getLogger(GameService.class);

	private final Vertx vertx;
	private final JDBCPool db;

	// Das aktuell laufende Spiel (null = kein Spiel aktiv)
	private GameModel currentGame;
	private List<String> selectedDifficulties = List.of();
	private List<Long> selectedCategories = List.of();
	private Long questionTimerId;
	private Long evaluationTimerId;
	private final Map<String, AnswerSubmission> currentAnswers = new ConcurrentHashMap<>();
	private final Set<Long> usedQuestionIds = ConcurrentHashMap.newKeySet();
	private final Map<String, Double> timeBucketFactors = new ConcurrentHashMap<>();
   //konstruktor lädt die Faktoren für die Zeit-Buckets aus der DB, damit sie bei der Punkteberechnung verwendet werden können
    public GameService(Vertx vertx, JDBCPool db) {
		this.vertx = vertx;
		this.db = db;
		loadScoringTimeBucketFactors();
	}
   //bucketcode und faktor werden in der DB definiert
    private void loadScoringTimeBucketFactors() {
		db.query("SELECT bucket_code, factor FROM scoring_time_buckets")
				.execute(ar -> {
					if (ar.failed()) {
						logger.warn("Konnte scoring_time_buckets nicht laden, nutze Fallback-Faktoren: {}", ar.cause().getMessage());
						return;
					}

					int loaded = 0;
					for (Row row : ar.result()) {
						String bucketCode = row.getString("bucket_code");
						var factorValue = row.getBigDecimal("factor");
						if (bucketCode == null || factorValue == null) {
							continue;
						}
						timeBucketFactors.put(bucketCode, factorValue.doubleValue());
						loaded++;
					}

					if (loaded > 0) {
						logger.info("Scoring-Faktoren aus DB geladen: {} Buckets", loaded);
					}
				});
	}
    //
    public void getGameOptions(Handler<JsonObject> onSuccess, Handler<Throwable> onError) {
        // liest den Datentyp (z.B. ENUM, INT, VARCHAR) der Spalte "round_length" aus der Tabelle "game_sessions", um die verfügbaren Spielmodi zu ermitteln
		String modeSql = """
			SELECT COLUMN_TYPE
			FROM information_schema.COLUMNS
			WHERE TABLE_SCHEMA = DATABASE()
			  AND TABLE_NAME = 'game_sessions'
			  AND COLUMN_NAME = 'round_length'
			LIMIT 1
			""";

		db.query(modeSql).execute(modeAr -> {
			if (modeAr.failed()) {
				onError.handle(modeAr.cause());
				return;
			}

			Row modeRow = modeAr.result().iterator().hasNext() ? modeAr.result().iterator().next() : null;
			if (modeRow == null) {
				onError.handle(new IllegalStateException("Konnte round_length ENUM nicht lesen"));
				return;
			}
        // die Methode parseEnumValues extrahiert die möglichen Werte aus der ENUM-Definition
			List<String> modes = parseEnumValues(modeRow.getString("COLUMN_TYPE"));

        // liest den Datentyp der Spalte "difficulty" aus der Tabelle "questions", um die verfügbaren Schwierigkeitsgrade zu ermitteln
			String difficultySql = """
				SELECT COLUMN_TYPE
				FROM information_schema.COLUMNS
				WHERE TABLE_SCHEMA = DATABASE()
				  AND TABLE_NAME = 'questions'
				  AND COLUMN_NAME = 'difficulty'
				LIMIT 1
				""";

			db.query(difficultySql).execute(diffAr -> {
				if (diffAr.failed()) {
					onError.handle(diffAr.cause());
					return;
				}

				Row diffRow = diffAr.result().iterator().hasNext() ? diffAr.result().iterator().next() : null;
				if (diffRow == null) {
					onError.handle(new IllegalStateException("Konnte difficulty ENUM nicht lesen"));
					return;
				}

				List<String> difficulties = parseEnumValues(diffRow.getString("COLUMN_TYPE"));

            // schließlich werden die Kategorien mit der Anzahl der Fragen pro Schwierigkeitsgrad geladen
				String categoriesSql = """
					SELECT 
					  c.id, 
					  c.name, 
					  c.description,
					  SUM(CASE WHEN q.difficulty = 'EASY' THEN 1 ELSE 0 END) as easyCount,
					  SUM(CASE WHEN q.difficulty = 'MEDIUM' THEN 1 ELSE 0 END) as mediumCount,
					  SUM(CASE WHEN q.difficulty = 'HARD' THEN 1 ELSE 0 END) as hardCount
					FROM categories c
					LEFT JOIN questions q ON c.id = q.category_id
					GROUP BY c.id, c.name, c.description
					ORDER BY c.id ASC
					""";

				db.query(categoriesSql).execute(catAr -> {
					if (catAr.failed()) {
						onError.handle(catAr.cause());
						return;
					}

					var categories = new JsonArray();
					for (Row row : catAr.result()) {
						categories.add(new JsonObject()
								.put("id", row.getLong("id"))
								.put("name", row.getString("name"))
								.put("description", row.getString("description"))
								.put("easyCount", row.getLong("easyCount"))
								.put("mediumCount", row.getLong("mediumCount"))
								.put("hardCount", row.getLong("hardCount")));
					}

					onSuccess.handle(new JsonObject()
							.put("modes", modes)
							.put("difficulties", difficulties)
							.put("categories", categories));
				});
			});
		});
	}
    // Hilfsmethode, um die möglichen Werte aus einer ENUM-Spalte zu extrahieren
    private List<String> parseEnumValues(String columnType) {
		if (columnType == null || !columnType.startsWith("enum(")) {
			return List.of();
		}

		String content = columnType.substring(5, columnType.length() - 1);
		 return Arrays.stream(content.split(","))
				.map(value -> value.trim().replace("'", ""))
				.filter(value -> !value.isBlank())
				.toList();
    }
    // AnswerSubmission ist eine Hilfsklasse, die die Antwort eines Spielers auf eine Frage repräsentiert, einschließlich der ausgewählten Option, ob die Antwort korrekt war, der vergebenen Punkte, der benötigten Zeit und des Zeit-Buckets für die Punkteberechnung
    private static class AnswerSubmission {
		private final String selectedOption;
		private final boolean correct;
		private final double pointsAwarded;
		private final long responseTimeMs;
		private final String timeBucket;

		private AnswerSubmission(String selectedOption, boolean correct, double pointsAwarded, long responseTimeMs, String timeBucket) {
			this.selectedOption = selectedOption;
			this.correct = correct;
			this.pointsAwarded = pointsAwarded;
			this.responseTimeMs = responseTimeMs;
			this.timeBucket = timeBucket;
		}
	
    } 
	public void startGame(
			String roundLength,
			List<String> difficulties,
			List<Long> categories,
			List<String> players,
			Handler<GameModel> onSuccess,
			Handler<Throwable> onError
		) {
		if (currentGame != null
				&& (currentGame.getState() == GameModel.GameState.COUNTDOWN
				|| currentGame.getState() == GameModel.GameState.QUESTION
				|| currentGame.getState() == GameModel.GameState.EVALUATION)) {
			onError.handle(new IllegalStateException("Es läuft bereits ein Spiel (State: " + currentGame.getState() + ")"));
			return;
		}

		this.selectedDifficulties = (difficulties == null || difficulties.isEmpty()) ? List.of() : List.copyOf(difficulties);
		this.selectedCategories = categories == null ? List.of() : List.copyOf(categories);
		loadScoringTimeBucketFactors();
		this.usedQuestionIds.clear();
		this.currentAnswers.clear();
		this.questionTimerId = null;
		this.evaluationTimerId = null;

		int requiredQuestions = switch (roundLength) {
			case "Q5" -> 5;
			case "Q10" -> 10;
			case "Q20" -> 20;
			default -> 0;
		};
     //
		StringBuilder countSql = new StringBuilder("SELECT COUNT(*) AS cnt FROM questions WHERE is_active = 1");
		List<Object> countParams = new java.util.ArrayList<>();

		if (!selectedDifficulties.isEmpty()) {
			String placeholders = selectedDifficulties.stream().map(v -> "?").collect(Collectors.joining(","));
			countSql.append(" AND difficulty IN (").append(placeholders).append(")");
			countParams.addAll(selectedDifficulties);
		}
		if (!selectedCategories.isEmpty()) {
			String placeholders = selectedCategories.stream().map(v -> "?").collect(Collectors.joining(","));
			countSql.append(" AND category_id IN (").append(placeholders).append(")");
			countParams.addAll(selectedCategories);
		}

		db.preparedQuery(countSql.toString()).execute(Tuple.wrap(countParams), countAr -> {
			if (countAr.failed()) {
				onError.handle(countAr.cause());
				return;
			}

			Row countRow = countAr.result().iterator().hasNext() ? countAr.result().iterator().next() : null;
			final int availableCount = countRow == null ? 0 : (countRow.getInteger("cnt") == null ? 0 : countRow.getInteger("cnt"));
			if (availableCount < requiredQuestions) {
				// Wenn Kategorien gewählt wurden, prüfen wir, wie viele Fragen insgesamt verfügbar sind
				if (!selectedCategories.isEmpty()) {
					StringBuilder allCategoriesSql = new StringBuilder("SELECT COUNT(*) AS cnt FROM questions WHERE is_active = 1");
					final List<Object> allCatsParams = new java.util.ArrayList<>();
					if (!selectedDifficulties.isEmpty()) {
						String placeholders = selectedDifficulties.stream().map(v -> "?").collect(Collectors.joining(","));
						allCategoriesSql.append(" AND difficulty IN (").append(placeholders).append(")");
						allCatsParams.addAll(selectedDifficulties);
					}

					db.preparedQuery(allCategoriesSql.toString()).execute(Tuple.wrap(allCatsParams), allCatsAr -> {
						if (allCatsAr.failed()) {
							onError.handle(allCatsAr.cause());
							return;
						}
						Row allCatsRow = allCatsAr.result().iterator().hasNext() ? allCatsAr.result().iterator().next() : null;
						final int totalAvailable = allCatsRow == null ? 0 : (allCatsRow.getInteger("cnt") == null ? 0 : allCatsRow.getInteger("cnt"));

						String errorMsg;
						if (totalAvailable >= requiredQuestions) {
							// Es gibt genug Fragen insgesamt, aber nicht in den gewählten Kategorien
							errorMsg = "Zu wenige Fragen in den gewählten Kategorien (benötigt=" + requiredQuestions + ", verfügbar=" + availableCount +
									  "). Bitte füge mehr Kategorien hinzu. Insgesamt verfügbar: " + totalAvailable;
						} else {
							// Zu wenige Fragen insgesamt für diese Difficulty
							errorMsg = "Zu wenige Fragen für diese Konfiguration (benötigt=" + requiredQuestions + ", verfügbar=" + totalAvailable +
									  "). Bitte wähle eine niedrigere Schwierigkeit oder kürzere Spielmodus.";
						}
						onError.handle(new IllegalStateException(errorMsg));
					});
				} else {
					// Keine Kategorien gewählt - zu wenige Fragen insgesamt
					onError.handle(new IllegalStateException(
							"Zu wenige Fragen für Konfiguration: benötigt=" + requiredQuestions + ", verfügbar=" + availableCount));
				}
				return;
			}

			String insertSql = """
				INSERT INTO game_sessions (round_length, state, started_at)
				VALUES (?, 'COUNTDOWN', CURRENT_TIMESTAMP)
				""";

			db.preparedQuery(insertSql).execute(Tuple.of(roundLength), insertAr -> {
				if (insertAr.failed()) {
					onError.handle(insertAr.cause());
					return;
				}

				db.query("SELECT id FROM game_sessions ORDER BY id DESC LIMIT 1").execute(idAr -> {
					if (idAr.failed() || !idAr.result().iterator().hasNext()) {
						onError.handle(new IllegalStateException("Konnte gameSessionId nicht aus der DB lesen"));
						return;
					}

					Long gameSessionId = idAr.result().iterator().next().getLong("id");

					persistSessionContext(gameSessionId, selectedCategories, players,
							ignored -> {
								currentGame = new GameModel(gameSessionId, roundLength, players);
								currentGame.setState(GameModel.GameState.COUNTDOWN);
								currentGame.getPlayerScores().replaceAll((name, ignoredScore) -> 0.0d);

								logger.info("Spiel erstellt: sessionId={}, roundLength={}, difficulties={}, categories={}, players={}",
										currentGame.getGameSessionId(), roundLength, selectedDifficulties, selectedCategories, players);
								logger.info("State-Übergang: LOBBY → COUNTDOWN");

								// Nach 3 Sekunden automatisch in QUESTION wechseln
								vertx.setTimer(3000, id -> loadQuestion(0));

								// Spielfluss-Event: Session wurde erzeugt und Countdown läuft.
								publishGameLifecycleEvent("session_started", new JsonObject()
										.put("roundLength", roundLength)
										.put("difficulty", selectedDifficulties.isEmpty() ? "ALL" : String.join(",", selectedDifficulties))
										.put("categories", selectedCategories)
										.put("players", players)
										.put("state", currentGame.getState().name()));

								onSuccess.handle(currentGame);
							},
							onError
					);
				});
			});
		});
	}
	private void persistSessionContext(Long gameSessionId,
			List<Long> categories,
			List<String> players,
			Handler<Void> onSuccess,
			Handler<Throwable> onError) {
		persistSessionCategories(gameSessionId, categories,
				ignored -> persistSessionPlayers(gameSessionId, players, onSuccess, onError),
				onError);
	}

	private void persistSessionCategories(Long gameSessionId,
			List<Long> categories,
			Handler<Void> onSuccess,
			Handler<Throwable> onError) {
		if (categories == null || categories.isEmpty()) {
			onSuccess.handle(null);
			return;
		}

		List<Tuple> batch = categories.stream()
				.map(categoryId -> Tuple.of(gameSessionId, categoryId))
				.toList();

		db.preparedQuery("""
				INSERT INTO game_session_categories (game_session_id, category_id)
				VALUES (?, ?)
				""")
				.executeBatch(batch, insertAr -> {
					if (insertAr.failed()) {
						onError.handle(insertAr.cause());
						return;
					}
					onSuccess.handle(null);
				});
	}

	private void persistSessionPlayers(Long gameSessionId,
			List<String> players,
			Handler<Void> onSuccess,
			Handler<Throwable> onError) {
		if (players == null || players.isEmpty()) {
			onSuccess.handle(null);
			return;
		}

		List<String> normalizedPlayers = players.stream()
				.filter(name -> name != null && !name.isBlank())
				.distinct()
				.toList();
		if (normalizedPlayers.isEmpty()) {
			onSuccess.handle(null);
			return;
		}

		String placeholders = normalizedPlayers.stream().map(name -> "?").collect(Collectors.joining(","));
		String sql = "SELECT id, username FROM users WHERE username IN (" + placeholders + ")";
		List<Object> params = new ArrayList<>(normalizedPlayers);

		db.preparedQuery(sql).execute(Tuple.wrap(params), userLookupAr -> {
			if (userLookupAr.failed()) {
				onError.handle(userLookupAr.cause());
				return;
			}

			Map<String, Long> userIdByUsername = new LinkedHashMap<>();
			for (Row row : userLookupAr.result()) {
				userIdByUsername.put(row.getString("username"), row.getLong("id"));
			}

			List<String> missingUsers = normalizedPlayers.stream()
					.filter(username -> !userIdByUsername.containsKey(username))
					.toList();
			if (!missingUsers.isEmpty()) {
				onError.handle(new IllegalArgumentException("Unbekannte Spieler: " + String.join(", ", missingUsers)));
				return;
			}

			List<Tuple> batch = new ArrayList<>();
			for (String username : normalizedPlayers) {
				batch.add(Tuple.of(gameSessionId, userIdByUsername.get(username), 1));
			}

			db.preparedQuery("""
					INSERT INTO game_session_players (game_session_id, user_id, is_ready)
					VALUES (?, ?, ?)
					""")
					.executeBatch(batch, insertPlayersAr -> {
						if (insertPlayersAr.failed()) {
							onError.handle(insertPlayersAr.cause());
							return;
						}
						onSuccess.handle(null);
					});
		});
	}

	

   

}