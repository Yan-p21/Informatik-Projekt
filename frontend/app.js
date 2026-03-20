// Schritt 1: Zentrale View-IDs aus dem HTML.
// Diese Zuordnung steuert, welche Hauptsektion sichtbar ist.
const VIEWS = {
  lobby: "view-lobby",
  game: "view-game",
  evaluation: "view-evaluation",
  highscores: "view-highscores",
};

// Titel pro Hauptansicht (wird im Panel-Header gesetzt).
const VIEW_TITLES = {
  lobby: "🏛 Lobby",
  game: "🎮 Spiel",
  evaluation: "📊 Auswertung",
  highscores: "🏆 Highscores",
};

// Alle häufig verwendeten DOM-Referenzen an einer Stelle.
// Vorteil: weniger wiederholtes document.getElementById() im Code.
const refs = {
  authTitle: document.getElementById("auth-title"),
  mainStatus: document.getElementById("main-status"),
  panelHeader: document.getElementById("panel-header"),

  registerForm: document.getElementById("register-form"),
  loginForm: document.getElementById("login-form"),
  controllerForm: document.getElementById("controller-form"),

  showRegisterBtn: document.getElementById("show-register-btn"),
  showLoginBtn: document.getElementById("show-login-btn"),
  controllerBackBtn: document.getElementById("controller-back-btn"),

  navLobby: document.getElementById("nav-lobby"),
  navGame: document.getElementById("nav-game"),
  navEvaluation: document.getElementById("nav-evaluation"),
  navHighscores: document.getElementById("nav-highscores"),
  openWebcontroller: document.getElementById("open-webcontroller"),

  regUsername: document.getElementById("reg-username"),
  regPassword: document.getElementById("reg-password"),
  regPassword2: document.getElementById("reg-password2"),
  regRfid: document.getElementById("reg-rfid"),
  regMessage: document.getElementById("reg-message"),

  loginUsername: document.getElementById("login-username"),
  loginPassword: document.getElementById("login-password"),
  loginMessage: document.getElementById("login-message"),

  controllerList: document.getElementById("controller-list"),
  controllerListStatus: document.getElementById("controller-list-status"),
  controllerRfid: document.getElementById("controller-rfid"),
  controllerSaveBtn: document.getElementById("controller-save-btn"),
  controllerRemoveRfidBtn: document.getElementById("controller-remove-rfid-btn"),
  controllerContinueBtn: document.getElementById("controller-continue-btn"),
  controllerMessage: document.getElementById("controller-message"),

  // Lobby-UI: Container für Spieler-Karten + manueller Refresh-Button.
  playersList: document.getElementById("players-list"),
  refreshPlayersBtn: document.getElementById("refresh-players-btn"),

  // Spiel-Setup (Lobby): Modi, Kategorien, Schwierigkeitsfilter und Start.
  gameStartForm: document.getElementById("game-start-form"),
  gameModeButtons: document.getElementById("game-mode-buttons"),
  gameCategoriesList: document.getElementById("game-categories-list"),
  gameDifficultyList: document.getElementById("game-difficulty-list"),
  gameQuestionCount: document.getElementById("game-question-count"),
  gameStartMessage: document.getElementById("game-start-message"),

  // Spielansicht: Frage, Antworten, Timer und Feedback.
  gameProgressLabel: document.getElementById("game-progress-label"),
  gameTimerBadge: document.getElementById("game-timer-badge"),
  gameScoreBadge: document.getElementById("game-score-badge"),
  gameViewStatus: document.getElementById("game-view-status"),
  gameQuestionMeta: document.getElementById("game-question-meta"),
  gameQuestionText: document.getElementById("game-question-text"),
  gameAnswerA: document.getElementById("game-answer-a"),
  gameAnswerB: document.getElementById("game-answer-b"),
  gameAnswerC: document.getElementById("game-answer-c"),
  gameAnswerD: document.getElementById("game-answer-d"),
  gameAnswerFeedback: document.getElementById("game-answer-feedback"),

  // Auswertung: Detailtabelle pro Frage + laufender Punktestand.
  evaluationStatus: document.getElementById("evaluation-status"),
  evaluationMeta: document.getElementById("evaluation-meta"),
  evaluationQuestion: document.getElementById("evaluation-question"),
  evaluationCorrect: document.getElementById("evaluation-correct"),
  evaluationResultsBody: document.getElementById("evaluation-results-body"),
  evaluationStandingsBody: document.getElementById("evaluation-standings-body"),

  // Highscores: Modus-Tabs, Statuszeile, Tabelle und Zurück-Button.
  highscoreTabQ5: document.getElementById("highscore-tab-q5"),
  highscoreTabQ10: document.getElementById("highscore-tab-q10"),
  highscoreTabQ20: document.getElementById("highscore-tab-q20"),
  highscoreStatus: document.getElementById("highscore-status"),
  highscoreTableBody: document.getElementById("highscore-table-body"),
  highscoreBackLobby: document.getElementById("highscore-back-lobby"),
};

// Globaler Frontend-Zustand.
// Hier speichern wir laufende Daten wie den eingeloggten User
// und den aktuell ausgewählten Controller.
const appState = {
  currentUsername: null,
  selectedControllerId: null,
  availableControllers: [],
  controllersPollTimerId: null,
  // Timer-ID für das 1s-Lobby-Polling (setInterval).
  lobbyPollTimerId: null,
  // Letzter bekannter Snapshot aus /api/lobby.
  lobbyPlayers: [],

  // Spielkonfiguration im Lobby-Setup.
  selectedRoundLength: "Q5",
  selectedCategories: [],
  selectedDifficulties: [],
  gameOptions: null,

  // Letzter bekannter Spielstatus aus /api/game/status.
  gameStatus: null,
  gameStatusPollTimerId: null,

  // Highscore-Modus der aktiven Registerkarte.
  selectedHighscoreMode: "Q5",
};

