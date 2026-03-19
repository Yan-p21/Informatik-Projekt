package com.example.game;

import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class GameModel {
    public enum GameState {
		LOBBY,
		COUNTDOWN,
		QUESTION,
		EVALUATION,
		END,
		ABORTED  // Spiel wurde vorzeitig abgebrochen (z.B. alle Spieler disconnected)
	}

	// Eindeutige ID der Session in der Datenbank
	private Long gameSessionId;

	// Aktueller Zustand der State-Machine
	private GameState state;

	// Anzahl der Fragen: "Q5", "Q10" oder "Q20"
	private String roundLength;

	// Benutzernamen der Spieler, die beim Start dabei waren
	private List<String> players;

	// Aktuelle Frage (wird in Teil 3 gesetzt)
	private Question currentQuestion;

	// Index der aktuellen Frage, startet bei -1 solange noch keine aktiv ist
	private int currentQuestionIndex = -1;

	// Frage-Statusdaten für Teil 4
	private long questionStartedAtEpochMs;
	private int questionDurationSeconds = 30;
	private int answersReceived;
	private String lastCorrectOption;
	private Map<String, Double> playerScores = new LinkedHashMap<>();
	private Map<String, EvaluationResult> lastQuestionResults = new LinkedHashMap<>();

    public GameModel(Long gameSessionId, String roundLength, List<String> players) {
		this.gameSessionId = gameSessionId;
		this.roundLength = roundLength;
		this.players = players == null ? new ArrayList<>() : new ArrayList<>(players);
		this.state = GameState.LOBBY; // Startzustand
		this.players.forEach(player -> this.playerScores.put(player, 0.0d));
	}
    public static class Question {
		private Long id;
		private String questionText;
		private String category;
		private String difficulty;
		private String correctOption;
		private Map<String, String> options = new LinkedHashMap<>();

		public JsonObject toJson(boolean includeCorrectOption) {
			JsonObject optionsJson = new JsonObject();
			options.forEach(optionsJson::put);

			JsonObject json = new JsonObject()
					.put("id", id)
					.put("questionText", questionText)
					.put("category", category)
					.put("difficulty", difficulty)
					.put("options", optionsJson);

			if (includeCorrectOption) {
				json.put("correctOption", correctOption);
			}

			return json;
		}

		public Long getId() {
			return id;
		}

		public void setId(Long id) {
			this.id = id;
		}

		public String getQuestionText() {
			return questionText;
		}

		public void setQuestionText(String questionText) {
			this.questionText = questionText;
		}

		public String getDifficulty() {
			return difficulty;
		}

		public String getCategory() {
			return category;
		}

		public void setCategory(String category) {
			this.category = category;
		}

		public void setDifficulty(String difficulty) {
			this.difficulty = difficulty;
		}

		public String getCorrectOption() {
			return correctOption;
		}

		public void setCorrectOption(String correctOption) {
			this.correctOption = correctOption;
		}

		public Map<String, String> getOptions() {
			return options;
		}
	}
    // --- Getter und Setter ---

	public Long getGameSessionId() {
		return gameSessionId;
	}

	public void setGameSessionId(Long gameSessionId) {
		this.gameSessionId = gameSessionId;
	}

	public GameState getState() {
		return state;
	}

	/** Wechselt den State – z.B. setState(GameState.COUNTDOWN) */
	public void setState(GameState state) {
		this.state = state;
	}

	public String getRoundLength() {
		return roundLength;
	}

	public void setRoundLength(String roundLength) {
		this.roundLength = roundLength;
	}

	public List<String> getPlayers() {
		return players;
	}

	public void setPlayers(List<String> players) {
		this.players = players == null ? new ArrayList<>() : new ArrayList<>(players);
		this.playerScores = new LinkedHashMap<>();
		this.players.forEach(player -> this.playerScores.put(player, 0.0d));
	}

	public Question getCurrentQuestion() {
		return currentQuestion;
	}

	public void setCurrentQuestion(Question currentQuestion) {
		this.currentQuestion = currentQuestion;
	}

	public int getCurrentQuestionIndex() {
		return currentQuestionIndex;
	}

	public void setCurrentQuestionIndex(int currentQuestionIndex) {
		this.currentQuestionIndex = currentQuestionIndex;
	}

	public long getQuestionStartedAtEpochMs() {
		return questionStartedAtEpochMs;
	}

	public void setQuestionStartedAtEpochMs(long questionStartedAtEpochMs) {
		this.questionStartedAtEpochMs = questionStartedAtEpochMs;
	}

	public int getQuestionDurationSeconds() {
		return questionDurationSeconds;
	}

	public void setQuestionDurationSeconds(int questionDurationSeconds) {
		this.questionDurationSeconds = questionDurationSeconds;
	}

	public int getAnswersReceived() {
		return answersReceived;
	}

	public void setAnswersReceived(int answersReceived) {
		this.answersReceived = answersReceived;
	}

	public String getLastCorrectOption() {
		return lastCorrectOption;
	}

	public void setLastCorrectOption(String lastCorrectOption) {
		this.lastCorrectOption = lastCorrectOption;
	}

	public Map<String, Double> getPlayerScores() {
		return playerScores;
	}

	public void setPlayerScores(Map<String, Double> playerScores) {
		this.playerScores = playerScores == null ? new LinkedHashMap<>() : new LinkedHashMap<>(playerScores);
	}

	public Map<String, EvaluationResult> getLastQuestionResults() {
		return lastQuestionResults;
	}

	public void setLastQuestionResults(Map<String, EvaluationResult> lastQuestionResults) {
		this.lastQuestionResults = lastQuestionResults == null ? new LinkedHashMap<>() : new LinkedHashMap<>(lastQuestionResults);
	}
    //die Brücke zwischen Backend und UI: Alle relevanten Daten des GameModel werden in ein JsonObject umgewandelt, das dann an die UI gesendet werden kann.
    public JsonObject toJson() {
		JsonObject playerScoresJson = new JsonObject();
		playerScores.forEach(playerScoresJson::put);

		JsonObject json = new JsonObject()
				.put("gameSessionId", gameSessionId)
				.put("state", state.name())
				.put("roundLength", roundLength)
				.put("players", new JsonArray(players))
				.put("currentQuestionIndex", currentQuestionIndex)
				.put("answersReceived", answersReceived)
				.put("playerScores", playerScoresJson);

		if (currentQuestion != null) {
			json.put("currentQuestion", currentQuestion.toJson(false));
		}

		if (state == GameState.QUESTION) {
			json.put("questionStartedAtEpochMs", questionStartedAtEpochMs)
					.put("questionDurationSeconds", questionDurationSeconds);
		}

		if (state == GameState.EVALUATION) {
			JsonArray resultArray = new JsonArray();
			lastQuestionResults.values().forEach(result -> resultArray.add(result.toJson()));
			json.put("evaluation", new JsonObject()
					.put("correctOption", lastCorrectOption)
					.put("answersReceived", answersReceived)
					.put("results", resultArray));
		}

		if (state == GameState.END) {
			JsonArray finalResults = new JsonArray();
			playerScores.forEach((player, score) -> finalResults.add(new JsonObject()
					.put("username", player)
					.put("totalPoints", score)));
			json.put("finalResults", finalResults);
		}

		return json;
	}
    //true, wenn der Spieler entfernt wurde; false wenn er nicht in der Liste war
    public boolean removeActivePlayer(String username) {
		return this.players.remove(username);
	}
    // --- Innere Klasse für die Auswertungsergebnisse einer Frage ---
    public static class EvaluationResult {
		private String username;
		private String selectedOption;
		private boolean correct;
		private double pointsAwarded;
		private double totalPoints;
		private long responseTimeMs;
		private String timeBucket;

		public JsonObject toJson() {
			return new JsonObject()
					.put("username", username)
					.put("selectedOption", selectedOption)
					.put("correct", correct)
					.put("pointsAwarded", pointsAwarded)
					.put("totalPoints", totalPoints)
					.put("responseTimeMs", responseTimeMs)
					.put("timeBucket", timeBucket);
		}

		public String getUsername() {
			return username;
		}

		public void setUsername(String username) {
			this.username = username;
		}

		public String getSelectedOption() {
			return selectedOption;
		}

		public void setSelectedOption(String selectedOption) {
			this.selectedOption = selectedOption;
		}

		public boolean isCorrect() {
			return correct;
		}

		public void setCorrect(boolean correct) {
			this.correct = correct;
		}

		public double getPointsAwarded() {
			return pointsAwarded;
		}

		public void setPointsAwarded(double pointsAwarded) {
			this.pointsAwarded = pointsAwarded;
		}

		public double getTotalPoints() {
			return totalPoints;
		}

		public void setTotalPoints(double totalPoints) {
			this.totalPoints = totalPoints;
		}

		public long getResponseTimeMs() {
			return responseTimeMs;
		}

		public void setResponseTimeMs(long responseTimeMs) {
			this.responseTimeMs = responseTimeMs;
		}

		public String getTimeBucket() {
			return timeBucket;
		}

		public void setTimeBucket(String timeBucket) {
			this.timeBucket = timeBucket;
		}
	}



}

	




