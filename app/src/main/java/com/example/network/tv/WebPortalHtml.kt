package com.example.network.tv

object WebPortalHtml {

    fun buildCallPortalHtml(hostName: String, httpsPort: Int = LanTlsProxy.DEFAULT_HTTPS_PORT): String {
        val safeHost = hostName.replace("<", "&lt;").replace(">", "&gt;")
        return """
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
<title>HearthLink Call • $safeHost</title>
<style>
  :root {
    --bg: #111317;
    --card: #1A1D24;
    --border: #2B303B;
    --accent: #E58B58;
    --sage: #5AB8A8;
    --danger: #EF5350;
    --ink: #F2EFE9;
    --muted: #9AA2B1;
  }
  * { box-sizing: border-box; margin: 0; padding: 0; -webkit-tap-highlight-color: transparent; }
  body {
    background: var(--bg);
    color: var(--ink);
    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
    min-height: 100vh;
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    padding: 16px;
  }
  .card {
    width: 100%;
    max-width: 460px;
    background: var(--card);
    border: 1px solid var(--border);
    border-radius: 22px;
    padding: 24px;
    display: flex;
    flex-direction: column;
    gap: 14px;
  }
  .badge {
    display: inline-flex;
    align-items: center;
    gap: 8px;
    font-size: 12px;
    color: var(--sage);
    background: rgba(90, 184, 168, 0.12);
    border: 1px solid rgba(90, 184, 168, 0.3);
    padding: 6px 12px;
    border-radius: 999px;
    align-self: flex-start;
  }
  h1 { font-size: 22px; font-weight: 700; }
  p { font-size: 14px; color: var(--muted); line-height: 1.5; }
  label { font-size: 12px; color: var(--muted); display: block; margin-bottom: 6px; }
  input, select {
    width: 100%;
    background: #12151B;
    color: var(--ink);
    border: 1px solid var(--border);
    border-radius: 12px;
    padding: 11px 14px;
    font-size: 14px;
  }
  .btn-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; margin-top: 6px; }
  button {
    border: none;
    border-radius: 14px;
    padding: 12px 14px;
    font-size: 13px;
    font-weight: 600;
    cursor: pointer;
    color: var(--ink);
    background: #252A34;
    transition: opacity .15s, transform .1s, background .15s;
    white-space: nowrap;
  }
  button:active { transform: scale(0.97); }
  .btn-primary { background: var(--accent); color: #1A0E06; grid-column: span 2; }
  .btn-sage { background: var(--sage); color: #05211D; }
  .btn-danger { background: var(--danger); color: #fff; }
  .btn-muted { background: #363C4A; color: #D7DCE6; }
  .warn-box {
    display: none;
    font-size: 13px;
    background: rgba(229, 139, 88, 0.12);
    border: 1px solid rgba(229, 139, 88, 0.35);
    color: #F9C3A3;
    border-radius: 12px;
    padding: 10px 12px;
    line-height: 1.45;
  }
  #callView {
    display: none;
    position: fixed;
    inset: 0;
    background: #07090C;
    overflow: hidden;
    user-select: none;
  }
  #remoteVideo {
    width: 100%;
    height: 100%;
    object-fit: cover;
    display: block;
    cursor: pointer;
  }
  #localVideo {
    position: fixed;
    top: 16px;
    right: 16px;
    width: 112px;
    height: 158px;
    border-radius: 16px;
    object-fit: cover;
    background: #141820;
    border: 1.5px solid rgba(255,255,255,0.38);
    z-index: 12;
    transition: top 0.25s ease;
  }
  .call-hud {
    position: fixed;
    top: 16px;
    left: 16px;
    background: rgba(17, 19, 23, 0.72);
    backdrop-filter: blur(8px);
    border: 1px solid var(--border);
    padding: 10px 14px;
    border-radius: 14px;
    z-index: 10;
    transition: opacity 0.25s ease, transform 0.25s ease;
  }
  .tap-hint {
    position: fixed;
    top: 50%;
    left: 50%;
    transform: translate(-50%, -50%);
    background: rgba(11, 13, 17, 0.72);
    color: rgba(242, 239, 233, 0.9);
    border-radius: 999px;
    padding: 7px 14px;
    font-size: 12px;
    pointer-events: none;
    opacity: 0;
    transition: opacity 0.3s ease;
    z-index: 9;
  }
  .tap-hint.visible { opacity: 1; }
  .call-bar {
    position: fixed;
    bottom: 20px;
    left: 50%;
    transform: translateX(-50%);
    display: flex;
    flex-wrap: wrap;
    justify-content: center;
    gap: 8px;
    background: rgba(17, 19, 23, 0.84);
    backdrop-filter: blur(10px);
    border: 1px solid var(--border);
    padding: 10px 14px;
    border-radius: 22px;
    z-index: 15;
    max-width: 94vw;
    transition: opacity 0.25s ease, transform 0.25s ease;
  }
  #callView.controls-hidden .call-hud {
    opacity: 0;
    transform: translateY(-20px);
    pointer-events: none;
  }
  #callView.controls-hidden .call-bar {
    opacity: 0;
    transform: translate(-50%, 28px);
    pointer-events: none;
  }
  @media (max-width: 520px) {
    #localVideo { width: 88px; height: 124px; top: 12px; right: 12px; }
    .call-bar { bottom: 14px; padding: 8px 10px; gap: 6px; }
    .call-bar button { padding: 10px 11px; font-size: 12px; border-radius: 12px; }
  }
  .hidden { display: none !important; }
</style>
</head>
<body>
  <div id="lobby" class="card">
    <div class="badge">Encrypted LAN P2P • Token Verified</div>
    <h1>Call with $safeHost</h1>
    <p>Join directly from iPhone, iPad, Mac, or PC browser on the same local network.</p>
    <div id="httpWarn" class="warn-box">
      <div>Your browser restricts camera/mic over plain <b>http://</b>. Switch to HearthLink's built-in local HTTPS link to unlock full video &amp; mic:</div>
      <div style="display:flex;flex-wrap:wrap;gap:8px;margin-top:10px;">
        <button class="btn-primary" style="flex:1;padding:10px 12px;" onclick="switchToHttps()">Open Secure HTTPS (:$httpsPort)</button>
      </div>
      <div style="margin-top:8px;font-size:11px;opacity:0.85;">
        Or on Laptop Chrome HTTP: open <code>chrome://flags/#unsafely-treat-insecure-origin-as-secure</code> and add <code id="originTip"></code>
      </div>
    </div>
    <div>
      <label for="guestName">Your Name / Device</label>
      <input id="guestName" type="text" value="Web Guest" placeholder="e.g. Sara's iPhone">
    </div>
    <div id="cameraRow">
      <label for="cameraSelect">Select Camera</label>
      <select id="cameraSelect"></select>
    </div>
    <div class="btn-grid">
      <button id="btnJoinVideo" class="btn-primary" onclick="joinCall('video')">Join Video + Audio</button>
      <button id="btnJoinAudio" onclick="joinCall('audio')">Voice Only</button>
      <button class="btn-sage" onclick="joinCall('watch')">Watch Only (1-Way)</button>
      <button class="btn-danger" style="grid-column: span 2;" onclick="declineCall()">Decline / Dismiss</button>
    </div>
    <div style="text-align:center;">
      <a id="filesHubAnchor" href="/files" onclick="location.href='/files'+tokenQs;return false;" style="color:var(--sage);font-size:13px;font-weight:600;text-decoration:none;">Browse Shared Wi-Fi Files &rarr;</a>
    </div>
    <p id="lobbyStatus" style="text-align:center;"></p>
  </div>

  <div id="callView" onclick="onStageTap(event)">
    <video id="remoteVideo" autoplay playsinline></video>
    <video id="localVideo" autoplay playsinline muted class="hidden"></video>
    <div id="tapHint" class="tap-hint">Tap video to hide or show controls</div>
    <div class="call-hud">
      <div style="font-weight:700;font-size:15px;">$safeHost</div>
      <div id="callStatus" style="font-size:12px;color:var(--muted);">Connecting...</div>
    </div>
    <div class="call-bar" onclick="event.stopPropagation()">
      <button id="btnMic" onclick="toggleMic(); resetAutoHide()">Mic On</button>
      <button id="btnCam" onclick="toggleCam(); resetAutoHide()">Cam On</button>
      <button id="btnSwitchCam" onclick="cycleCamera(); resetAutoHide()">Switch Cam</button>
      <button id="btnSpeaker" onclick="toggleRemoteMute(); resetAutoHide()">Audio On</button>
      <button id="btnFullscreen" onclick="toggleFullscreen(); resetAutoHide()">Fullscreen</button>
      <button class="btn-danger" onclick="hangupCall()">End</button>
    </div>
  </div>

<script>
  const wsProto = location.protocol === 'https:' ? 'wss:' : 'ws:';
  const pageToken = new URLSearchParams(location.search).get('token') || '';
  const tokenQs = pageToken ? ('?token=' + encodeURIComponent(pageToken)) : '';
  let ws = null;
  let pc = null;
  let localStream = null;
  let videoDevices = [];
  let camIndex = 0;
  let micEnabled = true;
  let camEnabled = true;
  let currentMode = 'video';
  let autoHideTimer = null;
  let hintShownOnce = false;

  function switchToHttps() {
    location.href = 'https://' + location.hostname + ':$httpsPort' + location.pathname + location.search;
  }

  function setControlsHidden(hidden) {
    const view = document.getElementById('callView');
    if (hidden) view.classList.add('controls-hidden');
    else view.classList.remove('controls-hidden');
  }

  function clearAutoHide() {
    if (autoHideTimer) { clearTimeout(autoHideTimer); autoHideTimer = null; }
  }

  function resetAutoHide() {
    clearAutoHide();
    setControlsHidden(false);
    autoHideTimer = setTimeout(() => {
      setControlsHidden(true);
    }, 3800);
  }

  function onStageTap(evt) {
    if (evt && evt.target && evt.target.closest && evt.target.closest('.call-bar')) return;
    const view = document.getElementById('callView');
    const isHidden = view.classList.contains('controls-hidden');
    if (isHidden) {
      resetAutoHide();
    } else {
      clearAutoHide();
      setControlsHidden(true);
    }
  }

  function showTapHintBriefly() {
    if (hintShownOnce) return;
    hintShownOnce = true;
    const el = document.getElementById('tapHint');
    el.classList.add('visible');
    setTimeout(() => el.classList.remove('visible'), 2500);
  }

  async function toggleFullscreen() {
    const view = document.getElementById('callView');
    const doc = document;
    try {
      const isFs = !!(doc.fullscreenElement || doc.webkitFullscreenElement);
      if (!isFs) {
        if (view.requestFullscreen) await view.requestFullscreen();
        else if (view.webkitRequestFullscreen) await view.webkitRequestFullscreen();
      } else {
        if (doc.exitFullscreen) await doc.exitFullscreen();
        else if (doc.webkitExitFullscreen) await doc.webkitExitFullscreen();
      }
    } catch (e) {}
  }

  function updateFullscreenLabel() {
    const btn = document.getElementById('btnFullscreen');
    if (!btn) return;
    const isFs = !!(document.fullscreenElement || document.webkitFullscreenElement);
    btn.textContent = isFs ? 'Exit Full' : 'Fullscreen';
  }
  document.addEventListener('fullscreenchange', updateFullscreenLabel);
  document.addEventListener('webkitfullscreenchange', updateFullscreenLabel);

  async function initDevices() {
    const originTip = document.getElementById('originTip');
    if (originTip) originTip.textContent = location.origin;
    const hasMedia = !!(navigator.mediaDevices && navigator.mediaDevices.getUserMedia);
    if (!hasMedia) {
      document.getElementById('httpWarn').style.display = 'block';
      document.getElementById('cameraRow').style.display = 'none';
      document.getElementById('btnJoinVideo').style.display = 'none';
      document.getElementById('btnJoinAudio').style.display = 'none';
      return;
    }
    try {
      const devices = await navigator.mediaDevices.enumerateDevices();
      videoDevices = devices.filter(d => d.kind === 'videoinput');
      const sel = document.getElementById('cameraSelect');
      sel.innerHTML = '';
      if (videoDevices.length === 0) {
        sel.innerHTML = '<option value="user">Front Camera</option><option value="environment">Back Camera</option>';
      } else {
        videoDevices.forEach((d, idx) => {
          const opt = document.createElement('option');
          opt.value = d.deviceId;
          opt.textContent = d.label || ('Camera ' + (idx + 1));
          sel.appendChild(opt);
        });
      }
    } catch (e) {}
  }
  initDevices();

  function connectWs(onOpen) {
    ws = new WebSocket(wsProto + '//' + location.host + '/web-ws' + tokenQs);
    ws.onopen = onOpen;
    ws.onclose = (evt) => {
      if (evt && evt.code === 1008) {
        document.getElementById('lobbyStatus').textContent = 'Access token expired or invalid. Open link again from host app.';
      }
    };
    ws.onmessage = async (evt) => {
      const msg = JSON.parse(evt.data);
      if (msg.type === 'WEB_ACCEPTED') {
        document.getElementById('callStatus').textContent = 'Negotiating WebRTC...';
        await startOffer();
      } else if (msg.type === 'WEB_REJECTED') {
        cleanupMedia();
        document.getElementById('callView').style.display = 'none';
        document.getElementById('lobby').style.display = 'flex';
        document.getElementById('lobbyStatus').textContent = 'Call declined by host.';
      } else if (msg.type === 'SDP_ANSWER' && msg.sdp && pc) {
        await pc.setRemoteDescription({ type: 'answer', sdp: msg.sdp });
        document.getElementById('callStatus').textContent = 'Connected on LAN';
        showTapHintBriefly();
        resetAutoHide();
      } else if (msg.type === 'SDP_OFFER' && msg.sdp) {
        if (!pc) createPeerConnection();
        await pc.setRemoteDescription({ type: 'offer', sdp: msg.sdp });
        const ans = await pc.createAnswer();
        await pc.setLocalDescription(ans);
        ws.send(JSON.stringify({ type: 'SDP_ANSWER', sdp: ans.sdp }));
        document.getElementById('callStatus').textContent = 'Connected on LAN';
        showTapHintBriefly();
        resetAutoHide();
      } else if (msg.type === 'ICE_CANDIDATE' && msg.candidate && pc) {
        try {
          await pc.addIceCandidate({ candidate: msg.candidate, sdpMid: msg.sdpMid, sdpMLineIndex: msg.sdpMLineIndex || 0 });
        } catch (e) {}
      } else if (msg.type === 'WEB_HANGUP') {
        cleanupMedia();
        document.getElementById('callView').style.display = 'none';
        document.getElementById('lobby').style.display = 'flex';
        document.getElementById('lobbyStatus').textContent = 'Call ended.';
      }
    };
  }

  function createPeerConnection() {
    pc = new RTCPeerConnection({ iceServers: [] });
    pc.ontrack = (e) => {
      const remote = document.getElementById('remoteVideo');
      if (e.streams && e.streams[0]) {
        remote.srcObject = e.streams[0];
      } else {
        const s = remote.srcObject || new MediaStream();
        s.addTrack(e.track);
        remote.srcObject = s;
      }
    };
    pc.onicecandidate = (e) => {
      if (e.candidate && ws && ws.readyState === 1) {
        ws.send(JSON.stringify({
          type: 'ICE_CANDIDATE',
          candidate: e.candidate.candidate,
          sdpMid: e.candidate.sdpMid,
          sdpMLineIndex: e.candidate.sdpMLineIndex
        }));
      }
    };
  }

  async function joinCall(mode) {
    currentMode = mode;
    const guestName = document.getElementById('guestName').value.trim() || 'Web Guest';
    document.getElementById('lobbyStatus').textContent = 'Requesting connection...';

    if (mode === 'video' || mode === 'audio') {
      try {
        const camChoice = document.getElementById('cameraSelect').value;
        const videoConstraint = mode === 'video'
          ? (camChoice === 'user' || camChoice === 'environment'
              ? { facingMode: camChoice, width: { ideal: 640 }, height: { ideal: 480 } }
              : (camChoice ? { deviceId: { exact: camChoice }, width: { ideal: 640 }, height: { ideal: 480 } } : true))
          : false;
        localStream = await navigator.mediaDevices.getUserMedia({ audio: true, video: videoConstraint });
        if (mode === 'video') {
          const lv = document.getElementById('localVideo');
          lv.srcObject = localStream;
          lv.classList.remove('hidden');
        }
      } catch (err) {
        document.getElementById('httpWarn').style.display = 'block';
        document.getElementById('lobbyStatus').textContent = 'Camera/Mic blocked (' + err.message + '). Try Watch Only!';
        return;
      }
    }

    document.getElementById('lobby').style.display = 'none';
    document.getElementById('callView').style.display = 'block';
    setControlsHidden(false);
    document.getElementById('callStatus').textContent = 'Ringing $safeHost...';
    document.getElementById('btnMic').classList.toggle('hidden', mode === 'watch');
    document.getElementById('btnCam').classList.toggle('hidden', mode !== 'video');
    document.getElementById('btnSwitchCam').classList.toggle('hidden', mode !== 'video');

    connectWs(() => {
      ws.send(JSON.stringify({
        type: 'WEB_JOIN',
        mode: 'call',
        guestName: guestName,
        isVideo: mode === 'video',
        sendAudio: mode !== 'watch',
        sendVideo: mode === 'video'
      }));
    });
  }

  async function startOffer() {
    createPeerConnection();
    if (localStream) {
      localStream.getTracks().forEach(t => pc.addTrack(t, localStream));
    }
    if (currentMode === 'watch') {
      pc.addTransceiver('audio', { direction: 'recvonly' });
      pc.addTransceiver('video', { direction: 'recvonly' });
    } else if (currentMode === 'audio') {
      pc.addTransceiver('video', { direction: 'recvonly' });
    }
    const offer = await pc.createOffer();
    await pc.setLocalDescription(offer);
    ws.send(JSON.stringify({ type: 'SDP_OFFER', sdp: offer.sdp }));
  }

  function declineCall() {
    const guestName = document.getElementById('guestName').value.trim() || 'Web Guest';
    connectWs(() => {
      ws.send(JSON.stringify({ type: 'WEB_DECLINE', guestName: guestName }));
      document.getElementById('lobbyStatus').textContent = 'Call declined.';
      setTimeout(() => ws && ws.close(), 300);
    });
  }

  function toggleMic() {
    if (!localStream) return;
    micEnabled = !micEnabled;
    localStream.getAudioTracks().forEach(t => t.enabled = micEnabled);
    const btn = document.getElementById('btnMic');
    btn.textContent = micEnabled ? 'Mic On' : 'Mic Muted';
    btn.classList.toggle('btn-muted', !micEnabled);
  }

  function toggleCam() {
    if (!localStream) return;
    camEnabled = !camEnabled;
    localStream.getVideoTracks().forEach(t => t.enabled = camEnabled);
    const btn = document.getElementById('btnCam');
    btn.textContent = camEnabled ? 'Cam On' : 'Cam Off';
    btn.classList.toggle('btn-muted', !camEnabled);
  }

  async function cycleCamera() {
    if (!localStream || !navigator.mediaDevices) return;
    if (videoDevices.length > 1) {
      camIndex = (camIndex + 1) % videoDevices.length;
      const nextId = videoDevices[camIndex].deviceId;
      const newStream = await navigator.mediaDevices.getUserMedia({ video: { deviceId: { exact: nextId } } });
      const newTrack = newStream.getVideoTracks()[0];
      const sender = pc && pc.getSenders().find(s => s.track && s.track.kind === 'video');
      if (sender) await sender.replaceTrack(newTrack);
      localStream.getVideoTracks().forEach(t => { t.stop(); localStream.removeTrack(t); });
      localStream.addTrack(newTrack);
      document.getElementById('localVideo').srcObject = localStream;
    }
  }

  function toggleRemoteMute() {
    const remote = document.getElementById('remoteVideo');
    remote.muted = !remote.muted;
    const btn = document.getElementById('btnSpeaker');
    btn.textContent = remote.muted ? 'Audio Muted' : 'Audio On';
    btn.classList.toggle('btn-muted', remote.muted);
  }

  function hangupCall() {
    if (ws && ws.readyState === 1) ws.send(JSON.stringify({ type: 'WEB_HANGUP' }));
    cleanupMedia();
    document.getElementById('callView').style.display = 'none';
    document.getElementById('lobby').style.display = 'flex';
  }

  function cleanupMedia() {
    clearAutoHide();
    setControlsHidden(false);
    if (document.fullscreenElement) {
      document.exitFullscreen().catch(() => {});
    }
    if (pc) { pc.close(); pc = null; }
    if (localStream) { localStream.getTracks().forEach(t => t.stop()); localStream = null; }
    document.getElementById('localVideo').classList.add('hidden');
  }
</script>
</body>
</html>
        """.trimIndent()
    }