// Alle View-Container als echte DOM-Elemente.
const allViews = Object.values(VIEWS)
  .map((id) => document.getElementById(id))
  .filter(Boolean);

// Zuordnung für die Navigations-Buttons unten.
const navButtons = {
  lobby: refs.navLobby,
  game: refs.navGame,
  evaluation: refs.navEvaluation,
  highscores: refs.navHighscores,
};

// Hilfsmethode: wechselt zwischen Register/Login/Controller-Form.
// target ist einer von: register | login | controller
function showAuthForm(target) {
  if (!refs.registerForm || !refs.loginForm || !refs.controllerForm) {
    return;
  }

  refs.registerForm.classList.toggle("d-none", target !== "register");
  refs.loginForm.classList.toggle("d-none", target !== "login");
  refs.controllerForm.classList.toggle("d-none", target !== "controller");

  if (target === "register") {
    refs.authTitle.textContent = "🎮 Quiz-Game Registrierung";
  } else if (target === "login") {
    refs.authTitle.textContent = "🎮 Quiz-Game Login";
  } else {
    refs.authTitle.textContent = "🎮 Controller Auswahl";
  }
}

// Hilfsmethode: zeigt genau eine Hauptansicht an (Lobby, Spiel, ...)
// und synchronisiert den aktiven Zustand der Nav-Buttons.
function showView(viewKey) {
  const targetId = VIEWS[viewKey];
  if (!targetId) {
    return;
  }

  allViews.forEach((section) => {
    section.classList.toggle("d-none", section.id !== targetId);
  });

  Object.entries(navButtons).forEach(([key, button]) => {
    if (!button) {
      return;
    }
    button.classList.toggle("active", key === viewKey);
  });

  if (refs.panelHeader) {
    refs.panelHeader.textContent = VIEW_TITLES[viewKey];
  }
}

// Schritt 1 (UI-Basis): Nur reine UI-Events ohne API-Logik.
// Hier werden Form-Wechsel, Tab-Navigation und Popup-Öffnung gebunden.
function bindBasicUiEvents() {
  refs.showRegisterBtn?.addEventListener("click", () => showAuthForm("register"));
  refs.showLoginBtn?.addEventListener("click", () => showAuthForm("login"));
  refs.controllerBackBtn?.addEventListener("click", () => showAuthForm("login"));

  refs.navLobby?.addEventListener("click", () => showView("lobby"));
  refs.navGame?.addEventListener("click", () => showView("game"));
  refs.navEvaluation?.addEventListener("click", () => showView("evaluation"));
  refs.navHighscores?.addEventListener("click", () => showView("highscores"));

  // Manueller Refresh laut Anforderung im Lobby-Panel.
  refs.refreshPlayersBtn?.addEventListener("click", () => {
    void refreshLobbyPlayers(true);
  });

  // Öffnet den Web-Controller mit Username und Controller-ID in URL-Parametern.
  refs.openWebcontroller?.addEventListener("click", () => {
    // Jeder Klick erzeugt bewusst eine neue Web-Controller-ID.
    // Beim Connect publiziert der Web-Controller automatisch MQTT register,
    // wodurch er in der DB als Controller erscheint.
    const generatedControllerId = `web-${Math.random().toString(36).slice(2, 8)}`;
    const params = new URLSearchParams({ controllerId: generatedControllerId });
    if (appState.currentUsername) {
      params.set("username", appState.currentUsername);
    }

    window.open(
      `http://localhost:81?${params.toString()}`,
      "_blank",
      "popup,width=450,height=700"
    );

    // Kurz danach Liste aktualisieren (MQTT-Register braucht einen Moment).
    window.setTimeout(() => {
      void loadControllers(true);
    }, 900);
  });
}

// Einheitliche Nachrichtenanzeige für Status/Error/Success.
// type steuert die Farbe der Rückmeldung.
function setMessage(element, message, type = "info") {
  if (!element) {
    return;
  }

  element.textContent = message || "";
  element.style.color =
    type === "error"
      ? "#fca5a5"
      : type === "success"
        ? "#86efac"
        : "#cbd5e1";
}

// Formatiert Punkte mit maximal 2 Nachkommastellen, ohne unnötige Nullen.
function formatPoints(value) {
  const numberValue = Number(value || 0);
  return Number.isFinite(numberValue)
    ? numberValue.toLocaleString("de-DE", { maximumFractionDigits: 2 })
    : "0";
}

// Liest den eigenen aktuellen Punktestand aus dem playerScores-Objekt.
function getOwnScore(playerScores) {
  if (!playerScores || !appState.currentUsername) {
    return 0;
  }
  return Number(playerScores[appState.currentUsername] || 0);
}

// Formatiert ISO-Datum für die Highscore-Tabelle benutzerfreundlich.
function formatDateTime(dateTimeValue) {
  if (!dateTimeValue) {
    return "-";
  }

  const asDate = new Date(dateTimeValue);
  if (Number.isNaN(asDate.getTime())) {
    return String(dateTimeValue);
  }

  return asDate.toLocaleString("de-DE");
}

// HTTP-Helfer: POST mit JSON-Body, Rückgabe inkl. Status + Text.
async function postJson(url, payload) {
  const response = await fetch(url, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(payload),
  });

  const bodyText = await response.text();
  return { ok: response.ok, status: response.status, bodyText };
}

// HTTP-Helfer: DELETE mit JSON-Body.
async function deleteJson(url, payload) {
  const response = await fetch(url, {
    method: "DELETE",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(payload),
  });

  const bodyText = await response.text();
  return { ok: response.ok, status: response.status, bodyText };
}

