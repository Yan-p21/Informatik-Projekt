package com.example.lobby;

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
    public boolean addPlayer(String username, String controllerId) {
        if (!lobby.containsKey(username) && lobby.size() >= MAX_PLAYERS) {
            return false;
        }

        com.example.player.PlayerState state =
                lobby.computeIfAbsent(username, u -> new com.example.player.PlayerState(u, controllerId));
        state.setControllerId(controllerId);
        state.setConnected(true);
        // Lobby-Join Event für EventBus/MQTT-Weiterleitung publizieren.
        eventBus.publish("lobby.join", toJson(state));
        logger.info("Player {} joined with controller {}", username, controllerId);
        // joining player starts out not ready; reevaluate countdown in case
        // everybody else was already ready
        checkReadyCountdown(); // reevaluate countdown whenever lobby composition changes
        return true;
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
        checkReadyCountdown(); // reevaluate countdown whenever ready status changes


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
        checkReadyCountdown(); // reevaluate countdown if any disconnections occurred
        return true;
    }

    // get a list of all currently connected players' controller IDs
    public List<String> getConnectedControllerIds() {
        return lobby.values().stream()
                .filter(com.example.player.PlayerState::isConnected)
                .map(com.example.player.PlayerState::getControllerId)
                .filter(id -> id != null && !id.isBlank())
                .distinct()
                .toList();
    }

    // get the username of the player connected with a specific controllerId, or null if none
    public String getConnectedUsernameByControllerId(String controllerId) {
        if (controllerId == null || controllerId.isBlank()) {
            return null;
        }

        return lobby.values().stream()
                .filter(com.example.player.PlayerState::isConnected)
                .filter(state -> controllerId.equals(state.getControllerId()))
                .map(com.example.player.PlayerState::getUsername)
                .findFirst()
                .orElse(null);
    }

    // get a list of all currently connected players' usernames
    public List<String> getActivePlayerUsernames() {
        return lobby.values().stream()
                .filter(com.example.player.PlayerState::isConnected)
                .map(com.example.player.PlayerState::getUsername)
                .filter(name -> name != null && !name.isBlank())
                .distinct()
                .toList();
    }

    // mark multiple controllers as disconnected and update their player states accordingly
    public int markDisconnectedControllers(List<String> controllerIds) {
        if (controllerIds == null || controllerIds.isEmpty()) {
            return 0;
        }

        Set<String> ids = controllerIds.stream().collect(Collectors.toSet());
        int changed = 0;

        for (com.example.player.PlayerState state : lobby.values()) {
            if (state.getControllerId() != null && ids.contains(state.getControllerId()) && state.isConnected()) {
                state.setConnected(false);
                state.setReady(false);
                changed++;
                eventBus.publish("lobby.player.disconnected", toJson(state));
            }
        }

        if (changed > 0) {
            checkReadyCountdown(); // reevaluate countdown if any disconnections occurred
        }
        return changed;
    }

    private long readyCountdownTimerId = -1; // -1 means no countdown active

    // check if all active players are ready and start/cancel countdown accordingly
    private void checkReadyCountdown() {
        boolean allReady = areAllActivePlayersReady();
        if (allReady) {
            if (readyCountdownTimerId < 0) {
                logger.info("all active players ready, starting 3s countdown");
                eventBus.publish("lobby.countdown.start", "");
                readyCountdownTimerId = vertx.setTimer(3000, id -> {
                    logger.info("countdown finished, signalling game start");
                    eventBus.publish("lobby.countdown.finished", "");
                    eventBus.publish("game.start", new JsonObject().put("source", "lobby.countdown"));
                    readyCountdownTimerId = -1;
                });
            }
        } else {
            if (readyCountdownTimerId >= 0) {
                logger.info("not all ready anymore, cancelling countdown");
                vertx.cancelTimer(readyCountdownTimerId);
                readyCountdownTimerId = -1;
                eventBus.publish("lobby.countdown.cancel", "");
            }
        }
    }

    // check if all currently connected players are marked as ready
    public boolean areAllActivePlayersReady() {
        long activeCount = lobby.values().stream()
                .filter(com.example.player.PlayerState::isConnected)
                .count();

        // Wichtig: Bei 0 aktiven Spielern darf kein Countdown starten.
        if (activeCount == 0) {
            return false;
        }

        return lobby.values().stream()
                .filter(com.example.player.PlayerState::isConnected)
                .allMatch(com.example.player.PlayerState::isReady);
    }
}