    fun buildBabyPortalHtml(stationName: String, httpsPort: Int = LanTlsProxy.DEFAULT_HTTPS_PORT): String {
        val safeName = stationName.replace("<", "&lt;").replace(">", "&gt;")
        return """
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
<title>HearthLink Baby Monitor • $safeName</title>
<style>
  :root {
    --bg: #111317;
    --card: #1A1D24;
    --border: #2B303B;
    --accent: #E58B58;
    --sage: #5AB8A8;
    --danger: #EF5350;
    --ink: #F2EFE9;
    --muted: #9AA2B1;
  }
  * { box-sizing: border-box; margin: 0; padding: 0; -webkit-tap-highlight-color: transparent; }
  body {
    background: var(--bg);
    color: var(--ink);
    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
    min-height: 100vh;
    padding: 16px;
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 14px;
  }
  .panel {
    width: 100%;
    max-width: 560px;
    background: var(--card);
    border: 1px solid var(--border);
    border-radius: 20px;
    padding: 18px;
    display: flex;
    flex-direction: column;
    gap: 12px;
  }
  .row { display: flex; justify-content: space-between; align-items: center; gap: 10px; }
  .pill {
    font-size: 12px;
    padding: 5px 11px;
    border-radius: 999px;
    background: rgba(90, 184, 168, 0.14);
    color: var(--sage);
    border: 1px solid rgba(90, 184, 168, 0.3);
  }
  .alert-banner {
    display: none;
    background: rgba(239, 83, 80, 0.16);
    border: 1px solid var(--danger);
    color: #FFB4B2;
    padding: 12px 14px;
    border-radius: 14px;
    font-weight: 600;
  }
  .warn-box {
    display: none;
    font-size: 13px;
    background: rgba(229, 139, 88, 0.12);
    border: 1px solid rgba(229, 139, 88, 0.35);
    color: #F9C3A3;
    border-radius: 12px;
    padding: 10px 12px;
    line-height: 1.45;
  }
  .video-stage {
    position: relative;
    width: 100%;
    border-radius: 16px;
    overflow: hidden;
    background: #080A0D;
    border: 1px solid var(--border);
  }
  .video-stage video {
    width: 100%;
    aspect-ratio: 4 / 3;
    display: block;
    object-fit: cover;
    cursor: pointer;
  }
  .stage-fs-btn {
    position: absolute;
    right: 10px;
    bottom: 10px;
    background: rgba(17, 19, 23, 0.78);
    color: var(--ink);
    border: 1px solid var(--border);
    padding: 7px 12px;
    font-size: 12px;
    border-radius: 10px;
    transition: opacity 0.25s ease;
  }
  .video-stage.controls-hidden .stage-fs-btn { opacity: 0; pointer-events: none; }
  .bar-bg { height: 8px; background: #101318; border-radius: 999px; overflow: hidden; }
  .bar-fill { height: 100%; width: 0%; background: var(--sage); transition: width .2s; }
  button {
    border: none;
    border-radius: 14px;
    padding: 13px 16px;
    font-size: 14px;
    font-weight: 600;
    cursor: pointer;
    color: var(--ink);
    background: #252A34;
  }
  .btn-primary { background: var(--accent); color: #1B0F06; }
  .btn-talk { background: var(--sage); color: #04211D; user-select: none; -webkit-user-select: none; }
  .btn-talk.active { background: var(--accent); color: #1B0F06; }
  .btn-danger { background: var(--danger); color: #fff; }
</style>
</head>
<body>
  <div class="panel">
    <div class="row">
      <div>
        <div style="font-size:19px;font-weight:700;">$safeName</div>
        <div style="font-size:12px;color:var(--muted);">LAN Web Baby Monitor • Token Protected</div>
      </div>
      <div id="armedPill" class="pill">Connected</div>
    </div>

    <div id="alertBox" class="alert-banner"></div>
    <div id="babyHttpWarn" class="warn-box">
      <div>For Push-to-Talk microphone in a browser, switch to the built-in local HTTPS link:</div>
      <button class="btn-primary" style="width:100%;margin-top:8px;padding:10px 12px;" onclick="location.href='https://'+location.hostname+':$httpsPort/baby'+location.search">Open Secure HTTPS (:$httpsPort)</button>
    </div>

    <div id="videoStage" class="video-stage" onclick="toggleStageOverlay(event)">
      <video id="nurseryVideo" autoplay playsinline></video>
      <button id="babyFsBtn" class="stage-fs-btn" onclick="event.stopPropagation(); toggleBabyFullscreen()">Fullscreen</button>
    </div>

    <div class="row" style="font-size:13px;">
      <span>Motion</span>
      <span id="motionTxt">0%</span>
    </div>
    <div class="bar-bg"><div id="motionBar" class="bar-fill"></div></div>

    <div class="row" style="font-size:13px;">
      <span id="audioLabel">Sound: Quiet</span>
      <span id="dbTxt">-60 dBFS</span>
    </div>

    <div style="display:flex;flex-wrap:wrap;gap:10px;">
      <button id="btnWatch" class="btn-primary" style="flex:1;" onclick="startWatch(false)">Watch &amp; Listen</button>
      <button id="btnWatchTalk" class="btn-sage" style="flex:1;" onclick="startWatch(true)">Watch + Soothing Mic</button>
      <button id="btnSwitchBabyCam" onclick="switchBabyCamera()">Flip Cam (<span id="camFacingBadge">BACK</span>)</button>
      <button id="btnStop" class="btn-danger" style="display:none;" onclick="stopWatch()">Disconnect</button>
    </div>

    <button id="btnHoldTalk" class="btn-talk" style="display:none;"
      onmousedown="setPtt(true)" onmouseup="setPtt(false)" onmouseleave="setPtt(false)"
      ontouchstart="event.preventDefault();setPtt(true)" ontouchend="setPtt(false)">
      Hold to Talk (Mic Muted by Default)
    </button>
  </div>

<script>
  const wsProto = location.protocol === 'https:' ? 'wss:' : 'ws:';
  const pageToken = new URLSearchParams(location.search).get('token') || '';
  const tokenQs = pageToken ? ('?token=' + encodeURIComponent(pageToken)) : '';
  const babyWs = new WebSocket(wsProto + '//' + location.host + '/baby-ws' + tokenQs);
  let webWs = null;
  let pc = null;
  let localMicStream = null;
  let audioTrack = null;

  function toggleStageOverlay() {
    document.getElementById('videoStage').classList.toggle('controls-hidden');
  }

  async function toggleBabyFullscreen() {
    const stage = document.getElementById('videoStage');
    try {
      const isFs = !!(document.fullscreenElement || document.webkitFullscreenElement);
      if (!isFs) {
        if (stage.requestFullscreen) await stage.requestFullscreen();
        else if (stage.webkitRequestFullscreen) await stage.webkitRequestFullscreen();
      } else {
        if (document.exitFullscreen) await document.exitFullscreen();
        else if (document.webkitExitFullscreen) await document.webkitExitFullscreen();
      }
    } catch (e) {}
  }

  document.addEventListener('fullscreenchange', () => {
    const btn = document.getElementById('babyFsBtn');
    if (btn) btn.textContent = document.fullscreenElement ? 'Exit Full' : 'Fullscreen';
  });

  function switchBabyCamera() {
    if (babyWs && babyWs.readyState === 1) {
      babyWs.send(JSON.stringify({ type: 'SWITCH_CAMERA' }));
    }
  }

  babyWs.onmessage = (evt) => {
    const data = JSON.parse(evt.data);
    if (data.type === 'TELEMETRY') {
      const m = Math.round((data.motion || 0) * 100);
      document.getElementById('motionTxt').textContent = m + '%';
      document.getElementById('motionBar').style.width = Math.min(100, m) + '%';
      document.getElementById('dbTxt').textContent = Math.round(data.db || -60) + ' dBFS';
      document.getElementById('audioLabel').textContent = 'Sound: ' + (data.label || 'Quiet');
      document.getElementById('armedPill').textContent = data.armed ? 'Station Armed' : 'Standby';
      if (data.cameraFacing) {
        const badge = document.getElementById('camFacingBadge');
        if (badge) badge.textContent = data.cameraFacing;
      }
    } else if (data.type === 'BABY_ALERT') {
      const box = document.getElementById('alertBox');
      box.style.display = 'block';
      box.textContent = (data.alertType || 'ALERT') + ': ' + (data.message || 'Activity in nursery!');
      if (data.cameraFacing) {
        const badge = document.getElementById('camFacingBadge');
        if (badge) badge.textContent = data.cameraFacing;
      }
      playChime();
    }
  };

  function playChime() {
    try {
      const ctx = new (window.AudioContext || window.webkitAudioContext)();
      const osc = ctx.createOscillator();
      const gain = ctx.createGain();
      osc.frequency.value = 660;
      gain.gain.value = 0.08;
      osc.connect(gain);
      gain.connect(ctx.destination);
      osc.start();
      setTimeout(() => { osc.stop(); ctx.close(); }, 350);
    } catch (e) {}
  }

  async function startWatch(withMic) {
    if (withMic && !(navigator.mediaDevices && navigator.mediaDevices.getUserMedia)) {
      document.getElementById('babyHttpWarn').style.display = 'block';
      withMic = false;
    }
    if (withMic && navigator.mediaDevices && navigator.mediaDevices.getUserMedia) {
      try {
        localMicStream = await navigator.mediaDevices.getUserMedia({ audio: true, video: false });
        audioTrack = localMicStream.getAudioTracks()[0];
        if (audioTrack) audioTrack.enabled = false;
      } catch (e) {
        document.getElementById('babyHttpWarn').style.display = 'block';
        withMic = false;
      }
    } else {
      withMic = false;
    }

    document.getElementById('btnWatch').style.display = 'none';
    document.getElementById('btnWatchTalk').style.display = 'none';
    document.getElementById('btnStop').style.display = 'inline-block';
    document.getElementById('btnHoldTalk').style.display = withMic ? 'block' : 'none';

    webWs = new WebSocket(wsProto + '//' + location.host + '/web-ws' + tokenQs);
    webWs.onopen = () => {
      webWs.send(JSON.stringify({
        type: 'WEB_JOIN',
        mode: 'baby',
        guestName: 'Web Parent',
        isVideo: true,
        sendAudio: withMic,
        sendVideo: false
      }));
    };
    webWs.onmessage = async (evt) => {
      const msg = JSON.parse(evt.data);
      if (msg.type === 'WEB_ACCEPTED') {
        pc = new RTCPeerConnection({ iceServers: [] });
        pc.ontrack = (e) => {
          const v = document.getElementById('nurseryVideo');
          if (e.streams && e.streams[0]) v.srcObject = e.streams[0];
          else {
            const s = v.srcObject || new MediaStream();
            s.addTrack(e.track);
            v.srcObject = s;
          }
        };
        pc.onicecandidate = (e) => {
          if (e.candidate) {
            webWs.send(JSON.stringify({
              type: 'ICE_CANDIDATE',
              candidate: e.candidate.candidate,
              sdpMid: e.candidate.sdpMid,
              sdpMLineIndex: e.candidate.sdpMLineIndex
            }));
          }
        };
        if (audioTrack) pc.addTrack(audioTrack, localMicStream);
        else pc.addTransceiver('audio', { direction: 'recvonly' });
        pc.addTransceiver('video', { direction: 'recvonly' });
        const offer = await pc.createOffer();
        await pc.setLocalDescription(offer);
        webWs.send(JSON.stringify({ type: 'SDP_OFFER', sdp: offer.sdp }));
      } else if (msg.type === 'SDP_ANSWER' && msg.sdp && pc) {
        await pc.setRemoteDescription({ type: 'answer', sdp: msg.sdp });
      } else if (msg.type === 'ICE_CANDIDATE' && msg.candidate && pc) {
        try { await pc.addIceCandidate({ candidate: msg.candidate, sdpMid: msg.sdpMid, sdpMLineIndex: msg.sdpMLineIndex || 0 }); } catch (e) {}
      } else if (msg.type === 'WEB_HANGUP') {
        stopWatch();
      }
    };
  }

  function setPtt(active) {
    if (!audioTrack) return;
    audioTrack.enabled = active;
    const btn = document.getElementById('btnHoldTalk');
    btn.classList.toggle('active', active);
    btn.textContent = active ? 'Talking to Nursery...' : 'Hold to Talk (Mic Muted by Default)';
    if (webWs && webWs.readyState === 1) {
      webWs.send(JSON.stringify({ type: 'WEB_PTT', pttActive: active }));
    }
  }

  function stopWatch() {
    if (webWs && webWs.readyState === 1) webWs.send(JSON.stringify({ type: 'WEB_HANGUP' }));
    if (webWs) { webWs.close(); webWs = null; }
    if (pc) { pc.close(); pc = null; }
    if (localMicStream) { localMicStream.getTracks().forEach(t => t.stop()); localMicStream = null; }
    audioTrack = null;
    document.getElementById('btnWatch').style.display = 'inline-block';
    document.getElementById('btnWatchTalk').style.display = 'inline-block';
    document.getElementById('btnStop').style.display = 'none';
    document.getElementById('btnHoldTalk').style.display = 'none';
  }
</script>
</body>
</html>
        """.trimIndent()
    }

