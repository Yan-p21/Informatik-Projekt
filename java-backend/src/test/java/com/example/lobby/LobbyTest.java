package com.example.lobby;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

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

        lobby.addPlayer("alice", "ctrl-1");
        lobby.addPlayer("bob", "ctrl-2");
        lobby.setPlayerReady("alice", true);
        lobby.markPlayerDisconnected("bob");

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

    @Test
    void countdown_publishesGameStart_whenAllActivePlayersReady() throws Exception {
        vertx = Vertx.vertx();
        Lobby lobby = new Lobby(vertx, vertx.eventBus());
        CountDownLatch gameStartLatch = new CountDownLatch(1);

        vertx.eventBus().consumer("game.start", msg -> gameStartLatch.countDown());

        lobby.addPlayer("alice", "ctrl-1");
        assertTrue(lobby.setPlayerReady("alice", true));

        assertTrue(gameStartLatch.await(4, TimeUnit.SECONDS));
    }

    @Test
    void countdown_isCanceled_whenAPlayerBecomesNotReady() throws Exception {
        vertx = Vertx.vertx();
        Lobby lobby = new Lobby(vertx, vertx.eventBus());
        CountDownLatch gameStartLatch = new CountDownLatch(1);

        vertx.eventBus().consumer("game.start", msg -> gameStartLatch.countDown());

        lobby.addPlayer("alice", "ctrl-1");
        lobby.addPlayer("bob", "ctrl-2");
        assertTrue(lobby.setPlayerReady("alice", true));
        assertTrue(lobby.setPlayerReady("bob", true));

        Thread.sleep(1200);
        assertTrue(lobby.setPlayerReady("alice", false));

        assertFalse(gameStartLatch.await(3, TimeUnit.SECONDS));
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
