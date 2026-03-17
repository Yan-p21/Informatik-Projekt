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
         router.post("/api/controller/bind").handler(this::handleBindController);
         router.get("/api/controllers").handler(this::handleGetControllers);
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
    private void handleBindController(RoutingContext ctx) {
        service.bindController(ctx);
    }
    private void handleGetControllers(RoutingContext ctx) {
        service.getControllers(ctx);
    }
     
}  