    fun buildTvReceiverHtml(callerName: String): String {
        val safeCaller = callerName.replace("<", "&lt;").replace(">", "&gt;")
        return """
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>HearthLink TV Viewer</title>
<style>
  * { box-sizing: border-box; margin: 0; padding: 0; }
  body { background: #0B0D11; color: #F2EFE9; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; height: 100vh; width: 100vw; overflow: hidden; display: flex; align-items: center; justify-content: center; }
  video { width: 100%; height: 100%; object-fit: contain; background: #000; }
  .hud { position: fixed; top: 24px; left: 24px; background: rgba(17,19,23,0.78); border: 1px solid rgba(229,139,88,0.4); padding: 12px 20px; border-radius: 14px; display: flex; align-items: center; gap: 12px; transition: opacity 0.25s ease; }
  .status-overlay { position: fixed; bottom: 28px; right: 28px; background: rgba(17,19,23,0.75); padding: 8px 14px; border-radius: 10px; font-size: 14px; color: #9AA2B1; transition: opacity 0.25s ease; }
  body.controls-hidden .hud, body.controls-hidden .status-overlay { opacity: 0; pointer-events: none; }
  .dot { width: 10px; height: 10px; border-radius: 50%; background: #E58B58; }
</style>
</head>
<body onclick="document.body.classList.toggle('controls-hidden')">
  <video id="tvVideo" autoplay playsinline muted></video>
  <div class="hud"><div class="dot"></div><div><div style="font-weight:700;font-size:16px;">HearthLink TV &bull; $safeCaller</div><div style="font-size:12px;color:#9AA2B1;">Receive-only LAN relay (Audio stays on phone)</div></div></div>
  <div id="status" class="status-overlay">Connecting to phone...</div>
  <script>
    const videoEl = document.getElementById('tvVideo');
    const statusEl = document.getElementById('status');
    const wsProto = location.protocol === 'https:' ? 'wss:' : 'ws:';
    const pageToken = new URLSearchParams(location.search).get('token') || '';
    const tokenQs = pageToken ? ('?token=' + encodeURIComponent(pageToken)) : '';
    const ws = new WebSocket(wsProto + '//' + location.host + '/tv-ws' + tokenQs);
    let pc = null;
    function createPc() {
      pc = new RTCPeerConnection({ iceServers: [] });
      pc.ontrack = (event) => {
        videoEl.srcObject = (event.streams && event.streams[0]) ? event.streams[0] : new MediaStream([event.track]);
        statusEl.textContent = 'Live LAN Stream Active';
        setTimeout(() => document.body.classList.add('controls-hidden'), 3500);
      };
      pc.onicecandidate = (event) => {
        if (event.candidate) ws.send(JSON.stringify({ type: 'ICE_CANDIDATE', candidate: event.candidate.candidate, sdpMid: event.candidate.sdpMid, sdpMLineIndex: event.candidate.sdpMLineIndex }));
      };
    }
    ws.onopen = () => { createPc(); ws.send(JSON.stringify({ type: 'TV_READY' })); };
    ws.onmessage = async (msg) => {
      const data = JSON.parse(msg.data);
      if (data.type === 'SDP_OFFER' && data.sdp) {
        if (!pc) createPc();
        await pc.setRemoteDescription({ type: 'offer', sdp: data.sdp });
        const answer = await pc.createAnswer();
        await pc.setLocalDescription(answer);
        ws.send(JSON.stringify({ type: 'SDP_ANSWER', sdp: answer.sdp }));
      } else if (data.type === 'ICE_CANDIDATE' && data.candidate && pc) {
        try { await pc.addIceCandidate({ candidate: data.candidate, sdpMid: data.sdpMid, sdpMLineIndex: data.sdpMLineIndex || 0 }); } catch (e) {}
      }
    };
  </script>
</body>
</html>
        """.trimIndent()
    }
}
