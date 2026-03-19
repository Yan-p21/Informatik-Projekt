package com.example.highscore;

import com.example.http.HttpController;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;

public class HighscoreController implements HttpController {

    private final HighscoreService highscoreService;

	public HighscoreController(HighscoreService highscoreService) {
		this.highscoreService = highscoreService;
	}

	@Override
	public void registerRoutes(Router router) {
		router.get("/api/highscores/:mode").handler(this::handleGetHighscores);
	}

	private void handleGetHighscores(RoutingContext ctx) {
		String mode = ctx.pathParam("mode");

		highscoreService.getTopHighscores(mode,
				rows -> {
					JsonArray items = new JsonArray();
					rows.forEach(items::add);

					ctx.response()
							.setStatusCode(200)
							.putHeader("content-type", "application/json")
							.end(new JsonObject()
									.put("mode", mode)
									.put("count", rows.size())
									.put("items", items)
									.encode());
				},
				err -> {
					int status = err instanceof IllegalArgumentException ? 400 : 500;
					ctx.response()
							.setStatusCode(status)
							.putHeader("content-type", "application/json")
							.end(new JsonObject().put("error", err.getMessage()).encode());
				}
		);
	}

}