// HTTP-Helfer: GET und optionales JSON-Parsing.
// Falls Body kein gültiges JSON ist, bleibt json = null.
async function getJson(url) {
  const response = await fetch(url);
  const bodyText = await response.text();

  let json = null;
  try {
    json = bodyText ? JSON.parse(bodyText) : null;
  } catch {
    json = null;
  }

  return { ok: response.ok, status: response.status, bodyText, json };
}

// Berechnet (nur für Anzeige) die verfügbare Fragenanzahl anhand
// der ausgewählten Kategorien + Schwierigkeitsgrade.
function calculateSelectableQuestionCount() {
  const categories = appState.gameOptions?.categories || [];
  if (!categories.length) {
    return 0;
  }

  const activeCategories = appState.selectedCategories.length
    ? categories.filter((cat) => appState.selectedCategories.includes(String(cat.id)))
    : categories;

  const difficulties = appState.selectedDifficulties.length
    ? appState.selectedDifficulties
    : ["EASY", "MEDIUM", "HARD"];

  return activeCategories.reduce((sum, category) => {
    let categorySum = 0;
    if (difficulties.includes("EASY")) categorySum += Number(category.easyCount || 0);
    if (difficulties.includes("MEDIUM")) categorySum += Number(category.mediumCount || 0);
    if (difficulties.includes("HARD")) categorySum += Number(category.hardCount || 0);
    return sum + categorySum;
  }, 0);
}

// Aktualisiert den Text "Anzahl der Fragen" im Setup-Panel.
function updateQuestionCountLabel() {
  if (!refs.gameQuestionCount) {
    return;
  }

  const count = calculateSelectableQuestionCount();
  refs.gameQuestionCount.textContent = `Anzahl der Fragen: ${count}`;
}

// Rendert die auswählbaren Kategorien als Checkbox-Liste.
function renderCategoryOptions() {
  if (!refs.gameCategoriesList) {
    return;
  }

  refs.gameCategoriesList.innerHTML = "";

  const categories = appState.gameOptions?.categories || [];
  if (!categories.length) {
    refs.gameCategoriesList.innerHTML = '<div class="small text-muted">Keine Kategorien verfügbar.</div>';
    return;
  }

  categories.forEach((category) => {
    const id = String(category.id);
    const wrapper = document.createElement("label");
    wrapper.className = "form-check mb-1";

    const input = document.createElement("input");
    input.type = "checkbox";
    input.className = "form-check-input";
    input.value = id;
    input.checked = appState.selectedCategories.includes(id);
    input.addEventListener("change", () => {
      if (input.checked) {
        appState.selectedCategories = [...appState.selectedCategories, id];
      } else {
        appState.selectedCategories = appState.selectedCategories.filter((entry) => entry !== id);
      }
      updateQuestionCountLabel();
    });

    const text = document.createElement("span");
    text.className = "form-check-label";
    text.textContent = `${category.name} (E:${category.easyCount} M:${category.mediumCount} H:${category.hardCount})`;

    wrapper.appendChild(input);
    wrapper.appendChild(text);
    refs.gameCategoriesList.appendChild(wrapper);
  });
}

// Rendert die auswählbaren Schwierigkeitsgrade als Checkbox-Liste.
function renderDifficultyOptions() {
  if (!refs.gameDifficultyList) {
    return;
  }

  refs.gameDifficultyList.innerHTML = "";

  const difficulties = appState.gameOptions?.difficulties || [];
  if (!difficulties.length) {
    refs.gameDifficultyList.innerHTML = '<div class="small text-muted">Keine Schwierigkeitsgrade verfügbar.</div>';
    return;
  }

  difficulties.forEach((difficulty) => {
    const wrapper = document.createElement("label");
    wrapper.className = "form-check mb-1";

    const input = document.createElement("input");
    input.type = "checkbox";
    input.className = "form-check-input";
    input.value = difficulty;
    input.checked = appState.selectedDifficulties.includes(difficulty);
    input.addEventListener("change", () => {
      if (input.checked) {
        appState.selectedDifficulties = [...appState.selectedDifficulties, difficulty];
      } else {
        appState.selectedDifficulties = appState.selectedDifficulties.filter((entry) => entry !== difficulty);
      }
      updateQuestionCountLabel();
    });

    const text = document.createElement("span");
    text.className = "form-check-label";
    text.textContent = difficulty;

    wrapper.appendChild(input);
    wrapper.appendChild(text);
    refs.gameDifficultyList.appendChild(wrapper);
  });
}

// Markiert den aktuell gewählten Modus-Button (Q5/Q10/Q20).
function updateModeButtonsUi() {
  if (!refs.gameModeButtons) {
    return;
  }

  const buttons = refs.gameModeButtons.querySelectorAll(".mode-btn");
  buttons.forEach((button) => {
    const mode = button.getAttribute("data-mode");
    button.classList.toggle("active", mode === appState.selectedRoundLength);
  });
}

// Lädt Spieloptionen (Modi, Kategorien, Difficulty) für das Setup in der Lobby.
async function loadGameOptions() {
  if (!refs.gameStartMessage) {
    return;
  }

  setMessage(refs.gameStartMessage, "Lade Spieloptionen...", "info");

  try {
    const result = await getJson("/api/game/options");
    if (!result.ok || !result.json) {
      setMessage(
        refs.gameStartMessage,
        result.bodyText || `Spieloptionen konnten nicht geladen werden (${result.status}).`,
        "error"
      );
      return;
    }

    appState.gameOptions = result.json;

    const modes = Array.isArray(result.json.modes) ? result.json.modes : ["Q5", "Q10", "Q20"];
    if (!modes.includes(appState.selectedRoundLength)) {
      appState.selectedRoundLength = modes[0] || "Q5";
    }

    // Schwierigkeiten: standardmäßig keine Vorauswahl (alle Checkboxen aus).
    appState.selectedDifficulties = [];

    // Catégories: par défaut aucune cochée (player doit choisir).
    appState.selectedCategories = [];

    updateModeButtonsUi();
    renderCategoryOptions();
    renderDifficultyOptions();
    updateQuestionCountLabel();

    setMessage(refs.gameStartMessage, "Spieloptionen geladen.", "success");
  } catch (error) {
    setMessage(refs.gameStartMessage, "Laden der Spieloptionen fehlgeschlagen.", "error");
    console.error(error);
  }
}

