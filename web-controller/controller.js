const controllerIdElement = document.getElementById('controllerId');
const playerNameElement = document.getElementById('playerName');
const playerStatusElement = document.getElementById('playerStatus');
const playerPointsElement = document.getElementById('playerPoints');
const readyToggleElement = document.getElementById('readyToggle');
const answerButtons = Array.from(document.querySelectorAll('.color-button'));

// Extract controller ID and player name from URL parameters or generate a new controller ID if not present
const params = new URLSearchParams(window.location.search);
let controllerId = params.get('id') || params.get('controllerId');
let playerName = params.get('username') || params.get('playerName') || null;

if (!controllerId) {
    controllerId = `web-${Math.random().toString(36).substring(2, 8)}`;
    params.set('id', controllerId);
    if (playerName) {
        params.set('username', playerName);
    }
    window.history.replaceState({}, '', `${window.location.pathname}?${params.toString()}`);
}

controllerIdElement.textContent = controllerId;

// Set player name if provided in URL params.
if (playerName) {
    setPlayerName(playerName);
}

const mqttMessagePrefix = window.__ENV__.MQTT_MESSAGE_PREFIX || 'group-40/';
const configuredMqttHost = window.__ENV__.MQTT_BROKER_URL || 'localhost';
const mqttBrokerPort = window.__ENV__.MQTT_BROKER_PORT || '9001';
const mqttBrokerUrl = (configuredMqttHost === 'mosquitto' || configuredMqttHost === '127.0.0.1')
    ? (window.location.hostname || 'localhost')
    : configuredMqttHost;
const mqttWsUrl = `ws://${mqttBrokerUrl}:${mqttBrokerPort}`;
const apiBaseUrl = (window.__ENV__.API_BASE_URL || 'http://localhost:8080').replace(/\/$/, '');

const state = {
    ready: false,
    hasActiveQuestion: false,
    answerLocked: true,
    playerConnected: false,
    totalPoints: 0,
    currentQuestionId: null,
    dynamicSubscribedPlayerTopic: null,
    gamePhase: 'LOBBY',
    readyToggleInFlight: false,
    lastReadyToggleAt: 0
};  // To track which player topic is currently subscribed for dynamic subscription management

function apiUrl(path) {
    return `${apiBaseUrl}${path}`;
}

function safeParseJson(raw) {
    try {
        return JSON.parse(raw);
    } catch {
        return {};
    }
} // Utility function to safely parse JSON without throwing errors

function setPlayerName(name) {
    if (!name || typeof name !== 'string' || !name.trim()) {
        return;
    }
    playerName = name.trim();
    playerNameElement.textContent = playerName;
}

function setPlayerStatus(text) {
    playerStatusElement.textContent = text;
}

function setPlayerPoints(points) {
    state.totalPoints = Number(points) || 0;
    playerPointsElement.textContent = `${state.totalPoints}`;
}

function setReady(isReady) {
    state.ready = Boolean(isReady);
    readyToggleElement.textContent = state.ready ? 'Set Not Ready' : 'Set Ready';

    if (state.gamePhase === 'LOBBY' || state.gamePhase === 'COUNTDOWN') {
        setPlayerStatus(state.ready ? 'Ready' : 'Not ready');
    }
}

function updateReadyToggleLock() {
    const inReadyPhase = state.gamePhase === 'LOBBY' || state.gamePhase === 'COUNTDOWN';
    readyToggleElement.disabled = !state.playerConnected || !inReadyPhase;
}

function setGamePhase(phase) {
    state.gamePhase = String(phase || 'LOBBY').toUpperCase();

    if (state.gamePhase === 'QUESTION') {
        state.hasActiveQuestion = true;
        setPlayerStatus('Question active');
    } else {
        state.hasActiveQuestion = false;
        state.answerLocked = true;

        if (state.gamePhase === 'END') {
            setPlayerStatus('Game finished');
        } else if (state.gamePhase === 'COUNTDOWN') {
            setPlayerStatus('Countdown');
        }
    }

    updateAnswerButtonsLock();
}

