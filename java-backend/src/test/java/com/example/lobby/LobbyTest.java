package com.example.lobby;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.example.player.PlayerState;

import io.vertx.core.Vertx;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;

class LobbyTest {

    private Vertx vertx;

    @AfterEach
    void tearDown() {
        if (vertx != null) {
            vertx.close();
        }
    }

    @Test
    void getLobbySnapshot_returnsEmptyArrayWhenLobbyIsEmpty() {
        vertx = Vertx.vertx();
        Lobby lobby = new Lobby(vertx, vertx.eventBus());

        JsonArray snapshot = lobby.getLobbySnapshot();

        assertEquals(0, snapshot.size());
    }

    @Test
    void getLobbySnapshot_returnsAllPlayersAsJson() throws Exception {
        vertx = Vertx.vertx();
        Lobby lobby = new Lobby(vertx, vertx.eventBus());

        PlayerState alice = new PlayerState("alice", "ctrl-1");
        alice.setReady(true);
        alice.setConnected(true);

        PlayerState bob = new PlayerState("bob", "ctrl-2");
        bob.setReady(false);
        bob.setConnected(false);

        lobby.addPlayer(alice);
        lobby.addPlayer(bob);

        JsonArray snapshot = lobby.getLobbySnapshot();

        assertEquals(2, snapshot.size());

        JsonObject aliceJson = findByUsername(snapshot, "alice");
        JsonObject bobJson = findByUsername(snapshot, "bob");

        assertEquals("ctrl-1", aliceJson.getString("controllerId"));
        assertTrue(aliceJson.getBoolean("ready"));
        assertTrue(aliceJson.getBoolean("connected"));

        assertEquals("ctrl-2", bobJson.getString("controllerId"));
        assertFalse(bobJson.getBoolean("ready"));
        assertFalse(bobJson.getBoolean("connected"));
    }

    private JsonObject findByUsername(JsonArray array, String username) {
        for (int i = 0; i < array.size(); i++) {
            JsonObject player = array.getJsonObject(i);
            if (username.equals(player.getString("username"))) {
                return player;
            }
        }
        throw new AssertionError("Player not found in snapshot: " + username);
    }
}
