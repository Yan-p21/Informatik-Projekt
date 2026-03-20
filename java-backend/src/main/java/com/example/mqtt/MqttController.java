package com.example.mqtt;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.eventbus.EventBus;
import io.vertx.core.json.JsonObject;
import io.vertx.mqtt.MqttClient;

public class MqttController {

    private static final Logger logger = LoggerFactory.getLogger(MqttController.class);
    private final MqttService mqttService;
    private final MqttClient mqttClient;
    private final EventBus eventBus;

    final String mqttMessagePrefix = System.getenv("MQTT_MESSAGE_PREFIX") != null ? System.getenv("MQTT_MESSAGE_PREFIX") : "group-40/";

    public MqttController(MqttClient mqttClient, Vertx vertx) {
        this.mqttClient = mqttClient;
        this.mqttService = new MqttService(mqttClient);
        this.eventBus = vertx.eventBus();
    }

    /* EVENTS empfangen und verarbeiten */
    public void registerEventBusConsumers() {
        this.eventBus.consumer("game.start", msg -> {
            logger.info("Message received via EventBus: 'game.start'");
            mqttService.publishGameStart();
        });

        this.eventBus.consumer("game.stop", msg -> {
            logger.info("Message received via EventBus: 'game.stop'");
            mqttService.publishGameStop();
        });

        this.eventBus.consumer("object.created", msg -> {
            logger.info("Message received via EventBus: 'object.created'");
            mqttService.publishObjectCreated(msg.body().toString());
        });
        this.eventBus.consumer("mqtt.demo.message", msg -> {
            logger.info("Message received via EventBus: 'mqtt.message'");
            mqttService.publishDemoMessage(msg.body().toString());
        });

        // Punkt 2: Pre-Question-Ping – Vor Start einer neuen Frage pingt der GameService aktive Controller in der Lobby an, um deren Bereitschaft zu ermitteln.
        this.eventBus.consumer("lobby.pre-question-ping", msg -> {
            logger.info("Message received via EventBus: 'lobby.pre-question-ping'");
            Object body = msg.body();
            JsonObject payload = body instanceof JsonObject ? (JsonObject) body : new JsonObject().put("message", String.valueOf(body));
            mqttService.publishPreQuestionPing(payload);
        });

        // Spielfluss-Events aus dem GameService zentral nach MQTT spiegeln.
        this.eventBus.consumer("game.event", msg -> {
            Object body = msg.body();
            JsonObject payload = body instanceof JsonObject ? (JsonObject) body : new JsonObject().put("message", String.valueOf(body));
            mqttService.publishGameEvent(payload);
        });

        // Lobby-Events (join/ready/leave/disconnect/countdown) nach MQTT spiegeln.
        registerLobbyEventForwarder("lobby.join", "join");
        registerLobbyEventForwarder("lobby.ready", "ready");
        registerLobbyEventForwarder("lobby.leave", "leave");
        registerLobbyEventForwarder("lobby.player.disconnected", "player_disconnected");
        registerLobbyEventForwarder("lobby.countdown.start", "countdown_start");
        registerLobbyEventForwarder("lobby.countdown.cancel", "countdown_cancel");
        registerLobbyEventForwarder("lobby.countdown.finished", "countdown_finished");
    }

    private void registerLobbyEventForwarder(String eventBusAddress, String mqttEventName) {
        this.eventBus.consumer(eventBusAddress, msg -> {
            Object body = msg.body();
            JsonObject payload = body instanceof JsonObject
                    ? (JsonObject) body
                    : new JsonObject().put("message", String.valueOf(body));
            mqttService.publishLobbyEvent(mqttEventName, payload);

            String username = payload.getString("username");
            if (username != null && !username.isBlank()) {
                mqttService.publishPlayerStatus(username, payload);
                if ("ready".equals(mqttEventName)) {
                    mqttService.publishPlayerReady(username, payload.getBoolean("ready", false), payload);
                }
            }
        });
    }

