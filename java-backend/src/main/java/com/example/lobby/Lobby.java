package com.example.lobby;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.vertx.core.Vertx;
import io.vertx.core.eventbus.EventBus;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import com.example.game.GameStateManager;


public class Lobby {
    private static final Logger logger = LoggerFactory.getLogger(Lobby.class);
    private static final int MAX_PLAYERS = 99;

    // map username -> PlayerState (created below)
    private final Map<String, com.example.player.PlayerState> lobby = new ConcurrentHashMap<>();
    private final Vertx vertx;
    private final EventBus eventBus;

    public Lobby(Vertx vertx, EventBus eventBus) {
        this.vertx = vertx;
        this.eventBus = eventBus;
    }

    // get a snapshot of the current lobby state for API responses
    public JsonArray getLobbySnapshot() {
        JsonArray players = new JsonArray();
        for (com.example.player.PlayerState state : lobby.values()) {
            players.add(toJson(state));
        }
        return players;
    }
    
    // add a player to the lobby
    public void addPlayer(com.example.player.PlayerState state) {
        if (state == null || state.getUsername() == null || state.getUsername().isBlank()) {
            throw new IllegalArgumentException("PlayerState and username must not be null or blank");
        }
        lobby.put(state.getUsername(), state);
    }

    // convert a PlayerState to JSON for API responses
    private JsonObject toJson(com.example.player.PlayerState state) {
        return new JsonObject()
                .put("username", state.getUsername())
                .put("controllerId", state.getControllerId())
                .put("ready", state.isReady())
                .put("connected", state.isConnected());
    }

    // get the maximum number of players allowed in the lobby
    public int getMaxPlayers() {
        return MAX_PLAYERS;
    }

    // get the controllerId for a player, or null if they are not in the lobby
    public String getPlayerControllerId(String username) {
        com.example.player.PlayerState state = lobby.get(username);
        return state != null ? state.getControllerId() : null;
    }

    // check if a player is currently connected in the lobby
    public boolean isPlayerConnected(String username) {
        com.example.player.PlayerState state = lobby.get(username);
        return state != null && state.isConnected();
    }

    // set a player's ready status in the lobby
    public boolean setPlayerReady(String username, boolean ready) {
        com.example.player.PlayerState state = lobby.get(username);
        if (state == null) {
            return false; // player not in lobby
        }

        state.setReady(ready);
        // optional: publish change for listeners
        eventBus.publish("lobby.ready", toJson(state));

        return true;
    }

    // mark a player as disconnected in the lobby
     public boolean markPlayerDisconnected(String username) {
        com.example.player.PlayerState state = lobby.get(username);
        if (state == null) {
            return false;
        }
        state.setConnected(false);
        state.setReady(false);
        // publish leave event so listeners can react
        eventBus.publish("lobby.leave", toJson(state));
        return true;
    }
}

