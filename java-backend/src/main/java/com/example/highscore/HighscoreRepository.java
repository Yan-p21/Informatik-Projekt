package com.example.highscore;

import io.vertx.core.Handler;
import io.vertx.core.json.JsonObject;
import io.vertx.jdbcclient.JDBCPool;
import io.vertx.sqlclient.Row;
import io.vertx.sqlclient.Tuple;

import java.util.ArrayList;
import java.util.List;

public class HighscoreRepository {

    private final JDBCPool db;

	public HighscoreRepository(JDBCPool db) {
		this.db = db;
	}

    // Holt die Top-20-Highscores für einen bestimmten Modus (roundLength).
    // highscores werden nach total_points absteigend sortiert, bei Gleichstand entscheidet das Erstellungsdatum (ältere Highscores zuerst).
    public void fetchTopByRoundLength(String roundLength, Handler<List<JsonObject>> onSuccess, Handler<Throwable> onError) {
		db.preparedQuery("""
				SELECT h.id,
				       h.round_length,
				       h.total_points,
				       h.created_at,
				       h.game_session_id,
				       u.username,
				       u.display_name
				FROM highscores h
				JOIN users u ON u.id = h.user_id
				WHERE h.round_length = ?
				ORDER BY h.total_points DESC, h.created_at ASC
				LIMIT 20
				""")
				.execute(Tuple.of(roundLength), ar -> {
					if (ar.failed()) {
						onError.handle(ar.cause());
						return;
					}

					List<JsonObject> highscores = new ArrayList<>();
					for (Row row : ar.result()) {
						java.time.LocalDateTime createdAt = row.getLocalDateTime("created_at");
						highscores.add(new JsonObject()
								.put("id", row.getLong("id"))
								.put("roundLength", row.getString("round_length"))
								.put("username", row.getString("username"))
								.put("displayName", row.getString("display_name"))
								.put("totalPoints", row.getBigDecimal("total_points"))
								.put("gameSessionId", row.getLong("game_session_id"))
								.put("createdAt", createdAt == null ? null : createdAt.toString()));
					}

					onSuccess.handle(highscores);
				});
	}

}