// Enable or disable answer buttons based on whether there's an active question and if the answer is locked
function updateAnswerButtonsLock() {
    const disabled = !state.playerConnected || !state.hasActiveQuestion || state.answerLocked;
    answerButtons.forEach(button => {
        button.disabled = disabled;
    });
}

function getButtonOption(button) {
    return button.getAttribute('data-option') || button.getAttribute('data-answer') || 'A';
}

// Subscribe to a given MQTT topic with error handling
function subscribeTopic(topic) {
    client.subscribe(topic, error => {
        if (error) {
            console.error('MQTT subscribe failed:', topic, error.message);
        }
    });
}

// Manage dynamic subscription to player-specific topics based on the current player name
function subscribePlayerTopicsFor(name) {
    if (!name) {
        return;
    }

    if (state.dynamicSubscribedPlayerTopic === name) {
        return;
    }

    state.dynamicSubscribedPlayerTopic = name;
    subscribeTopic(`${mqttMessagePrefix}player/${name}/status`);
    subscribeTopic(`${mqttMessagePrefix}player/${name}/ready`);
    subscribeTopic(`${mqttMessagePrefix}player/${name}/result`);
}

// Send a heartbeat to the backend to indicate that this controller is still active
function sendHeartbeat() {
    fetch(apiUrl('/api/player/heartbeat'), {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ controller_id: controllerId })
    }).catch(error => {
        console.error('Heartbeat error:', error);
    });
}

// Publish the player's ready status to the backend and update local state accordingly
function publishReady() {
    if (state.readyToggleInFlight) {
        return;
    }

    if (state.gamePhase !== 'LOBBY' && state.gamePhase !== 'COUNTDOWN') {
        return;
    }

    if (!state.playerConnected || !playerName) {
        setPlayerStatus('Join lobby first');
        return;
    }

    const topicKey = controllerId;
    const username = playerName || controllerId;
    const nextReady = !state.ready;
    const ts = Date.now();

    state.readyToggleInFlight = true;
    state.lastReadyToggleAt = ts;

    client.publish(
        `${mqttMessagePrefix}player/${topicKey}/ready`,
        JSON.stringify({
            username,
            ready: nextReady,
            controllerId,
            timestamp: ts
        }),
        { qos: 1 }
    );

    setReady(nextReady); // Optimistically update ready state immediately for better UX, backend will confirm via status topic
    window.setTimeout(() => {
        state.readyToggleInFlight = false;
    }, 300);
}

function isRelevantReadyPayload(payload) {
    if (!payload || typeof payload !== 'object') {
        return false;
    }

    if (payload.controllerId && payload.controllerId !== controllerId) {
        return false;
    }

    if (playerName && payload.username && payload.username !== playerName) {
        return false;
    }

    if (typeof payload.timestamp === 'number' && payload.timestamp < state.lastReadyToggleAt) {
        return false;
    }

    return true;
}

// Publish the player's selected answer for the current question to the backend and lock further answers until the next question
function publishAnswer(option) {
    if (!state.playerConnected || !playerName) {
        setPlayerStatus('Join lobby first');
        return false;
    }

    if (!state.hasActiveQuestion || state.answerLocked) {
        if (!state.hasActiveQuestion) {
            setPlayerStatus('Waiting for question');
        } else if (state.gamePhase === 'EVALUATION') {
            setPlayerStatus('Waiting evaluation');
        } else {
            setPlayerStatus('Answer already sent');
        }
        return false;
    }

    const topicKey = controllerId;
    const username = playerName || controllerId;

    client.publish(
        `${mqttMessagePrefix}player/${topicKey}/answer`,
        JSON.stringify({
            username,
            selectedOption: option,
            questionId: state.currentQuestionId,
            timestamp: Date.now()
        }),
        { qos: 1 }
    );

    state.answerLocked = true;
    updateAnswerButtonsLock();
    setPlayerStatus('Answered');
    return true;
}

