const VIEWS = {
  lobby: "view-lobby",
  game: "view-game",
  evaluation: "view-evaluation",
  highscores: "view-highscores",
};

const VIEW_TITLES = {
  lobby: "🏛 Lobby",
  game: "🎮 Spiel",
  evaluation: "📊 Auswertung",
  highscores: "🏆 Highscores",
};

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
};

const appState = {
  currentUsername: null,
};

const allViews = Object.values(VIEWS)
  .map((id) => document.getElementById(id))
  .filter(Boolean);

const navButtons = {
  lobby: refs.navLobby,
  game: refs.navGame,
  evaluation: refs.navEvaluation,
  highscores: refs.navHighscores,
};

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
}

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

async function postJson(url, payload) {
  const response = await fetch(url, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(payload),
  });

  const bodyText = await response.text();
  return { ok: response.ok, status: response.status, bodyText };
}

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
  } catch (error) {
    setMessage(refs.loginMessage, "Login request failed.", "error");
    console.error(error);
  }
}

function bindAuthFormEvents() {
  refs.registerForm?.addEventListener("submit", handleRegisterSubmit);
  refs.loginForm?.addEventListener("submit", handleLoginSubmit);
}

function initApp() {
  showAuthForm("register");
  showView("lobby");

  if (refs.mainStatus) {
    refs.mainStatus.textContent =
      "Registrierung/Login und Controller-Bindung werden schrittweise aktiviert.";
  }

  bindBasicUiEvents();
  bindAuthFormEvents();
}

initApp();
