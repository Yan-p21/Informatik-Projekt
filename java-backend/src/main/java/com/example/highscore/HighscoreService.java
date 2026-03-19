package com.example.highscore;

import io.vertx.core.Handler;
import io.vertx.core.json.JsonObject;

import java.util.List;


public class HighscoreService {

    private final HighscoreRepository repository;

	public HighscoreService(HighscoreRepository repository) {
		this.repository = repository;
	}

    // Gibt die Highscores für einen Modus zurück.
    // roundLength muss Q5, Q10 oder Q20 sein, sonst wird onError mit IllegalArgumentException aufgerufen.
    public void getTopHighscores(
			String roundLength,
			Handler<List<JsonObject>> onSuccess,
			Handler<Throwable> onError
	) {
		if (roundLength == null || !List.of("Q5", "Q10", "Q20").contains(roundLength)) {
			onError.handle(new IllegalArgumentException("roundLength(mode) muss Q5, Q10 oder Q20 sein"));
			return;
		}
		repository.fetchTopByRoundLength(roundLength, onSuccess, onError);
	}

    
}