// Handle incoming MQTT message indicating a new question has started, reset relevant state and update UI accordingly
function handleQuestionStarted(payload) {
    state.currentQuestionId = payload.questionId ?? state.currentQuestionId;
    state.answerLocked = false;
    setGamePhase('QUESTION');
    updateAnswerButtonsLock();
}

// Handle incoming MQTT message with the player's result for a question, update points and lock answers until the next question
function handlePlayerResult(payload) {
    if (typeof payload.totalPoints === 'number') {
        setPlayerPoints(payload.totalPoints);
    } else {
        setPlayerPoints(state.totalPoints + (Number(payload.pointsAwarded) || 0));
    }
    state.answerLocked = true;
    updateAnswerButtonsLock();
}

// Handle incoming MQTT message indicating a change in game state, update local state and UI accordingly
function handleGameState(payload) {
    const gameState = payload.state || '';
    setGamePhase(gameState);
}

async function syncGameStateFromApi() {
    try {
        const response = await fetch(apiUrl('/api/game/status'));
        if (!response.ok) {
            return;
        }

        const data = await response.json();
        const remoteState = String(data.state || '').toUpperCase();
        if (!remoteState) {
            return;
        }

        if (remoteState === 'QUESTION') {
            const remoteQuestionId = data.currentQuestion?.id ?? null;
            const previousQuestionId = state.currentQuestionId;
            const wasQuestionPhase = state.gamePhase === 'QUESTION';

            state.hasActiveQuestion = true;
            state.gamePhase = 'QUESTION';

            if (remoteQuestionId !== null) {
                state.currentQuestionId = remoteQuestionId;
            }

            if (remoteQuestionId !== null && previousQuestionId !== remoteQuestionId) {
                state.answerLocked = false;
            }

            if (remoteQuestionId === null && !wasQuestionPhase) {
                state.answerLocked = false;
            }

            setPlayerStatus('Question active');
            updateAnswerButtonsLock();
            return;
        }

        setGamePhase(remoteState);
    } catch (error) {
        console.warn('Game state sync failed:', error);
    }
}

// Handle incoming MQTT message with the player's status, update player name, ready state, points, and connection status accordingly
function handlePlayerStatus(payload) {
    setPlayerName(payload.username);
    state.playerConnected = Boolean(playerName) && payload.connected !== false;
    if (typeof payload.totalPoints === 'number') {
        setPlayerPoints(payload.totalPoints);
    }

    if (payload.connected === false) {
        setPlayerStatus('Disconnected');
    }
    updateReadyToggleLock();
    updateAnswerButtonsLock();
    subscribePlayerTopicsFor(playerName);
}

// Initial UI setup before MQTT connection is established
playerNameElement.textContent = playerName || '-';
setPlayerStatus('Connecting...');
setPlayerPoints(0);
setReady(false);
updateReadyToggleLock();
updateAnswerButtonsLock();

// Establish MQTT connection and set up event handlers for connection, incoming messages, and errors
const client = mqtt.connect(mqttWsUrl, {
    username: window.__ENV__.MQTT_USERNAME,
    password: window.__ENV__.MQTT_PASSWORD,
});

// Upon successful MQTT connection, subscribe to relevant topics for this controller and player, 
// register the controller with the backend, and set initial player status
client.on('connect', () => {
    subscribeTopic(`${mqttMessagePrefix}controller/${controllerId}/ping`);
    subscribeTopic(`${mqttMessagePrefix}game/question`);
    subscribeTopic(`${mqttMessagePrefix}game/events/question_started`);
    subscribeTopic(`${mqttMessagePrefix}game/state`);
    subscribeTopic(`${mqttMessagePrefix}game/pre-question-ping`);
    subscribeTopic(`${mqttMessagePrefix}game/events/evaluation_started`);
    subscribeTopic(`${mqttMessagePrefix}player/${controllerId}/status`);
    subscribeTopic(`${mqttMessagePrefix}player/${controllerId}/result`);

    if (playerName) {
        subscribePlayerTopicsFor(playerName);
    }

    client.publish(
        `${mqttMessagePrefix}controller/${controllerId}/register`,
        JSON.stringify({ controllerType: 'WEB', timestamp: Date.now() })
    );

    setPlayerStatus('Connected');
    syncGameStateFromApi();
});

