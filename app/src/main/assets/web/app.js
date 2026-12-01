(() => {
  "use strict";

  const SWIPE_THRESHOLD_PX = 40;
  const TAP_MAX_DISTANCE_PX = 20;
  const TAP_MAX_DURATION_MS = 300;
  const LEFT_TAP_RATIO = 0.35;

  const CURSOR_TAP_MAX_DISTANCE_PX = 12;
  const CURSOR_TAP_MAX_DURATION_MS = 260;

  const HEARTBEAT_INTERVAL_MS = 15000;
  const PONG_TIMEOUT_MS = 5000;
  const RECONNECT_BASE_MS = 500;
  const RECONNECT_MAX_MS = 5000;

  const STORAGE_KEY_DIRECTION = "futonflip_reading_direction";
  const STORAGE_KEY_SOUND = "futonflip_sound_enabled";

  const statusBtn = document.getElementById("status-btn");
  const statusDot = document.getElementById("status-dot");
  const statusText = document.getElementById("status-text");
  const modeBtn = document.getElementById("mode-btn");
  const directionBtn = document.getElementById("direction-btn");
  const soundBtn = document.getElementById("sound-btn");
  const a11yWarning = document.getElementById("a11y-warning");
  const touchPad = document.getElementById("touch-pad");
  const pulseOverlay = document.getElementById("pulse-overlay");
  const hint = document.getElementById("hint");
  const cursorNav = document.getElementById("cursor-nav");
  const navBackBtn = document.getElementById("nav-back-btn");
  const navHomeBtn = document.getElementById("nav-home-btn");

  let mode = "reading"; // "reading" | "cursor"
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

  // 読書モード用タッチ状態
  let touchStartX = 0;
  let touchStartY = 0;
  let touchStartTime = 0;
  let touchTracking = false;

  // カーソルモード用トラックパッド状態
  let lastCursorTouchX = 0;
  let lastCursorTouchY = 0;
  let cursorTotalDist = 0;
  let pendingDx = 0;
  let pendingDy = 0;
  let moveRafId = null;
  let twoFingerActive = false;
  let twoFingerStartY = null;
  let twoFingerLastY = null;

  function renderSettings() {
    const isCursor = mode === "cursor";
    modeBtn.textContent = isCursor ? "カーソル" : "読書";
    modeBtn.classList.toggle("active", isCursor);
    directionBtn.classList.toggle("hidden", isCursor);
    cursorNav.classList.toggle("hidden", !isCursor);

    directionBtn.textContent =
      readingDirection === "RIGHT_TO_LEFT" ? "右綴じ" : "左綴じ";
    soundBtn.textContent = soundEnabled ? "音 ON" : "音 OFF";

    hint.classList.remove("faded");
    if (isCursor) {
      hint.innerHTML =
        "<p>1本指ドラッグ : カーソル移動</p>" +
        "<p>タップ : クリック</p>" +
        "<p>2本指上下スワイプ : スクロール</p>";
    } else {
      hint.innerHTML =
        "<p>右タップ / 左スワイプ : 次へ</p>" +
        "<p>左タップ / 右スワイプ : 前へ</p>" +
        "<p>上下スワイプ : スクロール</p>";
    }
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
      case "CURSOR_CLICK":
      case "NAV_BACK":
      case "NAV_HOME":
        return "center";
      default:
        return null;
    }
  }

  function sendPayload(obj, withFeedback) {
    if (withFeedback) {
      hint.classList.add("faded");
      const pulse = pulseForCommand(obj.type);
      if (pulse) triggerPulse(pulse);
      playSoftClick();
    }

    const payload = JSON.stringify(obj);

    if (ws && ws.readyState === WebSocket.OPEN) {
      ws.send(payload);
      return;
    }

    // CURSOR_MOVEは切断中にREST連打しない
    if (obj.type === "CURSOR_MOVE") {
      return;
    }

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

  function sendCommand(command, extra) {
    sendPayload(
      Object.assign(
        {
          type: command,
          readingDirection: readingDirection,
        },
        extra || {}
      ),
      command !== "CURSOR_HIDE"
    );
  }

  function computeScrollRatio(absDy, padHeight) {
    const height = Math.max(padHeight || window.innerHeight || 600, 200);
    const raw = (absDy / height) * 0.85;
    return Math.round(Math.min(0.40, Math.max(0.12, raw)) * 1000) / 1000;
  }

  function queueCursorMove(dx, dy) {
    hint.classList.add("faded");
    pendingDx += dx;
    pendingDy += dy;
    if (moveRafId !== null) return;
    moveRafId = requestAnimationFrame(() => {
      moveRafId = null;
      if (pendingDx === 0 && pendingDy === 0) return;
      const sendDx = pendingDx;
      const sendDy = pendingDy;
      pendingDx = 0;
      pendingDy = 0;
      sendPayload(
        {
          type: "CURSOR_MOVE",
          dx: sendDx,
          dy: sendDy,
        },
        false
      );
    });
  }

  function classifyReadingGesture(startX, startY, endX, endY, durationMs, padWidth, padHeight) {
    const dx = endX - startX;
    const dy = endY - startY;
    const absDx = Math.abs(dx);
    const absDy = Math.abs(dy);

    if (absDx > SWIPE_THRESHOLD_PX || absDy > SWIPE_THRESHOLD_PX) {
      if (absDx > absDy) {
        return { command: dx < 0 ? "NEXT_PAGE" : "PREV_PAGE" };
      }
      return {
        command: dy < 0 ? "SCROLL_DOWN" : "SCROLL_UP",
        extra: { scrollRatio: computeScrollRatio(absDy, padHeight) },
      };
    }

    const distance = Math.hypot(dx, dy);
    if (distance < TAP_MAX_DISTANCE_PX && durationMs < TAP_MAX_DURATION_MS) {
      return { command: endX < padWidth * LEFT_TAP_RATIO ? "PREV_PAGE" : "NEXT_PAGE" };
    }

    return null;
  }

  touchPad.addEventListener(
    "touchstart",
    (e) => {
      if (mode === "cursor") {
        if (e.touches.length === 2) {
          touchTracking = false;
          const avgY = (e.touches[0].clientY + e.touches[1].clientY) / 2;
          twoFingerActive = true;
          twoFingerStartY = avgY;
          twoFingerLastY = avgY;
          return;
        }
        if (e.touches.length !== 1) {
          touchTracking = false;
          twoFingerActive = false;
          twoFingerStartY = null;
          twoFingerLastY = null;
          return;
        }
        const touch = e.touches[0];
        touchStartX = touch.clientX;
        touchStartY = touch.clientY;
        lastCursorTouchX = touch.clientX;
        lastCursorTouchY = touch.clientY;
        touchStartTime = Date.now();
        cursorTotalDist = 0;
        touchTracking = true;
        twoFingerActive = false;
        twoFingerStartY = null;
        twoFingerLastY = null;
        return;
      }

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
      if (mode !== "cursor") return;

      if (e.touches.length === 2 && twoFingerActive) {
        twoFingerLastY = (e.touches[0].clientY + e.touches[1].clientY) / 2;
        return;
      }

      if (!touchTracking || e.touches.length !== 1) return;
      const touch = e.touches[0];
      const dx = touch.clientX - lastCursorTouchX;
      const dy = touch.clientY - lastCursorTouchY;
      lastCursorTouchX = touch.clientX;
      lastCursorTouchY = touch.clientY;
      cursorTotalDist += Math.hypot(dx, dy);
      if (dx !== 0 || dy !== 0) {
        queueCursorMove(dx, dy);
      }
    },
    { passive: false }
  );

  touchPad.addEventListener(
    "touchend",
    (e) => {
      if (twoFingerActive && e.touches.length < 2) {
        const startY = twoFingerStartY;
        const endY = twoFingerLastY;
        twoFingerActive = false;
        twoFingerStartY = null;
        twoFingerLastY = null;
        touchTracking = false;
        if (startY !== null && endY !== null) {
          const dy = endY - startY;
          if (Math.abs(dy) > SWIPE_THRESHOLD_PX) {
            const ratio = computeScrollRatio(
              Math.abs(dy),
              touchPad.clientHeight || window.innerHeight
            );
            sendCommand(dy < 0 ? "SCROLL_DOWN" : "SCROLL_UP", { scrollRatio: ratio });
          }
        }
        return;
      }
      if (!touchTracking || e.changedTouches.length === 0) return;
      touchTracking = false;
      const touch = e.changedTouches[0];
      const durationMs = Date.now() - touchStartTime;

      if (mode === "cursor") {
        if (
          cursorTotalDist < CURSOR_TAP_MAX_DISTANCE_PX &&
          durationMs < CURSOR_TAP_MAX_DURATION_MS
        ) {
          sendCommand("CURSOR_CLICK");
        }
        return;
      }

      const gesture = classifyReadingGesture(
        touchStartX,
        touchStartY,
        touch.clientX,
        touch.clientY,
        durationMs,
        touchPad.clientWidth || window.innerWidth,
        touchPad.clientHeight || window.innerHeight
      );
      if (gesture) {
        sendCommand(gesture.command, gesture.extra);
      }
    },
    { passive: true }
  );

  touchPad.addEventListener("touchcancel", () => {
    touchTracking = false;
    twoFingerActive = false;
    twoFingerStartY = null;
    twoFingerLastY = null;
  });

  // デスクトップブラウザからのテスト操作用フォールバック
  let mouseDown = false;
  touchPad.addEventListener("mousedown", (e) => {
    mouseDown = true;
    touchStartX = e.clientX;
    touchStartY = e.clientY;
    lastCursorTouchX = e.clientX;
    lastCursorTouchY = e.clientY;
    touchStartTime = Date.now();
    cursorTotalDist = 0;
  });

  touchPad.addEventListener("mousemove", (e) => {
    if (!mouseDown || mode !== "cursor") return;
    const dx = e.clientX - lastCursorTouchX;
    const dy = e.clientY - lastCursorTouchY;
    lastCursorTouchX = e.clientX;
    lastCursorTouchY = e.clientY;
    cursorTotalDist += Math.hypot(dx, dy);
    if (dx !== 0 || dy !== 0) {
      queueCursorMove(dx, dy);
    }
  });

  touchPad.addEventListener("mouseup", (e) => {
    if (!mouseDown) return;
    mouseDown = false;
    const durationMs = Date.now() - touchStartTime;
    if (mode === "cursor") {
      if (
        cursorTotalDist < CURSOR_TAP_MAX_DISTANCE_PX &&
        durationMs < CURSOR_TAP_MAX_DURATION_MS
      ) {
        sendCommand("CURSOR_CLICK");
      }
      return;
    }

    const gesture = classifyReadingGesture(
      touchStartX,
      touchStartY,
      e.clientX,
      e.clientY,
      durationMs,
      touchPad.clientWidth || window.innerWidth,
      touchPad.clientHeight || window.innerHeight
    );
    if (gesture) {
      sendCommand(gesture.command, gesture.extra);
    }
  });

  statusBtn.addEventListener("click", () => {
    forceReconnect();
  });

  modeBtn.addEventListener("click", () => {
    if (mode === "reading") {
      mode = "cursor";
      // 切替直後にAndroid側画面中央へカーソルを表示
      queueCursorMove(0.01, 0);
    } else {
      mode = "reading";
      sendCommand("CURSOR_HIDE");
    }
    renderSettings();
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

  navBackBtn.addEventListener("click", () => {
    sendCommand("NAV_BACK");
  });

  navHomeBtn.addEventListener("click", () => {
    sendCommand("NAV_HOME");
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
