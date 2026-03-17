package com.example.player;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import io.vertx.core.Vertx;
import io.vertx.core.eventbus.EventBus;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.web.RoutingContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
public class PlayerService {
    private final PlayerRepository repository;
    private final EventBus eventBus;
    private final Vertx vertx;
    private static final Logger logger = LoggerFactory.getLogger(PlayerService.class);

    public PlayerService(Vertx vertx, PlayerRepository repository) {
        this.repository = repository;
        this.eventBus = vertx.eventBus();
        this.vertx = vertx;
    }

    public void registerController(RoutingContext ctx) {
        repository.registerController(ctx);
    }
    public void rfidLogin(RoutingContext ctx) {
        repository.rfidLogin(ctx);
    }

    public void heartbeat(RoutingContext ctx) {
        repository.updateHeartbeat(ctx);
    }
    public void bindController(RoutingContext ctx) {
        repository.bindController(ctx);
    }

    public void getControllers(RoutingContext ctx) {
        repository.getControllers(ctx);
    }
    public void updateHeartbeatByControllerId(String controllerId) {
        repository.updateHeartbeatByControllerId(controllerId);
    }
    public void registerControllerFromMqtt(String controllerId, String controllerType) {
        repository.registerControllerFromMqtt(controllerId, controllerType);
    }
    public void checkOfflineControllers() {
        repository.checkOfflineControllers();
    }


}
