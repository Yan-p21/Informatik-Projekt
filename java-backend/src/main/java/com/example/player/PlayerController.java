package com.example.player;
import com.example.http.HttpController;

import io.vertx.core.Vertx;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;


public class PlayerController implements HttpController {
    private final PlayerService service;

    public PlayerController(Vertx vertx, PlayerService service) {
        this.service = service;
    }
    @Override
    public void registerRoutes(Router router) {
        router.post("/api/controller/register").handler(this::handleRegisterController);
         router.post("/api/controller/rfid-login").handler(this::handleControllerRfidLogin);
         router.post("/api/player/heartbeat").handler(this::handleHeartbeat);
    }

     private void handleRegisterController(RoutingContext ctx) {
        service.registerController(ctx);
    }

    private void handleControllerRfidLogin(RoutingContext ctx) {
        service.rfidLogin(ctx);
    }
     private void handleHeartbeat(RoutingContext ctx) {
        service.heartbeat(ctx);
    }
}  