// Schritt 3: Rendert die Liste verfügbarer Controller in die UI.
// Ein Klick auf einen Eintrag markiert den Controller als ausgewählt.
function renderControllerList() {
  if (!refs.controllerList) {
    return;
  }

  refs.controllerList.innerHTML = "";

  if (!appState.availableControllers.length) {
    const placeholder = document.createElement("div");
    placeholder.className = "small text-muted";
    placeholder.textContent = "Keine verfügbaren Controller gefunden.";
    refs.controllerList.appendChild(placeholder);
    return;
  }

  appState.availableControllers.forEach((controller) => {
    const controllerId = controller.controller_id;
    const isSelectable = controller.assigned_user_id === null && controller.status !== "OFFLINE";
    const row = document.createElement("button");
    row.type = "button";
    row.className = "controller-item";
    row.disabled = !isSelectable;

    const typeLabel = controller.controller_type === "HARDWARE" ? "Hardware-Controller" : "Web-Controller";
    const stateLabel = isSelectable ? "Verfügbar" : "Belegt";

    row.innerHTML = `
      <div class="controller-item-title">🎮 ${typeLabel}</div>
      <div class="controller-item-id">ID: ${controllerId}</div>
      <span class="controller-item-state ${isSelectable ? "available" : "busy"}">${stateLabel}</span>
    `;

    if (appState.selectedControllerId === controllerId && isSelectable) {
      row.classList.add("active");
    }

    row.addEventListener("click", () => {
      if (!isSelectable) {
        return;
      }
      appState.selectedControllerId = controllerId;
      renderControllerList();
      setMessage(refs.controllerMessage, `Controller selected: ${controllerId}`, "info");
    });

    refs.controllerList.appendChild(row);
  });
}

// Schritt 4: Rendert die Spielerliste in der Lobby.
// Erwartetes Backend-Format pro Spieler:
// { username, controllerId, ready, connected }
function renderLobbyPlayers(players) {
  if (!refs.playersList) {
    return;
  }

  refs.playersList.innerHTML = "";

  if (!players || players.length === 0) {
    const placeholder = document.createElement("div");
    placeholder.className = "small text-muted";
    placeholder.textContent = "Noch keine Spieler geladen.";
    refs.playersList.appendChild(placeholder);
    return;
  }

  players.forEach((player) => {
    const card = document.createElement("div");
    card.className = "player-row";

    const username = player.username || "unknown";
    const controllerId = player.controllerId || "-";
    const readyLabel = player.ready ? "Ready" : "Not Ready";
    const connectedLabel = player.connected ? "Connected" : "Disconnected";
    const statusClass = player.connected
      ? (player.ready ? "ready" : "not-ready")
      : "disconnected";

    card.innerHTML = `
      <div class="player-main">
        <div class="player-name">${username}</div>
        <div class="player-controller">🎮 ${controllerId}</div>
      </div>
      <div class="player-status-pill ${statusClass}">${player.connected ? readyLabel : connectedLabel}</div>
    `;

    refs.playersList.appendChild(card);
  });
}

// Baut den Payload für POST /api/game/start aus der aktuellen UI-Auswahl.
function buildGameStartPayload() {
  const players = appState.lobbyPlayers
    .filter((player) => player.connected)
    .map((player) => player.username)
    .filter(Boolean);

  return {
    roundLength: appState.selectedRoundLength,
    categories: appState.selectedCategories.map((id) => Number(id)).filter((value) => Number.isFinite(value)),
    difficulties: [...appState.selectedDifficulties],
    players,
  };
}

// Startet ein neues Spiel über REST und wechselt in die Spielansicht.
async function handleGameStartSubmit(event) {
  event.preventDefault();

  const payload = buildGameStartPayload();
  setMessage(refs.gameStartMessage, "Starte Spiel...", "info");

  try {
    const result = await postJson("/api/game/start", payload);
    if (!result.ok) {
      setMessage(
        refs.gameStartMessage,
        result.bodyText || `Spielstart fehlgeschlagen (${result.status}).`,
        "error"
      );
      return;
    }

    // Nach Spielstart die Difficulty-Checkboxen wieder zurücksetzen (alle aus).
    appState.selectedDifficulties = [];
    renderDifficultyOptions();
    updateQuestionCountLabel();
    setMessage(refs.gameStartMessage, "Spiel gestartet. Countdown läuft...", "success");
    if (refs.mainStatus) {
      refs.mainStatus.textContent = "Spielstart ausgelöst. Warte auf erste Frage...";
    }
    showView("game");
    await refreshGameStatus(false);
  } catch (error) {
    setMessage(refs.gameStartMessage, "Spielstart-Request fehlgeschlagen.", "error");
    console.error(error);
  }
}

