package com.example.server

/**
 * Self-contained, zero-CDN, reverse-proxy friendly (pure relative paths) dark Web Console
 * for QuietGuard. Uses safe DOM construction (textContent / createElement, zero dynamic innerHTML).
 */
object WebConsoleHtml {

    val HTML: String = """
<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>BlackBox · 远程控制台</title>
<style>
:root{--bg:#0B0F14;--surf:#131A22;--elev:#1A232E;--line:#24303F;--cyan:#2DD4BF;--amber:#F59E0B;--green:#22C55E;--red:#EF4444;--txt:#E6EDF5;--muted:#94A3B8}
*{box-sizing:border-box}
body{margin:0;background:var(--bg);color:var(--txt);font-family:system-ui,-apple-system,sans-serif;line-height:1.45}
.wrap{max-width:1120px;margin:0 auto;padding:16px}
.card{background:var(--surf);border:1px solid var(--line);border-radius:14px;padding:16px;margin-bottom:14px}
.row{display:flex;flex-wrap:wrap;gap:10px;align-items:center;justify-content:space-between}
.pills{display:flex;flex-wrap:wrap;gap:8px;align-items:center}
.pill{font-family:ui-monospace,monospace;font-size:12px;padding:4px 10px;border-radius:999px;background:var(--elev);border:1px solid var(--line);color:var(--txt)}
.pill.cyan{border-color:rgba(45,212,191,.45);color:var(--cyan)}
.pill.amber{border-color:rgba(245,158,11,.45);color:var(--amber)}
.pill.green{border-color:rgba(34,197,94,.45);color:var(--green)}
.pill.red{border-color:rgba(239,68,68,.55);color:var(--red)}
button,input,select{font:inherit;border-radius:10px;border:1px solid var(--line);background:var(--elev);color:var(--txt);padding:8px 14px;min-height:40px}
button{cursor:pointer;transition:opacity .15s}
button:hover{opacity:.9}
button.primary{background:var(--cyan);color:#03201C;border-color:var(--cyan);font-weight:600}
button.danger{background:var(--red);color:#fff;border-color:var(--red)}
button.tab.active{background:rgba(45,212,191,.16);border-color:var(--cyan);color:var(--cyan)}
.hidden{display:none!important}
.stage{position:relative;width:100%;min-height:280px;max-height:540px;background:#05080B;border-radius:10px;overflow:hidden;display:flex;align-items:center;justify-content:center}
.stage video,.stage img{width:100%;max-height:520px;object-fit:contain;display:block}
.empty-msg{padding:28px;text-align:center;color:var(--muted);font-size:14px}
canvas.timeline{width:100%;height:108px;display:block;border-radius:10px;background:#070A0E;cursor:pointer;touch-action:none}
.ticks{display:flex;justify-content:space-between;font-family:ui-monospace,monospace;font-size:11px;color:var(--muted);margin-bottom:6px}
.seg-list{display:flex;flex-direction:column;gap:8px;max-height:320px;overflow:auto;margin-top:10px}
.seg-item{display:flex;flex-wrap:wrap;gap:8px;align-items:center;justify-content:space-between;padding:10px 12px;border-radius:10px;background:var(--elev);border:1px solid var(--line)}
.seg-meta{font-family:ui-monospace,monospace;font-size:13px}
.seg-sub{font-size:12px;color:var(--muted)}
.login-box{max-width:380px;margin:12vh auto}
.mono{font-family:ui-monospace,monospace}
.err{color:var(--red);font-size:13px;margin-top:8px}
</style>
</head>
<body>
<div id="loginView" class="wrap login-box hidden">
  <div class="card">
    <h2 style="margin:0 0 6px">BlackBox · 访问验证</h2>
    <p style="margin:0 0 14px;color:var(--muted);font-size:13px">请输入平板端设置的远程访问密码。</p>
    <input id="pwdInput" type="password" placeholder="输入访问密码" style="width:100%;margin-bottom:10px" autocomplete="current-password">
    <button id="loginBtn" class="primary" style="width:100%">登录控制台</button>
    <div id="loginErr" class="err hidden"></div>
  </div>
</div>

<div id="appView" class="wrap hidden">
  <div class="card">
    <div class="row">
      <div>
        <h2 style="margin:0 0 6px;font-size:20px">BlackBox · 远程控制台</h2>
        <div id="statusPills" class="pills"></div>
      </div>
      <div class="pills">
        <button id="tabTimeline" class="tab active">双轨时间轴与回放</button>
        <button id="tabLive" class="tab">按需实时画面</button>
        <button id="logoutBtn" class="hidden">退出登录</button>
      </div>
    </div>
  </div>

  <div id="livePane" class="hidden">
    <div class="card">
      <div class="row" style="margin-bottom:12px">
        <div>
          <strong>按需低功耗实时画面（约 3 fps）</strong>
          <div style="font-size:12px;color:var(--muted)">仅在点击连接时唤醒平板相机抽帧；断开或切换页面后自动零功耗关闭。</div>
        </div>
        <div class="pills">
          <button id="connectLiveBtn" class="primary">连接实时画面</button>
          <button id="stopLiveBtn" class="hidden">断开省电</button>
        </div>
      </div>
      <div class="stage">
        <img id="liveImg" class="hidden" alt="实时画面">
        <div id="livePlaceholder" class="empty-msg">实时画面默认关闭以节省平板电量。点击右上角「连接实时画面」按需开启。</div>
      </div>
    </div>
  </div>

  <div id="timelinePane">
    <div class="card">
      <div class="row" style="margin-bottom:12px">
        <div class="pills">
          <button id="prevDayBtn">前一天</button>
          <input id="datePicker" type="date" class="mono">
          <button id="nextDayBtn">后一天</button>
          <button id="todayBtn">今天</button>
          <button id="refreshBtn">刷新</button>
        </div>
        <div class="pills">
          <span id="cursorLabel" class="pill red">00:00:00</span>
          <span id="trackAlignLabel" class="pill">等待定位</span>
        </div>
      </div>

      <div class="stage" style="margin-bottom:12px">
        <video id="vidPlayer" class="hidden" muted playsinline preload="metadata"></video>
        <div id="audioOnlyBox" class="empty-msg hidden">
          <div style="color:var(--amber);font-weight:600;margin-bottom:6px">当前时段仅音频录制（视频轨休眠留空）</div>
          <div id="audioOnlyDetail" class="mono" style="font-size:12px"></div>
        </div>
        <div id="blankBox" class="empty-msg">当前时间点无录制内容（留空）。点击下方双轨时间轴色块或片段清单即可播放。</div>
      </div>
      <audio id="audPlayer" preload="metadata"></audio>

      <div class="row" style="margin-bottom:14px">
        <div class="pills">
          <button id="back15Btn">-15s</button>
          <button id="playPauseBtn" class="primary">播放</button>
          <button id="fwd15Btn">+15s</button>
          <button id="muteBtn">声音：开</button>
          <button id="speedBtn" class="mono">1x</button>
        </div>
        <div class="pills">
          <span class="pill cyan">视频轨（无录留空）</span>
          <span class="pill amber">音频轨（无录留空）</span>
        </div>
      </div>

      <div class="ticks" id="timelineTicks"></div>
      <canvas id="timelineCanvas" class="timeline"></canvas>
    </div>

    <div class="card">
      <div class="row">
        <strong>当日已落盘片段清单与下载</strong>
        <span id="segCountLabel" class="pill mono">0 段</span>
      </div>
      <div id="segList" class="seg-list"></div>
    </div>
  </div>
</div>

<script>
(function(){
const DAY_MS = 86400000;
let authToken = "";
let passwordRequired = false;
let selectedDayStart = startOfLocalDay(Date.now());
let cursorOffsetMs = Math.max(0, Date.now() - selectedDayStart);
let segments = [];
let videoSegs = [];
let audioSegs = [];
let playing = false;
let muted = false;
let speed = 1;
let loadedVidId = null;
let loadedAudId = null;
let liveActive = false;

const el = id => document.getElementById(id);

function startOfLocalDay(ts){
  const d = new Date(ts);
  d.setHours(0,0,0,0);
  return d.getTime();
}
function fmtDateInput(ms){
  const d = new Date(ms);
  const p = n => String(n).padStart(2,'0');
  return d.getFullYear() + '-' + p(d.getMonth()+1) + '-' + p(d.getDate());
}
function fmtHms(offsetMs){
  const s = Math.max(0, Math.min(86399, Math.floor(offsetMs/1000)));
  const h = Math.floor(s/3600), m = Math.floor((s%3600)/60), sec = s%60;
  return [h,m,sec].map(v => String(v).padStart(2,'0')).join(':');
}
function fmtBytes(b){
  if(!b || b<=0) return '0 B';
  if(b>=1073741824) return (b/1073741824).toFixed(2)+' GB';
  if(b>=1048576) return (b/1048576).toFixed(1)+' MB';
  return Math.round(b/1024)+' KB';
}

async function apiFetch(path, opts){
  const headers = Object.assign({'X-Requested-With':'QuietGuard'}, (opts && opts.headers) || {});
  if(authToken) headers['Authorization'] = 'Bearer ' + authToken;
  const res = await fetch(path, Object.assign({credentials:'same-origin'}, opts, {headers}));
  if(res.status === 401){
    showLogin('会话已失效，请重新输入密码');
    throw new Error('Unauthorized');
  }
  return res;
}

function showLogin(msg){
  stopLive();
  el('appView').classList.add('hidden');
  el('loginView').classList.remove('hidden');
  if(msg){
    el('loginErr').textContent = msg;
    el('loginErr').classList.remove('hidden');
  } else {
    el('loginErr').classList.add('hidden');
  }
}

function showApp(){
  el('loginView').classList.add('hidden');
  el('appView').classList.remove('hidden');
  el('logoutBtn').classList.toggle('hidden', !passwordRequired);
  el('datePicker').value = fmtDateInput(selectedDayStart);
  refreshStatus();
  loadTimeline();
}

async function boot(){
  try{
    const res = await fetch('./api/auth-info', {credentials:'same-origin'});
    const info = await res.json();
    passwordRequired = !!info.passwordRequired;
    if(!passwordRequired || info.authenticated){
      showApp();
    } else {
      showLogin('');
    }
  }catch(e){
    showLogin('无法连接平板服务端');
  }
}

el('loginBtn').addEventListener('click', async () => {
  const pwd = el('pwdInput').value || '';
  el('loginErr').classList.add('hidden');
  try{
    const res = await fetch('./api/login', {
      method:'POST',
      credentials:'same-origin',
      headers:{'Content-Type':'application/json','X-Requested-With':'QuietGuard'},
      body: JSON.stringify({password: pwd})
    });
    const data = await res.json();
    if(res.ok && data.token){
      authToken = data.token;
      el('pwdInput').value = '';
      showApp();
    } else {
      showLogin(data.error || '密码错误');
    }
  }catch(e){
    showLogin('登录请求失败');
  }
});
el('pwdInput').addEventListener('keydown', e => { if(e.key==='Enter') el('loginBtn').click(); });

el('logoutBtn').addEventListener('click', async () => {
  try{ await apiFetch('./api/logout', {method:'POST'}); }catch(_){}
  authToken = '';
  showLogin('');
});

function setTab(which){
  const isLive = which === 'live';
  el('livePane').classList.toggle('hidden', !isLive);
  el('timelinePane').classList.toggle('hidden', isLive);
  el('tabLive').classList.toggle('active', isLive);
  el('tabTimeline').classList.toggle('active', !isLive);
  if(!isLive) stopLive();
}
el('tabTimeline').addEventListener('click', () => setTab('timeline'));
el('tabLive').addEventListener('click', () => setTab('live'));

function startLive(){
  liveActive = true;
  el('livePlaceholder').classList.add('hidden');
  el('liveImg').classList.remove('hidden');
  el('connectLiveBtn').classList.add('hidden');
  el('stopLiveBtn').classList.remove('hidden');
  el('liveImg').src = './api/live.mjpeg?ts=' + Date.now();
}
function stopLive(){
  if(!liveActive) return;
  liveActive = false;
  el('liveImg').src = '';
  el('liveImg').classList.add('hidden');
  el('livePlaceholder').classList.remove('hidden');
  el('connectLiveBtn').classList.remove('hidden');
  el('stopLiveBtn').classList.add('hidden');
}
el('connectLiveBtn').addEventListener('click', startLive);
el('stopLiveBtn').addEventListener('click', stopLive);
el('liveImg').addEventListener('error', () => {
  if(!liveActive) return;
  stopLive();
  el('livePlaceholder').textContent = '实时画面不可用（请确认平板已启动后台值守且视频处于录制时段，并允许远程实时画面）。';
});
document.addEventListener('visibilitychange', () => { if(document.hidden) stopLive(); });

async function refreshStatus(){
  try{
    const res = await apiFetch('./api/status');
    const st = await res.json();
    const box = el('statusPills');
    box.textContent = '';
    const add = (txt, cls) => {
      const s = document.createElement('span');
      s.className = 'pill ' + (cls || '');
      s.textContent = txt;
      box.appendChild(s);
    };
    add(st.recordingRunning ? '值守运行中' : '值守未启动', st.recordingRunning ? 'green' : '');
    add('视频:' + st.videoState, st.videoState === '录制中' ? 'cyan' : '');
    add('音频:' + st.audioState, st.audioState === '录制中' ? 'amber' : '');
    add('电量 ' + st.batteryPct + '% · ' + st.batteryTempC.toFixed(1) + '°C', st.batteryTempC >= 40 ? 'red' : '');
    add('已用 ' + fmtBytes(st.usedBytes) + ' / ' + st.capGb + 'GB', '');
  }catch(_){}
}

async function loadTimeline(){
  try{
    const res = await apiFetch('./api/timeline?dayStartMs=' + selectedDayStart);
    const data = await res.json();
    segments = data.segments || [];
    videoSegs = segments.filter(s => s.trackType === 'VIDEO');
    audioSegs = segments.filter(s => s.trackType === 'AUDIO');
    el('segCountLabel').textContent = '视频 ' + videoSegs.length + ' 段 · 音频 ' + audioSegs.length + ' 段';
    renderSegmentList();
    drawTimeline();
    syncMediaToCursor(false);
  }catch(_){}
}

function renderSegmentList(){
  const list = el('segList');
  list.textContent = '';
  if(!segments.length){
    const d = document.createElement('div');
    d.className = 'empty-msg';
    d.textContent = '当日暂无已落盘录制片段。';
    list.appendChild(d);
    return;
  }
  const ordered = segments.slice().reverse();
  for(const seg of ordered){
    const row = document.createElement('div');
    row.className = 'seg-item';

    const left = document.createElement('div');
    const title = document.createElement('div');
    title.className = 'seg-meta';
    const tag = seg.trackType === 'VIDEO' ? '[视频] ' : '[音频] ';
    title.style.color = seg.trackType === 'VIDEO' ? 'var(--cyan)' : 'var(--amber)';
    title.textContent = tag + fmtHms(seg.startTimeMs - selectedDayStart) + ' - ' + fmtHms(seg.endTimeMs - selectedDayStart);

    const sub = document.createElement('div');
    sub.className = 'seg-sub';
    sub.textContent = seg.codecSummary + ' · ' + fmtBytes(seg.fileSizeBytes);
    left.appendChild(title);
    left.appendChild(sub);

    const actions = document.createElement('div');
    actions.className = 'pills';

    const playBtn = document.createElement('button');
    playBtn.textContent = '定位播放';
    playBtn.addEventListener('click', () => {
      cursorOffsetMs = Math.max(0, Math.min(DAY_MS - 1000, seg.startTimeMs - selectedDayStart));
      playing = true;
      updatePlayBtn();
      drawTimeline();
      syncMediaToCursor(true);
    });

    const dlBtn = document.createElement('button');
    dlBtn.textContent = '下载';
    dlBtn.addEventListener('click', () => {
      const a = document.createElement('a');
      a.href = './api/download/' + encodeURIComponent(seg.id);
      a.download = '';
      document.body.appendChild(a);
      a.click();
      a.remove();
    });

    actions.appendChild(playBtn);
    actions.appendChild(dlBtn);
    row.appendChild(left);
    row.appendChild(actions);
    list.appendChild(row);
  }
}

function drawTimeline(){
  const ticks = el('timelineTicks');
  ticks.textContent = '';
  ['00:00','06:00','12:00','18:00','24:00'].forEach(t => {
    const s = document.createElement('span');
    s.textContent = t;
    ticks.appendChild(s);
  });

  const canvas = el('timelineCanvas');
  const dpr = window.devicePixelRatio || 1;
  const w = canvas.clientWidth || 600;
  const h = canvas.clientHeight || 108;
  canvas.width = Math.floor(w * dpr);
  canvas.height = Math.floor(h * dpr);
  const ctx = canvas.getContext('2d');
  ctx.scale(dpr, dpr);

  ctx.fillStyle = '#070A0E';
  ctx.fillRect(0, 0, w, h);

  const laneH = 34, vTop = 14, aTop = 60;
  ctx.fillStyle = '#18222D';
  ctx.fillRect(0, vTop, w, laneH);
  ctx.fillRect(0, aTop, w, laneH);

  ctx.strokeStyle = 'rgba(51,67,87,0.45)';
  for(let i=1;i<8;i++){
    const gx = (w/8)*i;
    ctx.beginPath(); ctx.moveTo(gx,0); ctx.lineTo(gx,h); ctx.stroke();
  }

  const paintTrack = (segs, top, color) => {
    ctx.fillStyle = color;
    for(const seg of segs){
      const s = Math.max(0, Math.min(DAY_MS, seg.startTimeMs - selectedDayStart));
      const e = Math.max(s, Math.min(DAY_MS, seg.endTimeMs - selectedDayStart));
      const x = (s / DAY_MS) * w;
      const bw = Math.max(3, ((e - s) / DAY_MS) * w);
      ctx.fillRect(x, top + 3, bw, laneH - 6);
    }
  };
  paintTrack(videoSegs, vTop, 'rgba(45,212,191,0.88)');
  paintTrack(audioSegs, aTop, 'rgba(245,158,11,0.88)');

  const cx = (cursorOffsetMs / DAY_MS) * w;
  ctx.strokeStyle = '#EF4444';
  ctx.lineWidth = 2;
  ctx.beginPath(); ctx.moveTo(cx, 0); ctx.lineTo(cx, h); ctx.stroke();

  el('cursorLabel').textContent = fmtHms(cursorOffsetMs);
}

function findActive(list, absMs){
  return list.find(s => absMs >= s.startTimeMs && absMs <= s.endTimeMs) || null;
}

function syncMediaToCursor(forceSeek){
  const absMs = selectedDayStart + cursorOffsetMs;
  const vSeg = findActive(videoSegs, absMs);
  const aSeg = findActive(audioSegs, absMs);
  const vp = el('vidPlayer'), ap = el('audPlayer');

  el('trackAlignLabel').textContent =
    (vSeg ? '视频已对齐' : '视频留空') + ' · ' + (aSeg ? '音频已对齐' : '音频留空');

  if(vSeg){
    vp.classList.remove('hidden');
    el('audioOnlyBox').classList.add('hidden');
    el('blankBox').classList.add('hidden');
    const desiredSec = Math.max(0, (absMs - vSeg.startTimeMs)/1000);
    if(loadedVidId !== vSeg.id){
      loadedVidId = vSeg.id;
      vp.src = './api/media/' + encodeURIComponent(vSeg.id);
      vp.onloadedmetadata = () => {
        vp.currentTime = Math.min(desiredSec, vp.duration || desiredSec);
        vp.playbackRate = speed;
        if(playing) vp.play().catch(()=>{});
      };
    } else if(forceSeek || Math.abs((vp.currentTime||0) - desiredSec) > 1.0){
      vp.currentTime = desiredSec;
    }
    vp.playbackRate = speed;
    if(playing) vp.play().catch(()=>{}); else vp.pause();
  } else {
    vp.pause();
    vp.classList.add('hidden');
    loadedVidId = null;
    if(aSeg){
      el('audioOnlyBox').classList.remove('hidden');
      el('blankBox').classList.add('hidden');
      el('audioOnlyDetail').textContent = aSeg.codecSummary + ' · ' + fmtBytes(aSeg.fileSizeBytes);
    } else {
      el('audioOnlyBox').classList.add('hidden');
      el('blankBox').classList.remove('hidden');
    }
  }

  if(aSeg){
    const desiredSec = Math.max(0, (absMs - aSeg.startTimeMs)/1000);
    if(loadedAudId !== aSeg.id){
      loadedAudId = aSeg.id;
      ap.src = './api/media/' + encodeURIComponent(aSeg.id);
      ap.onloadedmetadata = () => {
        ap.currentTime = Math.min(desiredSec, ap.duration || desiredSec);
        ap.muted = muted;
        ap.playbackRate = speed;
        if(playing) ap.play().catch(()=>{});
      };
    } else if(forceSeek || Math.abs((ap.currentTime||0) - desiredSec) > 1.0){
      ap.currentTime = desiredSec;
    }
    ap.muted = muted;
    ap.playbackRate = speed;
    if(playing) ap.play().catch(()=>{}); else ap.pause();
  } else {
    ap.pause();
    loadedAudId = null;
  }
}

function updatePlayBtn(){
  el('playPauseBtn').textContent = playing ? '暂停' : '播放';
}

setInterval(() => {
  if(!playing) return;
  const absMs = selectedDayStart + cursorOffsetMs;
  const vSeg = findActive(videoSegs, absMs);
  const aSeg = findActive(audioSegs, absMs);
  const vp = el('vidPlayer'), ap = el('audPlayer');
  if(vSeg && !vp.paused && !isNaN(vp.currentTime)){
    cursorOffsetMs = Math.min(DAY_MS - 1000, (vSeg.startTimeMs - selectedDayStart) + vp.currentTime*1000);
    if(aSeg && !ap.paused){
      const expA = Math.max(0, (selectedDayStart + cursorOffsetMs - aSeg.startTimeMs)/1000);
      if(Math.abs(ap.currentTime - expA) > 0.6) ap.currentTime = expA;
    }
  } else if(aSeg && !ap.paused && !isNaN(ap.currentTime)){
    cursorOffsetMs = Math.min(DAY_MS - 1000, (aSeg.startTimeMs - selectedDayStart) + ap.currentTime*1000);
  } else {
    playing = false;
    updatePlayBtn();
  }
  drawTimeline();
}, 300);

setInterval(() => {
  if(!el('appView').classList.contains('hidden')) refreshStatus();
}, 8000);

function scrubFromEvent(e){
  const rect = el('timelineCanvas').getBoundingClientRect();
  const clientX = (e.touches && e.touches[0]) ? e.touches[0].clientX : e.clientX;
  const frac = Math.max(0, Math.min(1, (clientX - rect.left) / rect.width));
  cursorOffsetMs = Math.floor(frac * (DAY_MS - 1000));
  drawTimeline();
  syncMediaToCursor(true);
}
el('timelineCanvas').addEventListener('click', scrubFromEvent);

el('playPauseBtn').addEventListener('click', () => {
  const absMs = selectedDayStart + cursorOffsetMs;
  if(!playing && !findActive(videoSegs, absMs) && !findActive(audioSegs, absMs) && segments.length){
    cursorOffsetMs = Math.max(0, segments[0].startTimeMs - selectedDayStart);
  }
  playing = !playing;
  updatePlayBtn();
  syncMediaToCursor(false);
});
el('back15Btn').addEventListener('click', () => {
  cursorOffsetMs = Math.max(0, cursorOffsetMs - 15000);
  drawTimeline(); syncMediaToCursor(true);
});
el('fwd15Btn').addEventListener('click', () => {
  cursorOffsetMs = Math.min(DAY_MS - 1000, cursorOffsetMs + 15000);
  drawTimeline(); syncMediaToCursor(true);
});
el('muteBtn').addEventListener('click', () => {
  muted = !muted;
  el('muteBtn').textContent = muted ? '声音：关' : '声音：开';
  el('audPlayer').muted = muted;
});
el('speedBtn').addEventListener('click', () => {
  speed = speed === 1 ? 2 : (speed === 2 ? 4 : 1);
  el('speedBtn').textContent = speed + 'x';
  el('vidPlayer').playbackRate = speed;
  el('audPlayer').playbackRate = speed;
});
el('prevDayBtn').addEventListener('click', () => {
  selectedDayStart -= DAY_MS;
  el('datePicker').value = fmtDateInput(selectedDayStart);
  loadTimeline();
});
el('nextDayBtn').addEventListener('click', () => {
  const today = startOfLocalDay(Date.now());
  selectedDayStart = Math.min(today, selectedDayStart + DAY_MS);
  el('datePicker').value = fmtDateInput(selectedDayStart);
  loadTimeline();
});
el('todayBtn').addEventListener('click', () => {
  selectedDayStart = startOfLocalDay(Date.now());
  cursorOffsetMs = Math.max(0, Date.now() - selectedDayStart);
  el('datePicker').value = fmtDateInput(selectedDayStart);
  loadTimeline();
});
el('refreshBtn').addEventListener('click', () => { refreshStatus(); loadTimeline(); });
el('datePicker').addEventListener('change', e => {
  const parts = (e.target.value || '').split('-').map(Number);
  if(parts.length === 3){
    selectedDayStart = new Date(parts[0], parts[1]-1, parts[2], 0, 0, 0, 0).getTime();
    loadTimeline();
  }
});

boot();
})();
</script>
</body>
</html>
""".trimIndent()
}
