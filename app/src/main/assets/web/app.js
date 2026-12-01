(() => {
  "use strict";

  const SWIPE_THRESHOLD_PX = 40;
  const TAP_MAX_DISTANCE_PX = 20;
  const TAP_MAX_DURATION_MS = 300;
  const LEFT_TAP_RATIO = 0.35;

  const HEARTBEAT_INTERVAL_MS = 15000;
  const PONG_TIMEOUT_MS = 5000;
  const RECONNECT_BASE_MS = 500;
  const RECONNECT_MAX_MS = 5000;

  const STORAGE_KEY_DIRECTION = "futonflip_reading_direction";
  const STORAGE_KEY_SOUND = "futonflip_sound_enabled";

  const statusBtn = document.getElementById("status-btn");
  const statusDot = document.getElementById("status-dot");
  const statusText = document.getElementById("status-text");
  const directionBtn = document.getElementById("direction-btn");
  const soundBtn = document.getElementById("sound-btn");
  const a11yWarning = document.getElementById("a11y-warning");
  const touchPad = document.getElementById("touch-pad");
  const pulseOverlay = document.getElementById("pulse-overlay");
  const hint = document.getElementById("hint");

  let readingDirection =
    localStorage.getItem(STORAGE_KEY_DIRECTION) === "RIGHT_TO_LEFT"
      ? "RIGHT_TO_LEFT"
      : "LEFT_TO_RIGHT";
  let soundEnabled = localStorage.getItem(STORAGE_KEY_SOUND) === "true";

  let ws = null;
  let reconnectAttempt = 0;
  let reconnectTimer = null;
  let heartbeatTimer = null;
  let pongTimeoutTimer = null;
  let pulseTimer = null;
  let audioCtx = null;

  let touchStartX = 0;
  let touchStartY = 0;
  let touchStartTime = 0;
  let touchTracking = false;

  function renderSettings() {
    directionBtn.textContent =
      readingDirection === "RIGHT_TO_LEFT" ? "右綴じ" : "左綴じ";
    soundBtn.textContent = soundEnabled ? "音 ON" : "音 OFF";
  }

  function setConnectionState(state, label) {
    statusDot.classList.remove("dot-connected", "dot-connecting", "dot-disconnected");
    if (state === "connected") {
      statusDot.classList.add("dot-connected");
    } else if (state === "connecting") {
      statusDot.classList.add("dot-connecting");
    } else {
      statusDot.classList.add("dot-disconnected");
    }
    statusText.textContent = label;
  }

  function setAccessibilityWarning(enabled) {
    if (enabled === false) {
      a11yWarning.classList.remove("hidden");
    } else {
      a11yWarning.classList.add("hidden");
    }
  }

  function triggerPulse(kind) {
    if (pulseTimer) {
      clearTimeout(pulseTimer);
    }
    pulseOverlay.className = "pulse-overlay pulse-" + kind;
    pulseTimer = setTimeout(() => {
      pulseOverlay.className = "pulse-overlay";
    }, 140);
  }

  function playSoftClick() {
    if (!soundEnabled) return;
    try {
      const AudioContextClass = window.AudioContext || window.webkitAudioContext;
      if (!AudioContextClass) return;
      if (!audioCtx) {
        audioCtx = new AudioContextClass();
      }
      if (audioCtx.state === "suspended") {
        audioCtx.resume();
      }
      const osc = audioCtx.createOscillator();
      const gain = audioCtx.createGain();
      osc.type = "sine";
      osc.frequency.setValueAtTime(220, audioCtx.currentTime);
      gain.gain.setValueAtTime(0.03, audioCtx.currentTime);
      gain.gain.exponentialRampToValueAtTime(0.0001, audioCtx.currentTime + 0.035);
      osc.connect(gain);
      gain.connect(audioCtx.destination);
      osc.start();
      osc.stop(audioCtx.currentTime + 0.04);
    } catch (_) {
      // オーディオ再生不可時は無視
    }
  }

  function clearHeartbeat() {
    if (heartbeatTimer) {
      clearInterval(heartbeatTimer);
      heartbeatTimer = null;
    }
    if (pongTimeoutTimer) {
      clearTimeout(pongTimeoutTimer);
      pongTimeoutTimer = null;
    }
  }

  function startHeartbeat() {
    clearHeartbeat();
    heartbeatTimer = setInterval(() => {
      if (!ws || ws.readyState !== WebSocket.OPEN) return;
      try {
        ws.send(JSON.stringify({ type: "PING" }));
      } catch (_) {
        forceReconnect();
        return;
      }
      if (pongTimeoutTimer) clearTimeout(pongTimeoutTimer);
      pongTimeoutTimer = setTimeout(() => {
        forceReconnect();
      }, PONG_TIMEOUT_MS);
    }, HEARTBEAT_INTERVAL_MS);
  }

  function wsUrl() {
    const protocol = window.location.protocol === "https:" ? "wss:" : "ws:";
    return protocol + "//" + window.location.host + "/ws";
  }

  function scheduleReconnect() {
    if (reconnectTimer) return;
    const delay = Math.min(
      RECONNECT_BASE_MS * Math.pow(2, reconnectAttempt),
      RECONNECT_MAX_MS
    );
    reconnectAttempt += 1;
    setConnectionState("connecting", "再接続中");
    reconnectTimer = setTimeout(() => {
      reconnectTimer = null;
      connect();
    }, delay);
  }

  function forceReconnect() {
    clearHeartbeat();
    if (reconnectTimer) {
      clearTimeout(reconnectTimer);
      reconnectTimer = null;
    }
    reconnectAttempt = 0;
    if (ws) {
      const old = ws;
      ws = null;
      try {
        old.onclose = null;
        old.onerror = null;
        old.close();
      } catch (_) {
        // ignore
      }
    }
    connect();
  }

  function connect() {
    if (ws && (ws.readyState === WebSocket.OPEN || ws.readyState === WebSocket.CONNECTING)) {
      return;
    }
    setConnectionState("connecting", "接続中");

    let socket;
    try {
      socket = new WebSocket(wsUrl());
    } catch (_) {
      setConnectionState("disconnected", "切断");
      scheduleReconnect();
      return;
    }

    ws = socket;

    socket.onopen = () => {
      if (ws !== socket) return;
      reconnectAttempt = 0;
      setConnectionState("connected", "接続中");
      startHeartbeat();
    };

    socket.onmessage = (event) => {
      if (ws !== socket) return;
      try {
        const msg = JSON.parse(event.data);
        if (typeof msg.accessibilityEnabled === "boolean") {
          setAccessibilityWarning(msg.accessibilityEnabled);
        }
        if (msg.type === "PONG") {
          if (pongTimeoutTimer) {
            clearTimeout(pongTimeoutTimer);
            pongTimeoutTimer = null;
          }
        } else if (msg.type === "ERROR") {
          triggerPulse("error");
        }
      } catch (_) {
        // ignore malformed message
      }
    };

    socket.onerror = () => {
      if (ws !== socket) return;
      setConnectionState("disconnected", "切断");
    };

    socket.onclose = () => {
      if (ws !== socket) return;
      ws = null;
      clearHeartbeat();
      setConnectionState("disconnected", "切断");
      scheduleReconnect();
    };
  }

  function pulseForCommand(command) {
    switch (command) {
      case "NEXT_PAGE":
        return "right";
      case "PREV_PAGE":
        return "left";
      case "SCROLL_DOWN":
        return "down";
      case "SCROLL_UP":
        return "up";
      default:
        return "right";
    }
  }

  function sendCommand(command) {
    hint.classList.add("faded");
    triggerPulse(pulseForCommand(command));
    playSoftClick();

    const payload = JSON.stringify({
      type: command,
      readingDirection: readingDirection,
    });

    if (ws && ws.readyState === WebSocket.OPEN) {
      ws.send(payload);
      return;
    }

    // WebSocket切断中はREST APIへフォールバックしつつ再接続を促す
    fetch("/api/command", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: payload,
    })
      .then((res) => res.json())
      .then((msg) => {
        if (typeof msg.accessibilityEnabled === "boolean") {
          setAccessibilityWarning(msg.accessibilityEnabled);
        }
        if (msg.type === "ERROR") {
          triggerPulse("error");
        }
      })
      .catch(() => {
        triggerPulse("error");
      });

    forceReconnect();
  }

  function classifyGesture(startX, startY, endX, endY, durationMs, padWidth) {
    const dx = endX - startX;
    const dy = endY - startY;
    const absDx = Math.abs(dx);
    const absDy = Math.abs(dy);

    if (absDx > SWIPE_THRESHOLD_PX || absDy > SWIPE_THRESHOLD_PX) {
      if (absDx > absDy) {
        return dx < 0 ? "NEXT_PAGE" : "PREV_PAGE";
      }
      return dy < 0 ? "SCROLL_DOWN" : "SCROLL_UP";
    }

    const distance = Math.hypot(dx, dy);
    if (distance < TAP_MAX_DISTANCE_PX && durationMs < TAP_MAX_DURATION_MS) {
      return endX < padWidth * LEFT_TAP_RATIO ? "PREV_PAGE" : "NEXT_PAGE";
    }

    return null;
  }

  touchPad.addEventListener(
    "touchstart",
    (e) => {
      if (e.touches.length !== 1) {
        touchTracking = false;
        return;
      }
      const touch = e.touches[0];
      touchStartX = touch.clientX;
      touchStartY = touch.clientY;
      touchStartTime = Date.now();
      touchTracking = true;
    },
    { passive: true }
  );

  touchPad.addEventListener(
    "touchmove",
    (e) => {
      e.preventDefault();
    },
    { passive: false }
  );

  touchPad.addEventListener(
    "touchend",
    (e) => {
      if (!touchTracking || e.changedTouches.length === 0) return;
      touchTracking = false;
      const touch = e.changedTouches[0];
      const durationMs = Date.now() - touchStartTime;
      const command = classifyGesture(
        touchStartX,
        touchStartY,
        touch.clientX,
        touch.clientY,
        durationMs,
        touchPad.clientWidth || window.innerWidth
      );
      if (command) {
        sendCommand(command);
      }
    },
    { passive: true }
  );

  touchPad.addEventListener("touchcancel", () => {
    touchTracking = false;
  });

  // デスクトップブラウザからのテスト操作用フォールバック
  let mouseDown = false;
  touchPad.addEventListener("mousedown", (e) => {
    mouseDown = true;
    touchStartX = e.clientX;
    touchStartY = e.clientY;
    touchStartTime = Date.now();
  });

  touchPad.addEventListener("mouseup", (e) => {
    if (!mouseDown) return;
    mouseDown = false;
    const durationMs = Date.now() - touchStartTime;
    const command = classifyGesture(
      touchStartX,
      touchStartY,
      e.clientX,
      e.clientY,
      durationMs,
      touchPad.clientWidth || window.innerWidth
    );
    if (command) {
      sendCommand(command);
    }
  });

  statusBtn.addEventListener("click", () => {
    forceReconnect();
  });

  directionBtn.addEventListener("click", () => {
    readingDirection =
      readingDirection === "LEFT_TO_RIGHT" ? "RIGHT_TO_LEFT" : "LEFT_TO_RIGHT";
    localStorage.setItem(STORAGE_KEY_DIRECTION, readingDirection);
    renderSettings();
  });

  soundBtn.addEventListener("click", () => {
    soundEnabled = !soundEnabled;
    localStorage.setItem(STORAGE_KEY_SOUND, String(soundEnabled));
    renderSettings();
    if (soundEnabled) {
      playSoftClick();
    }
  });

  // スリープ復帰やSafari復帰時に即座に再接続を試行
  document.addEventListener("visibilitychange", () => {
    if (document.visibilityState === "visible") {
      if (!ws || ws.readyState !== WebSocket.OPEN) {
        forceReconnect();
      }
    }
  });

  window.addEventListener("pageshow", () => {
    if (!ws || ws.readyState !== WebSocket.OPEN) {
      forceReconnect();
    }
  });

  window.addEventListener("online", () => {
    forceReconnect();
  });

  renderSettings();
  connect();
})();