// Handle incoming MQTT messages and route them to the appropriate handler based on the topic structure
client.on('message', (topic, messageBuffer) => {
    const payload = safeParseJson(messageBuffer.toString());

    if (topic === `${mqttMessagePrefix}controller/${controllerId}/ping`) {
        client.publish(
            `${mqttMessagePrefix}controller/${controllerId}/pong`,
            JSON.stringify({
                requestId: payload.requestId,
                ts: Date.now(),
                username: playerName || controllerId
            })
        );
        return;
    }

    if (topic === `${mqttMessagePrefix}game/pre-question-ping`) {
        client.publish(
            `${mqttMessagePrefix}game/pre-question-ping-response`,
            JSON.stringify({ username: playerName || controllerId, timestamp: Date.now() })
        );
        return;
    }

    if (
        topic === `${mqttMessagePrefix}player/${controllerId}/status`
        || topic === `${mqttMessagePrefix}player/${playerName}/status`
    ) {
        handlePlayerStatus(payload);
        return;
    }

    if (topic === `${mqttMessagePrefix}player/${playerName}/ready`) {
        if (typeof payload.ready === 'boolean' && isRelevantReadyPayload(payload)) {
            setReady(payload.ready);
        }
        return;
    }

    if (
        topic === `${mqttMessagePrefix}player/${controllerId}/result`
        || topic === `${mqttMessagePrefix}player/${playerName}/result`
    ) {
        handlePlayerResult(payload);
        return;
    }

    if (topic === `${mqttMessagePrefix}game/question`) {
        handleQuestionStarted(payload);
        return;
    }

    if (topic === `${mqttMessagePrefix}game/events/question_started`) {
        const questionPayload = payload.data || payload;
        handleQuestionStarted(questionPayload);
        return;
    }

    if (topic === `${mqttMessagePrefix}game/events/evaluation_started`) {
        setGamePhase('EVALUATION');

        const scoreMap = payload.data?.playerScores;
        if (scoreMap && playerName && typeof scoreMap[playerName] === 'number') {
            setPlayerPoints(scoreMap[playerName]);
        }
        return;
    }

    if (topic === `${mqttMessagePrefix}game/state`) {
        handleGameState(payload);
    }
});

// Handle MQTT connection errors by logging the error and updating player status to indicate the issue
client.on('error', error => {
    console.error('MQTT connection error:', error.message);
    setPlayerStatus('MQTT error');
});

// Set up event listeners for the ready toggle button and answer buttons, 
// publish relevant MQTT messages and update UI state accordingly when interacted with
readyToggleElement.addEventListener('click', () => {
    publishReady();
});

// Add click event listeners to answer buttons to publish the selected answer and provide visual feedback with an active state and animation
answerButtons.forEach(button => {
    button.addEventListener('click', () => {
        const option = getButtonOption(button);
        const sent = publishAnswer(option);
        if (!sent) {
            return;
        }
        button.classList.add('active');
        button.addEventListener('animationend', () => button.classList.remove('active'), { once: true });
    });
});

// Add keyboard event listener to allow players to select answers using keys (Q/W/A/S) corresponding to options A/B/C/D 
// for improved accessibility and faster input during gameplay
const keyMap = {
    q: 'A',
    w: 'B',
    a: 'C',
    s: 'D'
};

// Listen for keydown events and trigger the corresponding answer button click based on the defined key mapping
document.addEventListener('keydown', event => {
    const option = keyMap[event.key.toLowerCase()];
    if (!option) {
        return;
    }
    document.querySelector(`.color-button[data-option="${option}"], .color-button[data-answer="${option}"]`)?.click();
});

// Send an initial heartbeat immediately upon loading the controller to register it with the backend,
// and then continue sending heartbeats at regular intervals to indicate that the controller is still active
sendHeartbeat();
setInterval(sendHeartbeat, 10000);
setInterval(syncGameStateFromApi, 3000);