// Rendert Frage, Antworten, Timer und eigenen Punktestand im Spiel-View.
function renderGameQuestion(status) {
  const currentQuestion = status?.currentQuestion || null;
  const currentIndex = Number(status?.currentQuestionIndex ?? -1);
  const totalQuestions = Number(String(status?.roundLength || "Q0").replace("Q", "")) || 0;

  if (refs.gameProgressLabel) {
    refs.gameProgressLabel.textContent = `🎯 Frage ${Math.max(0, currentIndex + 1)}/${totalQuestions}`;
  }

  const ownScore = getOwnScore(status?.playerScores);
  if (refs.gameScoreBadge) {
    refs.gameScoreBadge.textContent = `⭐ Punkte: ${formatPoints(ownScore)}`;
  }

  if (refs.gameQuestionMeta) {
    refs.gameQuestionMeta.textContent = currentQuestion
      ? `Kategorie: ${currentQuestion.category || "-"} | Schwierigkeit: ${currentQuestion.difficulty || "-"}`
      : "Kategorie: - | Schwierigkeit: -";
  }

  if (refs.gameQuestionText) {
    refs.gameQuestionText.textContent = currentQuestion?.questionText || "Noch keine aktive Frage.";
  }

  const options = currentQuestion?.options || {};
  const optionText = {
    A: options.A || "-",
    B: options.B || "-",
    C: options.C || "-",
    D: options.D || "-",
  };

  if (refs.gameAnswerA) refs.gameAnswerA.textContent = `A) ${optionText.A}`;
  if (refs.gameAnswerB) refs.gameAnswerB.textContent = `B) ${optionText.B}`;
  if (refs.gameAnswerC) refs.gameAnswerC.textContent = `C) ${optionText.C}`;
  if (refs.gameAnswerD) refs.gameAnswerD.textContent = `D) ${optionText.D}`;

  [refs.gameAnswerA, refs.gameAnswerB, refs.gameAnswerC, refs.gameAnswerD].forEach((button) => {
    if (button) {
      button.disabled = true;
    }
  });

  if (refs.gameViewStatus) {
    refs.gameViewStatus.textContent = "Antworten erfolgen über den Web-/Hardware-Controller.";
  }

  const startedAt = Number(status?.questionStartedAtEpochMs || 0);
  const durationSeconds = Number(status?.questionDurationSeconds || 30);
  if (refs.gameTimerBadge) {
    if (startedAt > 0 && status?.state === "QUESTION") {
      const elapsedSeconds = Math.max(0, (Date.now() - startedAt) / 1000);
      const remaining = Math.max(0, Math.ceil(durationSeconds - elapsedSeconds));
      refs.gameTimerBadge.textContent = `⏱ ${remaining} Sekunden`;
    } else {
      refs.gameTimerBadge.textContent = "⏱ -";
    }
  }

  if (refs.gameAnswerFeedback) {
    refs.gameAnswerFeedback.textContent = "Warte auf Antwortauswertung...";
  }
}

// Rendert Auswertungsdaten einer Frage inkl. Tabellen.
function renderEvaluation(status) {
  const currentQuestion = status?.currentQuestion || null;
  const evaluation = status?.evaluation || {};

  if (refs.evaluationStatus) {
    refs.evaluationStatus.textContent = "Auswertung der aktuellen Frage.";
  }

  if (refs.evaluationMeta) {
    refs.evaluationMeta.textContent = currentQuestion
      ? `Kategorie: ${currentQuestion.category || "-"} | Schwierigkeit: ${currentQuestion.difficulty || "-"}`
      : "Kategorie: - | Schwierigkeit: -";
  }

  if (refs.evaluationQuestion) {
    refs.evaluationQuestion.textContent = currentQuestion?.questionText || "Noch keine Frage verfügbar.";
  }

  if (refs.evaluationCorrect) {
    refs.evaluationCorrect.textContent = `Richtige Antwort: ${evaluation.correctOption || "-"}`;
  }

  if (refs.evaluationResultsBody) {
    refs.evaluationResultsBody.innerHTML = "";
    const results = Array.isArray(evaluation.results) ? evaluation.results : [];

    if (!results.length) {
      refs.evaluationResultsBody.innerHTML = '<tr><td colspan="6" class="evaluation-empty">Keine Auswertungsdaten</td></tr>';
    } else {
      results.forEach((resultRow) => {
        const row = document.createElement("tr");
        row.innerHTML = `
          <td>${resultRow.username || "-"}</td>
          <td>${resultRow.selectedOption || "-"}</td>
          <td>${resultRow.correct ? "Ja" : "Nein"}</td>
          <td>${formatPoints(resultRow.pointsAwarded)}</td>
          <td>${formatPoints(resultRow.totalPoints)}</td>
          <td>${resultRow.responseTimeMs ?? "-"}</td>
        `;
        refs.evaluationResultsBody.appendChild(row);
      });
    }
  }

  if (refs.evaluationStandingsBody) {
    refs.evaluationStandingsBody.innerHTML = "";
    const scores = status?.playerScores || {};
    const standings = Object.entries(scores).sort((a, b) => Number(b[1]) - Number(a[1]));

    if (!standings.length) {
      refs.evaluationStandingsBody.innerHTML = '<tr><td colspan="2" class="evaluation-empty">Keine Punktedaten</td></tr>';
    } else {
      standings.forEach(([username, points]) => {
        const row = document.createElement("tr");
        row.innerHTML = `<td>${username}</td><td>${formatPoints(points)}</td>`;
        refs.evaluationStandingsBody.appendChild(row);
      });
    }
  }
}

