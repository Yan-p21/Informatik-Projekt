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
import java.util.LinkedHashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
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
	// Pre-question-ping response tracking: players who responded within 3 seconds
	private final Set<String> questionPingResponses = ConcurrentHashMap.newKeySet();
	private Long prequestionPingTimeoutTimerId = null;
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
		this.questionPingResponses.clear();

		if (!this.selectedCategories.isEmpty()) {
			this.selectedCategories = new ArrayList<>(new LinkedHashSet<>(this.selectedCategories));
			if (this.selectedCategories.stream().anyMatch(categoryId -> categoryId == null || categoryId <= 0)) {
				onError.handle(new IllegalArgumentException("categories muss nur gültige category_id > 0 enthalten"));
				return;
			}

			String placeholders = this.selectedCategories.stream().map(v -> "?").collect(Collectors.joining(","));
			String validateSql = "SELECT COUNT(DISTINCT id) AS cnt FROM categories WHERE id IN (" + placeholders + ")";
			List<Object> validateParams = new ArrayList<>(this.selectedCategories);

			db.preparedQuery(validateSql).execute(Tuple.wrap(validateParams), validateAr -> {
				if (validateAr.failed()) {
					onError.handle(validateAr.cause());
					return;
				}

				Row validationRow = validateAr.result().iterator().hasNext() ? validateAr.result().iterator().next() : null;
				int existingCategories = validationRow == null ? 0 : (validationRow.getInteger("cnt") == null ? 0 : validationRow.getInteger("cnt"));
				if (existingCategories != this.selectedCategories.size()) {
					onError.handle(new IllegalArgumentException("Unbekannte Kategorien in categories. Bitte nur IDs aus /api/game/options verwenden."));
					return;
				}

				startGameWithValidatedCategories(roundLength, players, onSuccess, onError);
			});
			return;
		}

		startGameWithValidatedCategories(roundLength, players, onSuccess, onError);
	}

	private void startGameWithValidatedCategories(
			String roundLength,
			List<String> players,
			Handler<GameModel> onSuccess,
			Handler<Throwable> onError
	) {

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
    private void loadQuestion(int questionIndex) {
		if (currentGame == null) {
			return;
		}

		StringBuilder questionSql = new StringBuilder("""
				SELECT q.id,
				       q.question_text,
				       q.difficulty,
				       q.correct_option,
				       c.name AS category_name
				FROM questions q
				LEFT JOIN categories c ON c.id = q.category_id
				WHERE q.is_active = 1
				""");
		List<Object> queryParams = new java.util.ArrayList<>();

		if (!selectedDifficulties.isEmpty()) {
			String diffPlaceholders = selectedDifficulties.stream().map(v -> "?").collect(Collectors.joining(","));
			questionSql.append(" AND q.difficulty IN (").append(diffPlaceholders).append(")");
			queryParams.addAll(selectedDifficulties);
		}

		if (!selectedCategories.isEmpty()) {
			String categoryPlaceholders = selectedCategories.stream().map(v -> "?").collect(Collectors.joining(","));
			questionSql.append(" AND q.category_id IN (").append(categoryPlaceholders).append(")");
			queryParams.addAll(selectedCategories);
		}

		if (!usedQuestionIds.isEmpty()) {
			String usedQuestionPlaceholders = usedQuestionIds.stream().map(v -> "?").collect(Collectors.joining(","));
			questionSql.append(" AND q.id NOT IN (").append(usedQuestionPlaceholders).append(")");
			queryParams.addAll(usedQuestionIds);
		}

		questionSql.append(" ORDER BY RAND() LIMIT 1");

		db.preparedQuery(questionSql.toString()).execute(Tuple.wrap(queryParams), questionAr -> {
			if (questionAr.failed()) {
				logger.error("Frage konnte nicht geladen werden: {}", questionAr.cause().getMessage());
				currentGame.setState(GameModel.GameState.ABORTED);
				publishGameLifecycleEvent("game_aborted", new JsonObject().put("reason", "question-load-failed"));
				return;
			}

			Row firstRow = questionAr.result().iterator().hasNext() ? questionAr.result().iterator().next() : null;
			if (firstRow == null) {
				logger.warn("Keine aktive Frage gefunden");
				currentGame.setState(GameModel.GameState.ABORTED);
				publishGameLifecycleEvent("game_aborted", new JsonObject().put("reason", "no-question-available"));
				return;
			}

			GameModel.Question question = new GameModel.Question();
			question.setId(firstRow.getLong("id"));
			question.setQuestionText(firstRow.getString("question_text"));
			question.setCategory(firstRow.getString("category_name"));
			question.setDifficulty(firstRow.getString("difficulty"));
			question.setCorrectOption(firstRow.getString("correct_option"));
			usedQuestionIds.add(question.getId());

			String optionsSql = """
					SELECT option_letter, option_text
					FROM question_options
					WHERE question_id = ?
					ORDER BY option_letter
					""";

			db.preparedQuery(optionsSql).execute(Tuple.of(question.getId()), optionsAr -> {
				if (optionsAr.failed()) {
					logger.error("Antwortoptionen konnten nicht geladen werden: {}", optionsAr.cause().getMessage());
					currentGame.setState(GameModel.GameState.ABORTED);
					return;
				}

				for (Row optionRow : optionsAr.result()) {
					question.getOptions().put(optionRow.getString("option_letter"), optionRow.getString("option_text"));
				}

				currentGame.setCurrentQuestion(question);
					currentGame.setCurrentQuestionIndex(questionIndex);
				currentGame.setQuestionStartedAtEpochMs(System.currentTimeMillis());
				currentGame.setQuestionDurationSeconds(30);
				currentGame.setAnswersReceived(0);
				currentGame.setLastCorrectOption(null);
				currentGame.setLastQuestionResults(new LinkedHashMap<>());
				currentGame.setState(GameModel.GameState.QUESTION);
				currentAnswers.clear();
					if (evaluationTimerId != null) {
						vertx.cancelTimer(evaluationTimerId);
						evaluationTimerId = null;
					}

				questionTimerId = vertx.setTimer(30_000, t -> closeCurrentQuestion("timeout"));

					db.preparedQuery("INSERT INTO game_session_questions (game_session_id, question_index, question_id, asked_at) VALUES (?, ?, ?, CURRENT_TIMESTAMP)")
							.execute(Tuple.of(currentGame.getGameSessionId(), questionIndex + 1, question.getId()), questionInsertAr -> {
								if (questionInsertAr.failed()) {
									logger.warn("Frage konnte nicht in game_session_questions gespeichert werden: {}", questionInsertAr.cause().getMessage());
								}
							});

				db.preparedQuery("UPDATE game_sessions SET state = 'QUESTION' WHERE id = ?")
						.execute(Tuple.of(currentGame.getGameSessionId()), updateAr -> {
							if (updateAr.failed()) {
								logger.warn("DB-State konnte nicht auf QUESTION gesetzt werden: {}", updateAr.cause().getMessage());
							}
						});

					String sourceState = questionIndex == 0 ? "COUNTDOWN" : "EVALUATION";
					logger.info("State-Übergang: {} → QUESTION (questionId={}, index={})", sourceState, question.getId(), questionIndex);

					// Spielfluss-Event: neue Frage gestartet.
					// Die Antwortoptionen werden mitgesendet (OHNE correctOption), damit
					// der Web-Controller und Hardware-Controller die Frage direkt anzeigen können.
					JsonObject optionsJson = new JsonObject();
					question.getOptions().forEach(optionsJson::put);

					publishGameLifecycleEvent("question_started", new JsonObject()
							.put("questionIndex", questionIndex + 1)
							.put("questionId", question.getId())
							.put("questionText", question.getQuestionText())
							.put("options", optionsJson)       // A/B/C/D Texte (kein correctOption!)
							.put("difficulty", question.getDifficulty())
							.put("durationSeconds", 30)
							.put("state", currentGame.getState().name()));
			});
		});
	}
	private void closeCurrentQuestion(String reason) {
		if (currentGame == null || currentGame.getState() != GameModel.GameState.QUESTION) {
			return;
		}
		if (questionTimerId != null) {
			vertx.cancelTimer(questionTimerId);
			questionTimerId = null;
		}

		currentGame.setState(GameModel.GameState.EVALUATION);
		if (currentGame.getCurrentQuestion() != null) {
			currentGame.setLastCorrectOption(currentGame.getCurrentQuestion().getCorrectOption());
		}
		currentGame.setLastQuestionResults(buildEvaluationResults());

		db.preparedQuery("UPDATE game_sessions SET state = 'EVALUATION' WHERE id = ?")
				.execute(Tuple.of(currentGame.getGameSessionId()), updateAr -> {
					if (updateAr.failed()) {
						logger.warn("DB-State konnte nicht auf EVALUATION gesetzt werden: {}", updateAr.cause().getMessage());
					}
				});

		logger.info("State-Übergang: QUESTION → EVALUATION (reason={})", reason);

		// Spielfluss-Event: Auswertungsphase gestartet.
		// playerScores wird mitgeschickt, damit alle Clients sofort die aktuellen Punkte anzeigen können.
		JsonObject scoresJson = new JsonObject();
		currentGame.getPlayerScores().forEach((player, score) -> scoresJson.put(player, score));

		publishGameLifecycleEvent("evaluation_started", new JsonObject()
				.put("reason", reason)
				.put("correctOption", currentGame.getLastCorrectOption())
				.put("answersReceived", currentGame.getAnswersReceived())
				.put("playerScores", scoresJson)   // aktuelle Gesamtpunkte aller Spieler
				.put("state", currentGame.getState().name()));

		// Punkt 4:
		// Vor der nächsten Frage wird automatisch ein Pre-Question-Ping ausgelöst.
		// Der Ping läuft parallel zur 3-Sekunden-EVALUATION-Phase, damit der Rundenrhythmus
		// nicht verlängert wird.
		questionPingResponses.clear();
		publishPreQuestionPingForCurrentPlayers();

		// Nach 3 Sekunden: Alle Controller die NICHT geantwortet haben, werden von active players entfernt
		if (prequestionPingTimeoutTimerId != null) {
			vertx.cancelTimer(prequestionPingTimeoutTimerId);
		}
		prequestionPingTimeoutTimerId = vertx.setTimer(3000, id -> {
			prequestionPingTimeoutTimerId = null;
			handlePreQuestionPingTimeout();
		});

		evaluationTimerId = vertx.setTimer(3000, id -> advanceAfterEvaluation());
	}
	// Diese Methode baut aus den aktuellen Antworten die Auswertungsdaten für die letzte Frage, damit sie im Frontend angezeigt und in der DB gespeichert werden können.

	public void submitAnswer(String username, String answer, Handler<String> onSuccess, Handler<Throwable> onError) {
		if (currentGame == null) {
			onError.handle(new IllegalStateException("Kein Spiel aktiv"));
			return;
		}
		if (currentGame.getState() != GameModel.GameState.QUESTION) {
			onError.handle(new IllegalStateException("Aktuell keine aktive Frage"));
			return;
		}
		if (!currentGame.getPlayers().contains(username)) {
			onError.handle(new IllegalArgumentException("Spieler ist nicht Teil der Session"));
			return;
		}
		if (answer == null || !List.of("A", "B", "C", "D").contains(answer)) {
			onError.handle(new IllegalArgumentException("Antwort muss A, B, C oder D sein"));
			return;
		}
		if (currentAnswers.containsKey(username)) {
			onError.handle(new IllegalStateException("Spieler hat bereits geantwortet"));
			return;
		}

		String selectedOption = answer.toUpperCase();
		long responseTimeMs = Math.max(0, System.currentTimeMillis() - currentGame.getQuestionStartedAtEpochMs());
		boolean correct = currentGame.getCurrentQuestion() != null
				&& selectedOption.equals(currentGame.getCurrentQuestion().getCorrectOption());

		String difficulty = currentGame.getCurrentQuestion() != null ? currentGame.getCurrentQuestion().getDifficulty() : null;
		ScoringResult scoring = calculateScoring(difficulty, responseTimeMs, correct);
		AnswerSubmission submission = new AnswerSubmission(selectedOption, correct, scoring.pointsAwarded, responseTimeMs, scoring.timeBucket);
		currentAnswers.put(username, submission);
		currentGame.getPlayerScores().merge(username, scoring.pointsAwarded, Double::sum);
		currentGame.setAnswersReceived(currentAnswers.size());
		persistAnswer(username, submission);

		// Spielfluss-Event: Antwort eingegangen.
		publishGameLifecycleEvent("answer_received", new JsonObject()
				.put("username", username)
				.put("selectedOption", selectedOption)
				.put("correct", correct)
				.put("pointsAwarded", scoring.pointsAwarded)
				.put("responseTimeMs", responseTimeMs)
				.put("timeBucket", scoring.timeBucket)
				.put("answersReceived", currentAnswers.size())
				.put("playersTotal", currentGame.getPlayers().size()));

		logger.info("Antwort erhalten: user={}, answer={}, correct={}, points={}, count={}/{}",
				username,
				selectedOption,
				correct,
				scoring.pointsAwarded,
				currentAnswers.size(),
				currentGame.getPlayers().size());

		if (currentAnswers.size() >= currentGame.getPlayers().size()) {
			if (questionTimerId != null) {
				vertx.cancelTimer(questionTimerId);
				questionTimerId = null;
			}
			closeCurrentQuestion("all-answered");
		}

		onSuccess.handle("Antwort gespeichert: " + scoring.pointsAwarded + " Punkte");
	}
	private record ScoringResult(double pointsAwarded, String timeBucket) {
	}

	private ScoringResult calculateScoring(String difficulty, long responseTimeMs, boolean correct) {
		String timeBucket = getTimeBucket(responseTimeMs);
		if (!correct) {
			return new ScoringResult(0.0d, timeBucket);
		}

		double basePoints = getBasePoints(difficulty);
		double factor = timeBucketFactors.getOrDefault(timeBucket, 0.0d);
		double pointsAwarded = basePoints * factor;
		return new ScoringResult(pointsAwarded, timeBucket);
	}
    /**
	 * Zentrale EventBus-Emission für den kompletten Spielfluss.
	 * Diese Events werden im MqttController nach MQTT gespiegelt.
	 */
	private void publishGameLifecycleEvent(String eventName, JsonObject data) {
		JsonObject payload = new JsonObject()
				.put("event", eventName)
				.put("timestamp", System.currentTimeMillis());

		if (currentGame != null) {
			payload.put("gameSessionId", currentGame.getGameSessionId())
					.put("roundLength", currentGame.getRoundLength());
		}
		if (data != null) {
			payload.put("data", data);
		}

		vertx.eventBus().publish("game.event", payload);
	}
    /**
	 * Baut aus den aktuellen Spielern die Controller-Liste und publiziert
	 * den Pre-Question-Ping über den EventBus (wird von MqttController nach MQTT gespiegelt).
	 */
	private void publishPreQuestionPingForCurrentPlayers() {
		if (currentGame == null || currentGame.getPlayers().isEmpty()) {
			return;
		}

		String placeholders = currentGame.getPlayers().stream().map(player -> "?").collect(Collectors.joining(","));
		String sql = """
				SELECT DISTINCT c.controller_id
				FROM controllers c
				JOIN users u ON u.id = c.assigned_user_id
				WHERE u.username IN (%s)
				  AND c.status <> 'OFFLINE'
				""".formatted(placeholders);

		List<Object> params = new ArrayList<>(currentGame.getPlayers());
		db.preparedQuery(sql).execute(Tuple.wrap(params), ar -> {
			if (ar.failed()) {
				logger.warn("Pre-Question-Ping: Controller-Lookup fehlgeschlagen: {}", ar.cause().getMessage());
				return;
			}

			List<String> controllerIds = new ArrayList<>();
			for (Row row : ar.result()) {
				String controllerId = row.getString("controller_id");
				if (controllerId != null && !controllerId.isBlank()) {
					controllerIds.add(controllerId);
				}
			}

			if (controllerIds.isEmpty()) {
				return;
			}

			vertx.eventBus().publish("lobby.pre-question-ping", new io.vertx.core.json.JsonObject()
					.put("type", "pre-question-ping")
					.put("timeoutMs", 3000)
					.put("controllerIds", controllerIds));
		});
	}

	public void recordPreQuestionPingResponse(String username) {
		if (currentGame == null || username == null || username.isBlank()) {
			return;
		}

		if (!currentGame.getPlayers().contains(username)) {
			logger.debug("Pre-question-ping response ignored for non-active player: {}", username);
			return;
		}

		questionPingResponses.add(username);
		logger.debug("Pre-question-ping response recorded from: {}", username);
	}

	private void handlePreQuestionPingTimeout() {
		if (currentGame == null) {
			return;
		}

		List<String> activeBeforePing = new ArrayList<>(currentGame.getPlayers());
		int removedCount = 0;

		for (String username : activeBeforePing) {
			if (questionPingResponses.contains(username)) {
				continue;
			}

			boolean removed = currentGame.removeActivePlayer(username);
			if (!removed) {
				continue;
			}

			removedCount++;
			logger.warn("Player '{}' did not respond to pre-question-ping, marked disconnected", username);
			vertx.eventBus().publish("lobby.player.disconnected", new JsonObject()
					.put("username", username)
					.put("reason", "pre-question-ping-timeout"));
		}

		if (removedCount > 0) {
			publishGameLifecycleEvent("pre_question_ping_timeout", new JsonObject()
					.put("removedCount", removedCount)
					.put("remainingPlayers", currentGame.getPlayers().size()));
		}
	}
	// Diese Methode wird nach der EVALUATION-Phase aufgerufen, um entweder die nächste Frage zu laden oder das Spiel zu beenden, wenn alle Fragen gespielt wurden.
	private void advanceAfterEvaluation() {
		if (currentGame == null || currentGame.getState() != GameModel.GameState.EVALUATION) {
			return;
		}
		evaluationTimerId = null;

		int nextQuestionIndex = currentGame.getCurrentQuestionIndex() + 1;
		if (nextQuestionIndex >= getRequiredQuestionCount(currentGame.getRoundLength())) {
			finishGame();
			return;
		}

		loadQuestion(nextQuestionIndex);
	}
	// Diese Methode setzt den Spielstatus auf END, speichert die Ergebnisse der Session und der Spieler in der DB und publiziert das "game_finished"-Event mit den finalen Ergebnissen.
	private void finishGame() {
		if (currentGame == null) {
			return;
		}

		currentGame.setState(GameModel.GameState.END);
		currentGame.setAnswersReceived(0);
		persistSessionResultsAndHighscores();

		db.preparedQuery("UPDATE game_sessions SET state = 'ENDED', ended_at = CURRENT_TIMESTAMP WHERE id = ?")
				.execute(Tuple.of(currentGame.getGameSessionId()), updateAr -> {
					if (updateAr.failed()) {
						logger.warn("DB-State konnte nicht auf ENDED gesetzt werden: {}", updateAr.cause().getMessage());
					}
				});

		logger.info("State-Übergang: EVALUATION → END (sessionId={})", currentGame.getGameSessionId());

		// Spielfluss-Event: Spiel ist beendet.
		publishGameLifecycleEvent("game_finished", new JsonObject()
				.put("state", currentGame.getState().name())
				.put("finalResults", currentGame.toJson().getJsonArray("finalResults")));
	}
	// Hilfsmethode, um die Anzahl der Fragen basierend auf dem gewählten Spielmodus zu ermitteln
	private int getRequiredQuestionCount(String roundLength) {
		return switch (roundLength) {
			case "Q5" -> 5;
			case "Q10" -> 10;
			case "Q20" -> 20;
			default -> 0;
		};
	}
	// Diese Methode baut die Evaluationsergebnisse für die gerade gespielte Frage, damit sie im Frontend angezeigt und in der DB gespeichert werden können.
	private Map<String, GameModel.EvaluationResult> buildEvaluationResults() {
		Map<String, GameModel.EvaluationResult> results = new LinkedHashMap<>();
		long timeoutResponseMs = currentGame.getQuestionDurationSeconds() * 1000L;

		for (String player : currentGame.getPlayers()) {
			AnswerSubmission submission = currentAnswers.get(player);
			GameModel.EvaluationResult result = new GameModel.EvaluationResult();
			result.setUsername(player);
			result.setSelectedOption(submission == null ? null : submission.selectedOption);
			result.setCorrect(submission != null && submission.correct);
			result.setPointsAwarded(submission == null ? 0.0d : submission.pointsAwarded);
			result.setTotalPoints(currentGame.getPlayerScores().getOrDefault(player, 0.0d));
			result.setResponseTimeMs(submission == null ? timeoutResponseMs : submission.responseTimeMs);
			result.setTimeBucket(submission == null ? "T30P" : submission.timeBucket);
			results.put(player, result);
		}

		return results;
	}
	private double getBasePoints(String difficulty) {
		return switch (difficulty == null ? "" : difficulty) {
			case "EASY" -> 1.0d;
			case "MEDIUM" -> 2.0d;
			case "HARD" -> 3.0d;
			default -> 0.0d;
		};
	}
	private String getTimeBucket(long responseTimeMs) {
		if (responseTimeMs < 5_000) return "T0_5";
		if (responseTimeMs < 10_000) return "T5_10";
		if (responseTimeMs < 15_000) return "T10_15";
		if (responseTimeMs < 20_000) return "T15_20";
		if (responseTimeMs < 25_000) return "T20_25";
		if (responseTimeMs < 30_000) return "T25_30";
		return "T30P";
	}
	// Diese Methode setzt den Spielstatus zurück auf LOBBY, löscht die laufenden Timer, leert die aktuellen Antworten und genutzten Fragen und publiziert das "reset_to_lobby"-Event.
    public void resetToLobby() {
		if (currentGame == null) return;
		if (questionTimerId != null) {
			vertx.cancelTimer(questionTimerId);
			questionTimerId = null;
		}
		if (evaluationTimerId != null) {
			vertx.cancelTimer(evaluationTimerId);
			evaluationTimerId = null;
		}
		currentAnswers.clear();
		usedQuestionIds.clear();
		currentGame = null;
		logger.info("State-Übergang: END → LOBBY (Reset)");

		// Spielfluss-Event: Session wurde zurück in die Lobby gesetzt.
		publishGameLifecycleEvent("reset_to_lobby", new JsonObject().put("state", "LOBBY"));
	}
    public void handlePlayerDisconnect(String username) {
		// Nur relevant wenn ein Spiel aktiv ist und der Spieler daran teilnimmt.
		if (currentGame == null || currentGame.getState() == GameModel.GameState.END
				|| currentGame.getState() == GameModel.GameState.LOBBY) {
			return;
		}

		boolean removed = currentGame.removeActivePlayer(username);
		if (!removed) {
			// Spieler war nicht in der aktiven Liste – nichts zu tun.
			return;
		}

		logger.info("Punkt 7: Spieler '{}' aus aktiver Spielerliste entfernt (Disconnect). Verbleibende Spieler: {}",
				username, currentGame.getPlayers());

		// Spiel-Event senden, damit Clients informiert werden.
		publishGameLifecycleEvent("player_disconnected", new JsonObject()
				.put("username", username)
				.put("remainingPlayers", currentGame.getPlayers().size())
				.put("state", currentGame.getState().name()));

		// Wenn keine Spieler mehr aktiv sind, Spiel abbrechen.
		if (currentGame.getPlayers().isEmpty()) {
			logger.warn("Kein aktiver Spieler mehr – Spiel wird abgebrochen (sessionId={})",
					currentGame.getGameSessionId());
			if (questionTimerId != null) {
				vertx.cancelTimer(questionTimerId);
				questionTimerId = null;
			}
			if (evaluationTimerId != null) {
				vertx.cancelTimer(evaluationTimerId);
				evaluationTimerId = null;
			}
			currentGame.setState(GameModel.GameState.ABORTED);
			publishGameLifecycleEvent("game_aborted",
					new JsonObject().put("reason", "all-players-disconnected"));
			return;
		}

		// Wenn eine Frage aktiv ist: prüfen ob alle verbliebenen Spieler bereits
		// geantwortet haben. Falls ja, Frage sofort schliessen.
		if (currentGame.getState() == GameModel.GameState.QUESTION) {
			long remaining = currentGame.getPlayers().stream()
					.filter(p -> !currentAnswers.containsKey(p))
					.count();
			if (remaining == 0) {
				logger.info("Alle verbleibenden Spieler haben geantwortet – Frage wird nach Disconnect sofort geschlossen.");
				if (questionTimerId != null) {
					vertx.cancelTimer(questionTimerId);
					questionTimerId = null;
				}
				closeCurrentQuestion("all-answered-after-disconnect");
			}
		}
	}
	// Getter für den aktuellen Spielstatus, damit er im Controller abgefragt werden kann
	public GameModel getCurrentGame() {
		return currentGame;
	}
	// Diese Methode speichert die Ergebnisse der Session und der Spieler in der DB, damit sie später in der Highscore-Liste angezeigt werden können.
	private void persistSessionResultsAndHighscores() {
		if (currentGame == null) {
			return;
		}

		for (String player : currentGame.getPlayerScores().keySet()) {
			db.preparedQuery("SELECT id FROM users WHERE username = ?")
					.execute(Tuple.of(player), userAr -> {
						if (userAr.failed()) {
							logger.warn("User lookup für Endergebnis fehlgeschlagen: {}", userAr.cause().getMessage());
							return;
						}

						Row userRow = userAr.result().iterator().hasNext() ? userAr.result().iterator().next() : null;
						if (userRow == null) {
							return;
						}

						Long userId = userRow.getLong("id");
						double totalPoints = currentGame.getPlayerScores().getOrDefault(player, 0.0d);

						db.preparedQuery("""
							INSERT INTO game_session_results (game_session_id, user_id, total_points, total_response_time_ms, correct_count, answered_count)
							VALUES (?, ?, ?,
							  (SELECT COALESCE(SUM(response_time_ms), 0) FROM game_answers WHERE game_session_id = ? AND user_id = ?),
							  (SELECT COUNT(*) FROM game_answers WHERE game_session_id = ? AND user_id = ? AND is_correct = 1),
							  (SELECT COUNT(*) FROM game_answers WHERE game_session_id = ? AND user_id = ?)
							)
							ON DUPLICATE KEY UPDATE
							  total_points = VALUES(total_points),
							  total_response_time_ms = VALUES(total_response_time_ms),
							  correct_count = VALUES(correct_count),
							  answered_count = VALUES(answered_count),
							  computed_at = CURRENT_TIMESTAMP
							""")
							.execute(Tuple.of(
									currentGame.getGameSessionId(), userId, totalPoints,
									currentGame.getGameSessionId(), userId,
									currentGame.getGameSessionId(), userId,
									currentGame.getGameSessionId(), userId
							), resultAr -> {
								if (resultAr.failed()) {
									logger.warn("game_session_results Speichern fehlgeschlagen: {}", resultAr.cause().getMessage());
									return;
								}

								db.preparedQuery("""
									INSERT INTO highscores (round_length, user_id, game_session_id, total_points, total_response_time_ms)
									VALUES (?, ?, ?, ?,
									  (SELECT COALESCE(SUM(response_time_ms), 0) FROM game_answers WHERE game_session_id = ? AND user_id = ?)
									)
									""")
									.execute(Tuple.of(
											currentGame.getRoundLength(),
											userId,
											currentGame.getGameSessionId(),
											totalPoints,
											currentGame.getGameSessionId(),
											userId
									), highscoreAr -> {
										if (highscoreAr.failed()) {
											logger.warn("highscore Speichern fehlgeschlagen: {}", highscoreAr.cause().getMessage());
										}
									});
							});
					});
		}
	}
	// Diese Methode speichert die Antwort eines Spielers in der DB, damit sie später für die Auswertung und Highscore-Berechnung verwendet werden kann.
	private void persistAnswer(String username, AnswerSubmission submission) {
		if (currentGame == null || currentGame.getCurrentQuestion() == null || submission == null) {
			return;
		}

		db.preparedQuery("SELECT id FROM users WHERE username = ?")
				.execute(Tuple.of(username), userAr -> {
					if (userAr.failed()) {
						logger.warn("User lookup für Punkte konnte nicht ausgeführt werden: {}", userAr.cause().getMessage());
						return;
					}

					Row userRow = userAr.result().iterator().hasNext() ? userAr.result().iterator().next() : null;
					if (userRow == null) {
						return;
					}

					Long userId = userRow.getLong("id");
					db.preparedQuery("""
						INSERT INTO game_answers (game_session_id, user_id, question_id, answered_option, response_time_ms, time_bucket, is_correct, points_awarded)
						VALUES (?, ?, ?, ?, ?, ?, ?, ?)
						ON DUPLICATE KEY UPDATE
						  answered_option = VALUES(answered_option),
						  response_time_ms = VALUES(response_time_ms),
						  time_bucket = VALUES(time_bucket),
						  is_correct = VALUES(is_correct),
						  points_awarded = VALUES(points_awarded)
						""")
							.execute(Tuple.of(
									currentGame.getGameSessionId(),
									userId,
									currentGame.getCurrentQuestion().getId(),
									submission.selectedOption,
									submission.responseTimeMs,
									submission.timeBucket,
									submission.correct ? 1 : 0,
									submission.pointsAwarded
							), insertAr -> {
								if (insertAr.failed()) {
									logger.warn("Antwort konnte nicht gespeichert werden: {}", insertAr.cause().getMessage());
								}
							});
				});
	}
}

	