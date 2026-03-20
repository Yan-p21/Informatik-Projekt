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

function initApp() {
  showAuthForm("register");
  showView("lobby");

  if (refs.mainStatus) {
    refs.mainStatus.textContent =
      "Registrierung/Login und Controller-Bindung werden schrittweise aktiviert.";
  }

  bindBasicUiEvents();
}

initApp();