// Rendert den END/ABORTED-Zustand in der Auswertung, inkl. finalem Stand.
function renderFinalState(status) {
  if (refs.evaluationStatus) {
    refs.evaluationStatus.textContent = status?.state === "ABORTED"
      ? "Spiel wurde abgebrochen."
      : "Spiel beendet.";
  }

  if (refs.evaluationMeta) {
    refs.evaluationMeta.textContent = "Kategorie: - | Schwierigkeit: -";
  }

  if (refs.evaluationQuestion) {
    refs.evaluationQuestion.textContent = "Finaler Spielstand";
  }

  if (refs.evaluationCorrect) {
    refs.evaluationCorrect.textContent = "Richtige Antwort: -";
  }

  if (refs.evaluationResultsBody) {
    refs.evaluationResultsBody.innerHTML = '<tr><td colspan="6" class="evaluation-empty">Keine weitere Frage aktiv</td></tr>';
  }

  if (refs.evaluationStandingsBody) {
    refs.evaluationStandingsBody.innerHTML = "";

    const finalResults = Array.isArray(status?.finalResults)
      ? [...status.finalResults].sort((a, b) => Number(b.totalPoints) - Number(a.totalPoints))
      : [];

    if (!finalResults.length) {
      refs.evaluationStandingsBody.innerHTML = '<tr><td colspan="2" class="evaluation-empty">Keine Punktedaten</td></tr>';
    } else {
      finalResults.forEach((entry) => {
        const row = document.createElement("tr");
        row.innerHTML = `<td>${entry.username || "-"}</td><td>${formatPoints(entry.totalPoints)}</td>`;
        refs.evaluationStandingsBody.appendChild(row);
      });
    }
  }
}

// Sperrt/entsperrt die Lobby-Spielkonfiguration abhängig vom Game-State.
function setLobbyConfigEnabled(enabled) {
  const modeButtons = refs.gameModeButtons?.querySelectorAll(".mode-btn") || [];
  modeButtons.forEach((button) => {
    button.disabled = !enabled;
  });

  const categoryInputs = refs.gameCategoriesList?.querySelectorAll('input[type="checkbox"]') || [];
  categoryInputs.forEach((input) => {
    input.disabled = !enabled;
  });

  const difficultyInputs = refs.gameDifficultyList?.querySelectorAll('input[type="checkbox"]') || [];
  difficultyInputs.forEach((input) => {
    input.disabled = !enabled;
  });

  const startButton = refs.gameStartForm?.querySelector('#game-start-btn');
  if (startButton) {
    startButton.disabled = !enabled;
  }
}

// Zentraler Renderer für /api/game/status.
function applyGameStatusToUi(status) {
  const state = status?.state || "NO_GAME";

  const lobbyConfigEnabled = state === "LOBBY" || state === "NO_GAME";
  setLobbyConfigEnabled(lobbyConfigEnabled);

  if (state === "QUESTION") {
    showView("game");
    renderGameQuestion(status);
    return;
  }

  if (state === "EVALUATION") {
    showView("evaluation");
    renderEvaluation(status);
    return;
  }

  if (state === "END" || state === "ABORTED") {
    showView("evaluation");
    renderFinalState(status);
    return;
  }

  if (state === "COUNTDOWN") {
    showView("lobby");
    if (refs.mainStatus) {
      refs.mainStatus.textContent = "Countdown läuft...";
    }
    return;
  }

  if (state === "LOBBY" || state === "NO_GAME") {
    if (refs.gameViewStatus) {
      refs.gameViewStatus.textContent = "Warte auf laufendes Spiel...";
    }
  }
}

// Lädt den aktuellen Spielstatus einmalig und aktualisiert die UI.
async function refreshGameStatus(manual = false) {
  try {
    const result = await getJson("/api/game/status");
    if (!result.ok || !result.json) {
      if (manual && refs.mainStatus) {
        refs.mainStatus.textContent = "Spielstatus konnte nicht geladen werden.";
      }
      return;
    }

    appState.gameStatus = result.json;
    applyGameStatusToUi(result.json);
  } catch (error) {
    if (manual && refs.mainStatus) {
      refs.mainStatus.textContent = "Spielstatus-Update fehlgeschlagen.";
    }
    console.error(error);
  }
}

// Startet Polling für den Spielfluss (QUESTION/EVALUATION/END ...).
function startGameStatusPolling() {
  if (appState.gameStatusPollTimerId) {
    return;
  }

  void refreshGameStatus(false);
  appState.gameStatusPollTimerId = window.setInterval(() => {
    void refreshGameStatus(false);
  }, 1000);
}

// Bindet Events für Modusauswahl, Spielstart und Antwortbuttons.
function bindGameEvents() {
  refs.gameModeButtons?.addEventListener("click", (event) => {
    const target = event.target;
    if (!(target instanceof HTMLElement)) {
      return;
    }

    const button = target.closest(".mode-btn");
    if (!button) {
      return;
    }

    const mode = button.getAttribute("data-mode");
    if (!mode) {
      return;
    }

    appState.selectedRoundLength = mode;
    updateModeButtonsUi();
  });

  refs.gameStartForm?.addEventListener("submit", handleGameStartSubmit);
}

// Markiert den aktiven Highscore-Tab (Q5/Q10/Q20).
function updateHighscoreTabsUi() {
  const tabs = [refs.highscoreTabQ5, refs.highscoreTabQ10, refs.highscoreTabQ20];
  tabs.forEach((tabButton) => {
    if (!tabButton) {
      return;
    }

    const mode = tabButton.getAttribute("data-mode");
    tabButton.classList.toggle("active", mode === appState.selectedHighscoreMode);
  });
}

// Rendert die Highscore-Einträge in die Tabelle.
function renderHighscores(items) {
  if (!refs.highscoreTableBody) {
    return;
  }

  refs.highscoreTableBody.innerHTML = "";

  if (!items || items.length === 0) {
    refs.highscoreTableBody.innerHTML = '<tr><td colspan="4" class="highscore-empty">Keine Daten</td></tr>';
    return;
  }

  items.forEach((entry, index) => {
    const row = document.createElement("tr");
    row.innerHTML = `
      <td>${index + 1}</td>
      <td>${entry.displayName || entry.username || "-"}</td>
      <td>${formatPoints(entry.totalPoints)}</td>
      <td>${formatDateTime(entry.createdAt)}</td>
    `;
    refs.highscoreTableBody.appendChild(row);
  });
}

