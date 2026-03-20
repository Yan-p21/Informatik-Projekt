package com.example.mqtt;

import io.vertx.core.json.JsonArray;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.netty.handler.codec.mqtt.MqttQoS;
import io.vertx.core.json.JsonObject;
import io.vertx.mqtt.MqttClient;

public class MqttService {

    private final MqttClient mqttClient;

    private static final Logger logger = LoggerFactory.getLogger(MqttService.class);

    final String mqttMessagePrefix = System.getenv("MQTT_MESSAGE_PREFIX") != null ? System.getenv("MQTT_MESSAGE_PREFIX") : "group-40/";

    public MqttService(MqttClient mqttClient) {
        this.mqttClient = mqttClient;
    }

    public void publishGameStart() {
        JsonObject data = new JsonObject().put("action", "start");
        mqttClient.publish(mqttMessagePrefix + "game/start", data.toBuffer(), MqttQoS.AT_MOST_ONCE, false, false);
        mqttClient.publish(mqttMessagePrefix + "game/state", new JsonObject().put("state", "COUNTDOWN").toBuffer(), MqttQoS.AT_MOST_ONCE, false, false);
        logger.info("📡 MQTT published game start: {}", data);
    }

    public void publishGameStop() {
        JsonObject data = new JsonObject().put("action", "stop");
        mqttClient.publish(mqttMessagePrefix + "game/stop", data.toBuffer(), MqttQoS.AT_MOST_ONCE, false, false);
        mqttClient.publish(mqttMessagePrefix + "game/state", new JsonObject().put("state", "END").toBuffer(), MqttQoS.AT_MOST_ONCE, false, false);
        logger.info("📡 MQTT published game stop: {}", data);
    }

    public void publishObjectCreated(String name) {
        JsonObject data = new JsonObject().put("name", name);
        mqttClient.publish(mqttMessagePrefix + "game/object/created", data.toBuffer(), MqttQoS.AT_MOST_ONCE, false, false);
        logger.info("📡 MQTT published object created: {}", data);
    }

    public void publishDemoMessage(String message) {
        JsonObject data = new JsonObject().put("message", message);
        mqttClient.publish(mqttMessagePrefix + "demo/message", data.toBuffer(), MqttQoS.AT_MOST_ONCE, false, false);
        logger.info("📡 MQTT published demo message: {}", data);
    }

    //Publiziert einen Pre-Question-Ping, um aktive Controller in der Lobby zu ermitteln, bevor eine neue Frage gestartet wird.
    public void publishPreQuestionPing(JsonObject payload) {
        JsonObject data = payload == null ? new JsonObject() : payload.copy();
        mqttClient.publish(mqttMessagePrefix + "game/pre-question-ping", data.toBuffer(), MqttQoS.AT_MOST_ONCE, false, false);

        JsonArray controllerIds = data.getJsonArray("controllerIds", new JsonArray());
        for (int i = 0; i < controllerIds.size(); i++) {
            String controllerId = controllerIds.getString(i);
            if (controllerId == null || controllerId.isBlank()) {
                continue;
            }
            mqttClient.publish(
                    mqttMessagePrefix + "controller/" + controllerId + "/ping",
                    data.toBuffer(),
                    MqttQoS.AT_MOST_ONCE,
                    false,
                    false
            );
        }
        logger.info("📡 MQTT published pre-question ping: {}", data);
    }

    //publiziert strukturierte Spieleevents auf einen dedizierten MQTT-Topic-Stream.
    public void publishGameEvent(JsonObject payload) {
        JsonObject data = payload == null ? new JsonObject() : payload.copy();
        String eventName = data.getString("event", "unknown");
        mqttClient.publish(mqttMessagePrefix + "game/events/" + eventName, data.toBuffer(), MqttQoS.AT_MOST_ONCE, false, false);

        JsonObject eventData = data.getJsonObject("data", new JsonObject());
        String state = eventData.getString("state");
        if (state != null && !state.isBlank()) {
            mqttClient.publish(
                    mqttMessagePrefix + "game/state",
                    new JsonObject().put("state", state).put("event", eventName).toBuffer(),
                    MqttQoS.AT_MOST_ONCE,
                    false,
                    false
            );
        }

        if ("question_started".equals(eventName)) {
            mqttClient.publish(mqttMessagePrefix + "game/question", eventData.toBuffer(), MqttQoS.AT_MOST_ONCE, false, false);
        }

        if ("answer_received".equals(eventName)) {
            String username = eventData.getString("username");
            if (username != null && !username.isBlank()) {
                mqttClient.publish(
                        mqttMessagePrefix + "player/" + username + "/result",
                        eventData.toBuffer(),
                        MqttQoS.AT_MOST_ONCE,
                        false,
                        false
                );
            }
        }
        logger.info("📡 MQTT published game event '{}': {}", eventName, data);
    }

    //Publiziert Lobby-Events auf einen dedizierten MQTT-Topic-Stream.
    public void publishLobbyEvent(String eventName, JsonObject payload) {
        JsonObject data = payload == null ? new JsonObject() : payload.copy();
        data.put("event", eventName);
        mqttClient.publish(mqttMessagePrefix + "lobby/events/" + eventName, data.toBuffer(), MqttQoS.AT_MOST_ONCE, false, false);
        logger.info("📡 MQTT published lobby event '{}': {}", eventName, data);
    }

    public void publishPlayerReady(String playerId, boolean ready, JsonObject payload) {
        if (playerId == null || playerId.isBlank()) {
            return;
        }

        JsonObject data = payload == null ? new JsonObject() : payload.copy();
        data.put("ready", ready);
        mqttClient.publish(
                mqttMessagePrefix + "player/" + playerId + "/ready",
                data.toBuffer(),
                MqttQoS.AT_MOST_ONCE,
                false,
                false
        );
    }

    public void publishPlayerStatus(String playerId, JsonObject payload) {
        if (playerId == null || playerId.isBlank()) {
            return;
        }

        JsonObject data = payload == null ? new JsonObject() : payload.copy();
        mqttClient.publish(
                mqttMessagePrefix + "player/" + playerId + "/status",
                data.toBuffer(),
                MqttQoS.AT_MOST_ONCE,
                false,
                false
        );
    }
}
