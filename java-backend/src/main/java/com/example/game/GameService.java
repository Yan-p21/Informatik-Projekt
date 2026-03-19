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
   

}