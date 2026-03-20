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
const mqttBrokerUrl = window.__ENV__.MQTT_BROKER_URL || 'localhost';
const mqttBrokerPort = window.__ENV__.MQTT_BROKER_PORT || '9001';
const mqttWsUrl = `ws://${mqttBrokerUrl}:${mqttBrokerPort}`;
const apiBaseUrl = (window.__ENV__.API_BASE_URL || 'http://localhost:8080').replace(/\/$/, '');

const state = {
    ready: false,
    hasActiveQuestion: false,
    answerLocked: true,
    totalPoints: 0,
    currentQuestionId: null,
    dynamicSubscribedPlayerTopic: null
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
    setPlayerStatus(state.ready ? 'Ready' : 'Not ready');
}

// Enable or disable answer buttons based on whether there's an active question and if the answer is locked
function updateAnswerButtonsLock() {
    const disabled = !state.hasActiveQuestion || state.answerLocked;
    answerButtons.forEach(button => {
        button.disabled = disabled;
    });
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
    const topicKey = playerName || controllerId;
    const username = playerName || controllerId;
    const nextReady = !state.ready;

    client.publish(
        `${mqttMessagePrefix}player/${topicKey}/ready`,
        JSON.stringify({
            username,
            ready: nextReady,
            timestamp: Date.now()
        })
    );

    setReady(nextReady); // Optimistically update ready state immediately for better UX, backend will confirm via status topic
}

// Publish the player's selected answer for the current question to the backend and lock further answers until the next question
function publishAnswer(option) {
    if (!state.hasActiveQuestion || state.answerLocked) {
        return;
    }

    const topicKey = playerName || controllerId;
    const username = playerName || controllerId;

    client.publish(
        `${mqttMessagePrefix}player/${topicKey}/answer`,
        JSON.stringify({
            username,
            selectedOption: option,
            questionId: state.currentQuestionId,
            timestamp: Date.now()
        })
    );

    state.answerLocked = true;
    updateAnswerButtonsLock();
    setPlayerStatus('Answered');
}

// Handle incoming MQTT message indicating a new question has started, reset relevant state and update UI accordingly
function handleQuestionStarted(payload) {
    state.currentQuestionId = payload.questionId ?? null;
    state.hasActiveQuestion = true;
    state.answerLocked = false;
    updateAnswerButtonsLock();
    setPlayerStatus('Question active');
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
    if (gameState !== 'QUESTION') {
        state.hasActiveQuestion = false;
        state.answerLocked = true;
        updateAnswerButtonsLock();
    }

    if (gameState === 'END') {
        setPlayerStatus('Game finished');
    }
}

// Handle incoming MQTT message with the player's status, update player name, ready state, points, and connection status accordingly
function handlePlayerStatus(payload) {
    setPlayerName(payload.username);
    if (typeof payload.ready === 'boolean') {
        setReady(payload.ready);
    }
    if (typeof payload.totalPoints === 'number') {
        setPlayerPoints(payload.totalPoints);
    }

    if (payload.connected === false) {
        setPlayerStatus('Disconnected');
    }
    subscribePlayerTopicsFor(playerName);
}

// Initial UI setup before MQTT connection is established
playerNameElement.textContent = playerName || '-';
setPlayerStatus('Connecting...');
setPlayerPoints(0);
setReady(false);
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

    if (topic === `${mqttMessagePrefix}game/events/evaluation_started`) {
        state.hasActiveQuestion = false;
        state.answerLocked = true;
        updateAnswerButtonsLock();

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
        const option = button.getAttribute('data-option') || 'A';
        publishAnswer(option);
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
    document.querySelector(`.color-button[data-option="${option}"]`)?.click();
});

// Send an initial heartbeat immediately upon loading the controller to register it with the backend,
// and then continue sending heartbeats at regular intervals to indicate that the controller is still active
sendHeartbeat();
setInterval(sendHeartbeat, 10000);