    public void registerMqttConsumers() {

        mqttClient.publishHandler(message -> {

            Buffer payload = message.payload();
            String topic = message.topicName();

            logger.info("Message received via Mqtt. Topic: {}, Payload: {}", topic, payload);

            if (topic.equals(mqttMessagePrefix + "demo/hello_world")) {
                this.eventBus.publish("mqtt.demo.message", payload);

            } else if (topic.equals(mqttMessagePrefix + "output")) {
                logger.info("Output message received: {}", payload.toString());

            // Punkt 3: MQTT-Rückkanal – Hardware-Controller sendet Spieler-Antwort.
            // Erwartetes JSON-Payload: { "username": "...", "answer": "A"|"B"|"C"|"D" }
            // Der GameService verarbeitet die Antwort über den EventBus.
            } else if (topic.equals(mqttMessagePrefix + "game/answer")) {
                try {
                    JsonObject answerPayload = new JsonObject(payload.toString());
                    logger.info("MQTT game/answer empfangen: user={}, answer={}",
                            answerPayload.getString("username"),
                            answerPayload.getString("answer"));
                    // Weiterleitung an MainVerticle-Consumer, der submitAnswer() aufruft.
                    this.eventBus.publish("game.mqtt.answer", answerPayload);
                } catch (Exception e) {
                    logger.warn("Ungültiges JSON in game/answer: {}", e.getMessage());
                }

            // Proposal-compatible answer topic: player/{playerId}/answer
            } else if (topic.startsWith(mqttMessagePrefix + "player/") && topic.endsWith("/answer")) {
                try {
                    JsonObject answerPayload = new JsonObject(payload.toString());
                    String playerIdFromTopic = extractPathPart(topic, 1);
                    String username = answerPayload.getString("username", playerIdFromTopic);
                    String answer = answerPayload.getString("selectedOption", answerPayload.getString("answer"));

                    JsonObject normalizedPayload = new JsonObject()
                            .put("username", username)
                            .put("answer", answer)
                            .put("questionId", answerPayload.getValue("questionId"))
                            .put("timestamp", answerPayload.getValue("timestamp"));

                    this.eventBus.publish("game.mqtt.answer", normalizedPayload);
                } catch (Exception e) {
                    logger.warn("Ungültiges JSON in player/{{id}}/answer: {}", e.getMessage());
                }

            // Proposal-compatible ready topic: player/{playerId}/ready
            } else if (topic.startsWith(mqttMessagePrefix + "player/") && topic.endsWith("/ready")) {
                try {
                    JsonObject readyPayload = new JsonObject(payload.toString());
                    String playerIdFromTopic = extractPathPart(topic, 1);
                    String username = readyPayload.getString("username", playerIdFromTopic);
                    boolean ready = readyPayload.getBoolean("ready", false);

                    JsonObject normalizedPayload = new JsonObject()
                            .put("controllerId", playerIdFromTopic)
                            .put("username", username)
                            .put("ready", ready)
                            .put("timestamp", readyPayload.getValue("timestamp"));

                    this.eventBus.publish("lobby.mqtt.ready", normalizedPayload);
                } catch (Exception e) {
                    logger.warn("Ungültiges JSON in player/{{id}}/ready: {}", e.getMessage());
                }

            // Pre-Question-Ping Response: Controller antwortet auf Ping
            // Erwartetes JSON-Payload: { "username": "..." }
            } else if (topic.equals(mqttMessagePrefix + "game/pre-question-ping-response")) {
                try {
                    JsonObject responsePayload = new JsonObject(payload.toString());
                    String username = responsePayload.getString("username");
                    if (username != null && !username.isBlank()) {
                        logger.debug("Pre-question-ping response from: {}", username);
                        // Weiterleitung an GameService zum Tracking
                        this.eventBus.publish("game.pre-question-ping-response", responsePayload);
                    }
                } catch (Exception e) {
                    logger.warn("Ungültiges JSON in game/pre-question-ping-response: {}", e.getMessage());
                }

            // Proposal-compatible heartbeat pong: controller/{controllerId}/pong
            } else if (topic.startsWith(mqttMessagePrefix + "controller/") && topic.endsWith("/pong")) {
                try {
                    JsonObject pongPayload = new JsonObject(payload.toString());
                    String controllerId = extractPathPart(topic, 1);
                    JsonObject normalizedPayload = new JsonObject()
                            .put("controllerId", controllerId)
                            .put("username", pongPayload.getString("username"))
                            .put("requestId", pongPayload.getString("requestId"));
                    this.eventBus.publish("controller.mqtt.pong", normalizedPayload);
                } catch (Exception e) {
                    logger.warn("Ungültiges JSON in controller/{{id}}/pong: {}", e.getMessage());
                }

            // Proposal-compatible registration: controller/{controllerId}/register
            } else if (topic.startsWith(mqttMessagePrefix + "controller/") && topic.endsWith("/register")) {
                try {
                    JsonObject registerPayload = new JsonObject(payload.toString());
                    String controllerId = extractPathPart(topic, 1);
                    String controllerType = registerPayload.getString("controllerType", "HARDWARE");
                    JsonObject normalizedPayload = new JsonObject()
                            .put("controllerId", controllerId)
                            .put("controllerType", controllerType);
                    this.eventBus.publish("controller.mqtt.register", normalizedPayload);
                } catch (Exception e) {
                    logger.warn("Ungültiges JSON in controller/{{id}}/register: {}", e.getMessage());
                }

            } else {
                logger.info("Handler for topic: {} not implemented", topic);
            }

        }
        );

        // Alle relevanten eingehenden Topics abonnieren.
        mqttClient.subscribe(Map.of(
                mqttMessagePrefix + "demo/hello_world", 0,
                mqttMessagePrefix + "output", 0,
                // Punkt 3: Antworten vom Hardware-Controller via MQTT empfangen.
                mqttMessagePrefix + "game/answer", 0,
                // Pre-question-ping responses: Controllers antworten auf Ping
                mqttMessagePrefix + "game/pre-question-ping-response", 0,
                // Proposal-compatible topics
                mqttMessagePrefix + "player/+/answer", 0,
                mqttMessagePrefix + "player/+/ready", 0,
                mqttMessagePrefix + "controller/+/pong", 0,
                mqttMessagePrefix + "controller/+/register", 0
        ));

    }

    private String extractPathPart(String topic, int indexInPrefixlessPath) {
        String prefixless = topic.startsWith(mqttMessagePrefix) ? topic.substring(mqttMessagePrefix.length()) : topic;
        String[] parts = prefixless.split("/");
        if (indexInPrefixlessPath >= 0 && indexInPrefixlessPath < parts.length) {
            return parts[indexInPrefixlessPath];
        }
        return "";
    }
}