// Lädt Top-20-Highscores für den gewählten Modus über REST.
async function refreshHighscores(manual = false) {
  const mode = appState.selectedHighscoreMode;
  setMessage(refs.highscoreStatus, `Lade Highscores für ${mode}...`, "info");

  try {
    const result = await getJson(`/api/highscores/${mode}`);
    if (!result.ok || !result.json) {
      setMessage(
        refs.highscoreStatus,
        result.bodyText || `Highscores konnten nicht geladen werden (${result.status}).`,
        "error"
      );
      return;
    }

    const items = Array.isArray(result.json.items) ? result.json.items : [];
    renderHighscores(items);
    setMessage(refs.highscoreStatus, `${items.length} Einträge geladen (${mode}).`, "success");

    if (manual && refs.mainStatus) {
      refs.mainStatus.textContent = `Highscores (${mode}) aktualisiert.`;
    }
  } catch (error) {
    setMessage(refs.highscoreStatus, "Highscore-Update fehlgeschlagen.", "error");
    console.error(error);
  }
}

// Wechselt den Highscore-Modus und lädt die zugehörigen Daten.
function selectHighscoreMode(mode) {
  if (!mode || !["Q5", "Q10", "Q20"].includes(mode)) {
    return;
  }

  appState.selectedHighscoreMode = mode;
  updateHighscoreTabsUi();
  void refreshHighscores(true);
}

// Bindet alle UI-Events für den Highscore-Bereich.
function bindHighscoreEvents() {
  refs.highscoreTabQ5?.addEventListener("click", () => selectHighscoreMode("Q5"));
  refs.highscoreTabQ10?.addEventListener("click", () => selectHighscoreMode("Q10"));
  refs.highscoreTabQ20?.addEventListener("click", () => selectHighscoreMode("Q20"));

  refs.highscoreBackLobby?.addEventListener("click", () => {
    showView("lobby");
  });

  refs.navHighscores?.addEventListener("click", () => {
    updateHighscoreTabsUi();
    void refreshHighscores(false);
  });
}

// Lädt einmalig den aktuellen Lobby-Snapshot vom Backend.
async function fetchLobbySnapshot() {
  const result = await getJson("/api/lobby");
  if (!result.ok || !result.json) {
    throw new Error(result.bodyText || `Lobby request failed (${result.status})`);
  }

  return Array.isArray(result.json.players) ? result.json.players : [];
}

// Aktualisiert die Lobby-Spielerliste.
// Bei manual=true wird zusätzlich eine kurze Statusmeldung gesetzt.
async function refreshLobbyPlayers(manual = false) {
  try {
    const players = await fetchLobbySnapshot();
    appState.lobbyPlayers = players;
    renderLobbyPlayers(players);

    if (manual && refs.mainStatus) {
      refs.mainStatus.textContent = "Lobby manuell aktualisiert.";
    }
  } catch (error) {
    if (manual && refs.mainStatus) {
      refs.mainStatus.textContent = "Lobby-Update fehlgeschlagen.";
    }
    console.error(error);
  }
}

// Startet das Polling der Lobby (alle 1 Sekunde), wie in der Beschreibung gefordert.
function startLobbyPolling() {
  // Schutz gegen mehrfaches Starten (z. B. bei erneutem Init).
  if (appState.lobbyPollTimerId) {
    return;
  }

  // Einmal sofort laden, danach im 1s-Intervall aktualisieren.
  void refreshLobbyPlayers(false);
  appState.lobbyPollTimerId = window.setInterval(() => {
    void refreshLobbyPlayers(false);
  }, 1000);
}

// Lädt verfügbare Controller vom Backend.
// Aktuell werden nur freie Controller (assigned_user_id === null) angezeigt.
async function loadControllers(silent = false) {
  if (!refs.controllerList) {
    return;
  }

  if (!silent) {
    setMessage(refs.controllerMessage, "Loading controllers...", "info");
  }

  try {
    const result = await getJson("/api/controllers");
    if (!result.ok || !result.json) {
      setMessage(
        refs.controllerMessage,
        result.bodyText || `Failed to load controllers (${result.status}).`,
        "error"
      );
      return;
    }

    appState.availableControllers = (result.json.controllers || []).filter(
      (controller) => controller.assigned_user_id === null && controller.status !== "OFFLINE"
    );

    if (
      appState.selectedControllerId
      && !appState.availableControllers.some((c) => c.controller_id === appState.selectedControllerId)
    ) {
      appState.selectedControllerId = null;
    }

    renderControllerList();
    if (!silent) {
      setMessage(refs.controllerMessage, "Controllers loaded.", "success");
    }
  } catch (error) {
    if (!silent) {
      setMessage(refs.controllerMessage, "Controller loading failed.", "error");
    }
    console.error(error);
  }
}

// Aktualisiert die Controller-Liste alle 2 Sekunden.
function startControllersPolling() {
  if (appState.controllersPollTimerId) {
    return;
  }

  void loadControllers(true);
  appState.controllersPollTimerId = window.setInterval(() => {
    void loadControllers(true);
  }, 2000);
}

// Validiert nur, ob ein Controller ausgewählt wurde.
// Das tatsächliche Binden passiert bei /api/lobby/join im Backend.
async function bindSelectedController() {
  if (!appState.selectedControllerId) {
    setMessage(refs.controllerMessage, "Please select a controller first.", "error");
    return false;
  }

  setMessage(refs.controllerMessage, "Controller selected. Binding on lobby join...", "info");
  return true;
}

