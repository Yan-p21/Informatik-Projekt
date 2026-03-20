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
};

// Globaler Frontend-Zustand.
// Hier speichern wir laufende Daten wie den eingeloggten User
// und den aktuell ausgewählten Controller.
const appState = {
  currentUsername: null,
  selectedControllerId: null,
  availableControllers: [],
  // Timer-ID für das 1s-Lobby-Polling (setInterval).
  lobbyPollTimerId: null,
  // Letzter bekannter Snapshot aus /api/lobby.
  lobbyPlayers: [],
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

  refs.openWebcontroller?.addEventListener("click", () => {
    window.open("http://localhost:81", "_blank", "popup,width=450,height=700");
  });

  // Manueller Refresh laut Anforderung im Lobby-Panel.
  refs.refreshPlayersBtn?.addEventListener("click", () => {
    void refreshLobbyPlayers(true);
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
    const row = document.createElement("button");
    row.type = "button";
    row.className = "btn btn-outline-light w-100 text-start mb-2";
    row.textContent = `${controllerId} (${controller.controller_type}, ${controller.status})`;

    if (appState.selectedControllerId === controllerId) {
      row.classList.add("active");
    }

    row.addEventListener("click", () => {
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
    card.className = "mb-2 p-2 rounded border";
    card.style.borderColor = "#475569";
    card.style.background = "#0f172a";

    const username = player.username || "unknown";
    const controllerId = player.controllerId || "-";
    const readyLabel = player.ready ? "READY" : "NOT READY";
    const connectedLabel = player.connected ? "CONNECTED" : "DISCONNECTED";

    card.innerHTML = `
      <div class="fw-bold">${username}</div>
      <div class="small text-muted">Controller: ${controllerId}</div>
      <div class="small">${readyLabel} · ${connectedLabel}</div>
    `;

    refs.playersList.appendChild(card);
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
async function loadControllers() {
  if (!refs.controllerList) {
    return;
  }

  setMessage(refs.controllerMessage, "Loading controllers...", "info");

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
      (controller) => controller.assigned_user_id === null
    );

    if (
      appState.selectedControllerId
      && !appState.availableControllers.some((c) => c.controller_id === appState.selectedControllerId)
    ) {
      appState.selectedControllerId = null;
    }

    renderControllerList();
    setMessage(refs.controllerMessage, "Controllers loaded.", "success");
  } catch (error) {
    setMessage(refs.controllerMessage, "Controller loading failed.", "error");
    console.error(error);
  }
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
      "Registrierung/Login und Controller-Bindung werden schrittweise aktiviert.";
  }

  bindBasicUiEvents();
  bindAuthFormEvents();
  bindControllerFormEvents();
  startLobbyPolling();
}

initApp();