// Speichert/ändert die RFID des eingeloggten Benutzers.
async function handleControllerSaveRfid() {
  const rfid = refs.controllerRfid?.value?.trim();
  if (!appState.currentUsername || !rfid) {
    setMessage(refs.controllerMessage, "Username and RFID are required.", "error");
    return;
  }

  const result = await postJson("/api/user/rfid", {
    username: appState.currentUsername,
    rfid_uid: rfid,
  });

  if (!result.ok) {
    setMessage(
      refs.controllerMessage,
      result.bodyText || `RFID save failed (${result.status}).`,
      "error"
    );
    return;
  }

  setMessage(refs.controllerMessage, "RFID saved.", "success");
}

// Entfernt die RFID des eingeloggten Benutzers.
async function handleControllerRemoveRfid() {
  if (!appState.currentUsername) {
    setMessage(refs.controllerMessage, "Username missing.", "error");
    return;
  }

  const result = await deleteJson("/api/user/rfid", {
    username: appState.currentUsername,
  });

  if (!result.ok) {
    setMessage(
      refs.controllerMessage,
      result.bodyText || `RFID remove failed (${result.status}).`,
      "error"
    );
    return;
  }

  if (refs.controllerRfid) {
    refs.controllerRfid.value = "";
  }
  setMessage(refs.controllerMessage, "RFID removed.", "success");
}

// Führt den Controller-Schritt zu Ende:
// 1) Auswahl validieren
// 2) Lobby-Join auslösen (inkl. Server-seitigem Binding)
// 3) UI in Lobby-Zustand setzen
async function handleContinueToLobby() {
  const bound = await bindSelectedController();
  if (!bound) {
    return;
  }

  const result = await postJson("/api/lobby/join", {
    username: appState.currentUsername,
    controllerId: appState.selectedControllerId,
  });

  if (!result.ok) {
    setMessage(
      refs.controllerMessage,
      result.bodyText || `Lobby join failed (${result.status}).`,
      "error"
    );
    return;
  }

  setMessage(refs.controllerMessage, "Joined lobby.", "success");
  showView("lobby");
  if (refs.mainStatus) {
    refs.mainStatus.textContent = "Lobby joined. Waiting for game setup/start.";
  }

  void refreshLobbyPlayers(false);
  await loadGameOptions();
}

// Bindet die Klick-Events im Controller-Formular.
function bindControllerFormEvents() {
  refs.controllerSaveBtn?.addEventListener("click", handleControllerSaveRfid);
  refs.controllerRemoveRfidBtn?.addEventListener("click", handleControllerRemoveRfid);
  refs.controllerContinueBtn?.addEventListener("click", handleContinueToLobby);
}

// Schritt 2: Registrierung
// - Felder validieren
// - POST /api/register
// - Bei Erfolg Wechsel zur Login-Maske
async function handleRegisterSubmit(event) {
  event.preventDefault();

  const username = refs.regUsername?.value?.trim();
  const password = refs.regPassword?.value || "";
  const password2 = refs.regPassword2?.value || "";
  const rfid = refs.regRfid?.value?.trim() || null;

  if (!username || !password) {
    setMessage(refs.regMessage, "Username and password are required.", "error");
    return;
  }

  if (password !== password2) {
    setMessage(refs.regMessage, "Passwords do not match.", "error");
    return;
  }

  setMessage(refs.regMessage, "Registering...", "info");

  try {
    const result = await postJson("/api/register", {
      username,
      password,
      rfid_uid: rfid,
    });

    if (!result.ok) {
      setMessage(
        refs.regMessage,
        result.bodyText || `Registration failed (${result.status}).`,
        "error"
      );
      return;
    }

    setMessage(refs.regMessage, "Registration successful. Please log in.", "success");
    if (refs.loginUsername) {
      refs.loginUsername.value = username;
    }
    if (refs.registerForm) {
      refs.registerForm.reset();
    }
    showAuthForm("login");
  } catch (error) {
    setMessage(refs.regMessage, "Registration request failed.", "error");
    console.error(error);
  }
}

// Schritt 2: Login
// - Felder validieren
// - POST /api/login
// - Bei Erfolg Wechsel zur Controller-Auswahl + Controller laden
async function handleLoginSubmit(event) {
  event.preventDefault();

  const username = refs.loginUsername?.value?.trim();
  const password = refs.loginPassword?.value || "";

  if (!username || !password) {
    setMessage(refs.loginMessage, "Username and password are required.", "error");
    return;
  }

  setMessage(refs.loginMessage, "Logging in...", "info");

  try {
    const result = await postJson("/api/login", { username, password });

    if (!result.ok) {
      setMessage(
        refs.loginMessage,
        result.bodyText || `Login failed (${result.status}).`,
        "error"
      );
      return;
    }

    appState.currentUsername = username;
    setMessage(refs.loginMessage, "Login successful.", "success");
    showAuthForm("controller");
    if (refs.mainStatus) {
      refs.mainStatus.textContent = "Login successful. Select and bind a controller.";
    }

    await loadControllers();
    startControllersPolling();
  } catch (error) {
    setMessage(refs.loginMessage, "Login request failed.", "error");
    console.error(error);
  }
}

// Bindet Submit-Events für Register/Login.
function bindAuthFormEvents() {
  refs.registerForm?.addEventListener("submit", handleRegisterSubmit);
  refs.loginForm?.addEventListener("submit", handleLoginSubmit);
}

// App-Initialisierung (Startpunkt):
// - Standardansicht setzen
// - Anfangsstatus anzeigen
// - Alle Event-Handler registrieren
function initApp() {
  showAuthForm("register");
  showView("lobby");

  if (refs.mainStatus) {
    refs.mainStatus.textContent =
      "Registrierung/Login, Controller-Bindung und Spielfluss sind aktiviert.";
  }

  bindBasicUiEvents();
  bindAuthFormEvents();
  bindControllerFormEvents();
  bindGameEvents();
  bindHighscoreEvents();
  startLobbyPolling();
  startGameStatusPolling();
  void loadGameOptions();
  updateHighscoreTabsUi();
}

initApp();
