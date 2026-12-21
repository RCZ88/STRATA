/* ============================================================================
   STRATA — Settings Shell app (data-driven, all 5 tabs)
   Real labels/defaults/options/help from SettingsRegistry.java (extracted).
   Staged-change model mirrors Screens.java: edit -> pending/dirty -> apply().
   QA harness: window.setStage('clean|dirty|search|searchempty|reset|countdown|
   restartpending|muted|test|freeze|hover|focus|reduced', arg)
   ========================================================================== */

const SETTINGS = [
  // ---- GRAPHICS ----
  { id:'graphics.qualityTier', tab:'graphics', label:'Master graphics profile', type:'OPTION', def:'medium', options:['low','medium','high','ultra','custom'], help:'One-click preset that sets every graphics setting coherently. Shows CUSTOM the moment any single row is changed.' },
  { id:'graphics.renderScale', tab:'graphics', label:'Render scale', type:'NUMBER', def:100, min:50, max:100, unit:'%', help:'Renders the 3D scene at this fraction and upscales. Lower it for stable frame time.' },
  { id:'graphics.shadowQuality', tab:'graphics', label:'Shadow quality', type:'OPTION', def:'HIGH', options:['OFF','LOW 1024','HIGH 2048','ULTRA 4096'], help:'Cascaded shadow-map resolution: OFF / LOW 1024 / HIGH 2048 / ULTRA 4096.' },
  { id:'graphics.voxelGiQuality', tab:'graphics', label:'Voxel GI quality', type:'OPTION', def:'OFF', options:['OFF','STANDARD','HIGH'], help:'Indirect light re-uploads: STANDARD or HIGH (2x rays). Strongest on discrete GPUs.' },
  { id:'graphics.bloomQuality', tab:'graphics', label:'Bloom quality', type:'OPTION', def:'STANDARD', options:['OFF','STANDARD','HIGH'], help:'Emissive glow pass. HIGH = wider and brighter.' },
  { id:'graphics.bloomIntensity', tab:'graphics', label:'Bloom intensity', type:'NUMBER', def:100, min:0, max:200, unit:'%', help:"Scaling of the bloom tier's base amount. 100 = engine default." },
  { id:'graphics.ssr', tab:'graphics', label:'Screen-space reflections', type:'BOOL', def:true, help:'Water and metal reflect the scene. Heavy at ULTRA.' },
  { id:'graphics.gtao', tab:'graphics', label:'Ambient occlusion', type:'BOOL', def:true, help:'Contact shadowing in corners and under props.' },
  { id:'graphics.taa', tab:'graphics', label:'TAA + Sharpen', type:'BOOL', def:true, help:'Smooths voxel edges. Test OFF if pixel art softens.' },
  { id:'graphics.sharpenStrength', tab:'graphics', label:'Sharpen strength', type:'NUMBER', def:100, min:0, max:200, unit:'%', help:'0–200% RCAS sharpening. 100 = engine default.' },
  { id:'graphics.pom', tab:'graphics', label:'Parallax (POM)', type:'BOOL', def:false, restart:'RELOAD WORLD', help:'Depth on 16x16 tiles. Requires a world reload to rebuild tile depth maps.' },
  { id:'graphics.fog', tab:'graphics', label:'Volumetric fog', type:'BOOL', def:true, help:'Atmospheric depth and weather haze.' },
  { id:'graphics.vignette', tab:'graphics', label:'Vignette', type:'BOOL', def:true, help:'Subtle screen-edge darkening.' },
  // ---- DISPLAY ----
  { id:'display.mode', tab:'display', label:'Window mode', type:'OPTION', def:'windowed', options:['windowed','borderless','fullscreen'], displayFamily:true, help:'Windowed, borderless or fullscreen. Applied through the 12-second confirmation flow.' },
  { id:'display.resolution', tab:'display', label:'Resolution', type:'OPTION', def:'1920x1080', options:['1280x720','1600x900','1920x1080','2560x1440','3440x1440','3840x2160'], displayFamily:true, help:'Screen resolution. Applied through the 12-second confirmation flow.' },
  { id:'display.refresh', tab:'display', label:'Refresh rate', type:'OPTION', def:'60 Hz', options:['60 Hz','75 Hz','120 Hz','144 Hz','165 Hz'], displayFamily:true, help:'Fullscreen refresh rate. Applied through the 12-second confirmation flow.' },
  { id:'display.monitor', tab:'display', label:'Display', type:'OPTION', def:'DISPLAY 1', options:['DISPLAY 1','DISPLAY 2'], help:'Which monitor owns fullscreen.' },
  { id:'display.uiScale', tab:'display', label:'UI scale', type:'OPTION', def:'125%', options:['100%','125%','150%','175%','200%'], help:'High-DPI laptops: keep 125% or larger for readable text. 200% for TV.' },
  { id:'display.frameCap', tab:'display', label:'Frame rate cap', type:'NUMBER', def:60, min:30, max:240, unit:' FPS', help:'0 = uncapped. A cap adds stability on hybrid laptops.' },
  { id:'display.vsync', tab:'display', label:'VSync', type:'BOOL', def:false, help:'Applies live. Prefer the frame cap for sub-refresh latency.' },
  { id:'display.gpuMode', tab:'display', label:'Preferred GPU', type:'OPTION', def:'auto', options:['auto','integrated (dri prime)','nvidia (prime offload)'], restart:'RESTART', help:'Hybrid laptops: which adapter runs the game. The driver is chosen before the game starts — APPLY, then SAVE + RESTART.' },
  // ---- CAMERA ----
  { id:'camera.fov', tab:'camera', label:'Field of view', type:'NUMBER', def:85, min:55, max:110, unit:'°', help:'Camera FOV in degrees. Live: the projection updates the same frame.' },
  { id:'camera.exposure', tab:'camera', label:'Exposure', type:'NUMBER', def:1.0, min:0.3, max:3.0, step:0.05, fmt:v=>v.toFixed(2)+'×', help:'Scene brightness for the tone map. 1.0 = default.' },
  { id:'camera.feelShake', tab:'camera', label:'Combat shake amplitude', type:'NUMBER', def:100, min:0, max:150, unit:'%', help:'Camera shake strength. 0% for motion sickness, 100% canon, 150% heavy.' },
  { id:'camera.feelRoll', tab:'camera', label:'Camera roll', type:'NUMBER', def:100, min:0, max:150, unit:'%', help:'Roll channel strength (the banking/sway of impacts).' },
  { id:'camera.feelFovKick', tab:'camera', label:'FOV punch', type:'NUMBER', def:100, min:0, max:150, unit:'%', help:'The field-of-view punch on heavy hits and ripostes.' },
  { id:'camera.feelBob', tab:'camera', label:'Walk bob', type:'NUMBER', def:100, min:0, max:150, unit:'%', help:'The walk-cycle head bob amplitude.' },
  { id:'camera.feelHitstop', tab:'camera', label:'Hit-stop', type:'NUMBER', def:100, min:0, max:150, unit:'%', help:'The freeze-frame on heavy impacts. 0% disables it.' },
  { id:'camera.feelFlash', tab:'camera', label:'Flash safety (photosensitivity)', type:'NUMBER', def:100, min:0, max:100, unit:'%', help:'Caps ONLY flashes + roll (strobe safety). Never reduces positional shake.' },
  { id:'camera.tpDistance', tab:'camera', label:'Third-person distance', type:'NUMBER', def:3.2, min:2.0, max:5.0, step:0.1, fmt:v=>v.toFixed(1)+' m', help:'The F5 third-person boom length (meters).' },
  { id:'camera.tpShoulder', tab:'camera', label:'Third-person shoulder', type:'NUMBER', def:0.32, min:0, max:0.6, step:0.01, fmt:v=>v.toFixed(2)+' m', help:'Right-shoulder offset (meters) so the crosshair owns the screen.' },
  { id:'camera.tpCombatZoom', tab:'camera', label:'Third-person combat zoom', type:'BOOL', def:true, help:'Pull the boom in 25% while you are attacking for readable arcs.' },
  // ---- AUDIO ----
  { id:'audio.masterGain', tab:'audio', label:'Master volume', type:'NUMBER', def:50, min:0, max:100, unit:'%', help:'The AudioBus master fader, applied live.' },
  { id:'audio.sfxGain', tab:'audio', label:'SFX volume', type:'NUMBER', def:100, min:0, max:100, unit:'%', help:'Block, combat and world event fader, applied live.' },
  { id:'audio.ambientGain', tab:'audio', label:'Ambient volume', type:'NUMBER', def:80, min:0, max:100, unit:'%', help:'Weather loop and ambient channels, applied live.' },
  { id:'audio.uiGain', tab:'audio', label:'UI volume', type:'NUMBER', def:70, min:0, max:100, unit:'%', help:'Menu clicks and UI ticks, applied live.' },
  { id:'audio.uiTicks', tab:'audio', label:'UI ticks', type:'BOOL', def:true, help:'Soft relay click on every menu action.' },
  // ---- SIM ----
  { id:'sim.timeScale', tab:'sim', label:'World time scale', type:'OPTION', def:'100%', options:['50%','75%','100%','150%','200%'], help:'World tick multiplier — the sim step scales by this factor. Applies live.' },
  { id:'sim.freezeTime', tab:'sim', label:'Freeze world clock', type:'BOOL', def:false, help:'World clock, mob brains and machines idle; the player stays live.' },
  { id:'sim.autosaveSec', tab:'sim', label:'Autosave cadence', type:'NUMBER', def:60, min:30, max:300, unit:' s', help:'Seconds between autosaves (30..300). Off/0 still uses the command.' },
];

const TABS = [
  { id: 'graphics', label: 'Graphics', icon: 'i-gear' },
  { id: 'display', label: 'Display', icon: 'i-monitor' },
  { id: 'camera', label: 'Camera', icon: 'i-camera' },
  { id: 'audio', label: 'Audio', icon: 'i-speaker' },
  { id: 'sim', label: 'Simulation', icon: 'i-clock' },
  { id: 'controls', label: 'Controls', icon: 'i-keyboard', external: true },
];

const GROUPS = {
  graphics: [
    { title: 'PROFILE', ids: ['__preset__'] },
    { title: 'RESOLUTION & PERFORMANCE', ids: ['graphics.renderScale'] },
    { title: 'LIGHT & SHADOWS', ids: ['graphics.shadowQuality','graphics.voxelGiQuality','graphics.ssr','graphics.gtao','graphics.fog','graphics.vignette'] },
    { title: 'POST-PROCESSING & IMAGE', ids: ['graphics.bloomQuality','graphics.bloomIntensity','graphics.taa','graphics.sharpenStrength'] },
    { title: 'DEPTH DETAIL', ids: ['graphics.pom'] },
  ],
  display: [
    { title: 'WINDOW & SCALING', ids: ['display.mode','display.resolution','display.refresh','display.monitor','display.uiScale'] },
    { title: 'PERFORMANCE', ids: ['display.frameCap','display.vsync'] },
    { title: 'GPU ADAPTER', ids: ['display.gpuMode'] },
  ],
  camera: [
    { title: 'PROJECTION', ids: ['__projection__'] },
    { title: 'COMBAT FEEL & COMFORT', ids: ['camera.feelShake','camera.feelRoll','camera.feelFovKick','camera.feelBob','camera.feelHitstop','__flash__'] },
    { title: 'THIRD PERSON', ids: ['camera.tpDistance','camera.tpShoulder','camera.tpCombatZoom'] },
  ],
  audio: [
    { title: 'LIVE FADERS', ids: ['__faders__'] },
    { title: 'CHANNELS', ids: ['audio.masterGain','audio.sfxGain','audio.ambientGain','audio.uiGain'] },
    { title: 'FEEDBACK', ids: ['audio.uiTicks'] },
  ],
  sim: [
    { title: 'WORLD CLOCK', ids: ['__chrono__'] },
    { title: 'CADENCE', ids: ['__autosave__'] },
  ],
};

const state = { tab: 'graphics', pending: {}, applied: {}, search: '', muted: false, testing: false, countdown: null };

SETTINGS.forEach(s => { state.pending[s.id] = s.def; state.applied[s.id] = s.def; });
const byId = id => SETTINGS.find(s => s.id === id);
const dirty = () => SETTINGS.filter(s => JSON.stringify(state.pending[s.id]) !== JSON.stringify(state.applied[s.id]));
const fmtVal = (s, v) => s.fmt ? s.fmt(v) : (s.type === 'NUMBER' ? Math.round(v) + (s.unit || '') : v.toUpperCase());

/* ---------- DOM builders ---------- */
function icon(name, cls = 'ic ic--md') { return `<svg class="${cls}"><use href="../00_design_system/assets/icons/icons.svg#${name}"/></svg>`; }

function buildNav() {
  const nav = document.getElementById('stgNav');
  nav.innerHTML = TABS.map(t => `
    <button class="st-navitem ${t.id === state.tab ? 'is-active' : ''}" data-tab="${t.id}">
      ${icon(t.icon)}<span>${t.label}</span>${t.id === 'controls' ? `<span style="margin-left:auto;font-size:9px">▸</span>` : ''}
    </button>`).join('') + `
    <div class="stg-nav__foot">SETTINGS REGISTRY<br>SCHEMA R18 · FILE settings.json</div>`;
  nav.querySelectorAll('.st-navitem').forEach(b => b.addEventListener('click', () => {
    if (b.dataset.tab === 'controls') { location.href = '../10_controls/index.html'; return; }
    state.tab = b.dataset.tab; render();
  }));
}

function toggleHTML(s) {
  const on = state.pending[s.id];
  return `<label class="st-toggle"><input type="checkbox" data-set="${s.id}" ${on ? 'checked' : ''}><span class="st-toggle__track"><span class="st-toggle__thumb"></span></span><span class="st-toggle__state">${on ? 'ON' : 'OFF'}</span></label>`;
}
function sliderHTML(s) {
  const v = state.pending[s.id];
  const pct = (v - s.min) / (s.max - s.min) * 100;
  const defPct = (s.def - s.min) / (s.max - s.min) * 100;
  return `<div class="st-slider" data-slider="${s.id}">
    <div class="st-slider__body">
      <div class="st-slider__track"></div>
      <div class="st-slider__fill" style="width:${pct}%;${pct<=2?'border-radius:0':''}"></div>
      <div class="st-slider__tick-default" style="left:${defPct}%"></div>
      <div class="st-slider__thumb" style="left:${pct}%"></div>
    </div>
    <div class="st-slider__readout">${fmtVal(s, v)}</div>
  </div>`;
}
function segHTML(s) {
  return `<div class="st-seg" data-seg="${s.id}">${s.options.map(o =>
    `<button class="st-seg__opt ${state.pending[s.id] === o ? 'is-active' : ''}" data-val="${o}">${o}</button>`).join('')}</div>`;
}
function ddHTML(s) {
  return `<div class="st-dd" data-dd="${s.id}">
    <button class="st-dd__btn"><span class="st-dd__val">${String(state.pending[s.id]).toUpperCase()}</span>${icon('i-chev-down', 'ic ic--sm')}</button>
  </div>`;
}
function rowHTML(s) {
  const isDirty = JSON.stringify(state.pending[s.id]) !== JSON.stringify(state.applied[s.id]);
  const matches = state.search ? (s.label + ' ' + s.help + ' ' + s.id).toLowerCase().includes(state.search.toLowerCase()) : true;
  if (!matches) return '';
  let control = '';
  if (s.type === 'BOOL') control = toggleHTML(s);
  else if (s.type === 'OPTION') control = s.options.length <= 4 && s.options.every(o => o.length <= 10) ? segHTML(s) : ddHTML(s);
  else control = sliderHTML(s);
  const restart = s.restart ? `<span class="st-restart-badge">${icon('i-reset','ic ic--sm')} ${s.restart}</span>` : '';
  return `<div class="st-row ${isDirty ? 'is-dirty' : ''}" data-row="${s.id}">
    <div><div class="st-row__label">${s.label} ${restart}</div><div class="st-row__help">${s.help}</div></div>
    <div class="st-row__control">${control}</div>
  </div>`;
}

/* ---------- tab content ---------- */
function contentHTML() {
  const groups = GROUPS[state.tab];
  const rows = SETTINGS.filter(s => s.tab === state.tab);
  const visibleRows = rows.filter(s => !state.search || (s.label + s.help + s.id).toLowerCase().includes(state.search.toLowerCase()));
  let html = '';
  if (state.search) {
    const all = SETTINGS.filter(s => (s.label + ' ' + s.help + ' ' + s.id).toLowerCase().includes(state.search.toLowerCase()));
    html += `<div class="search-count">${icon('i-search','ic ic--sm')} ${all.length} MATCH${all.length === 1 ? '' : 'ES'} ACROSS ALL TABS</div>`;
    if (all.length === 0) {
      return html + `<div class="no-results">${icon('i-search')}<p>No settings match “${state.search}”.</p><button class="st-btn st-btn--sm" onclick="clearSearch()">CLEAR SEARCH</button></div>`;
    }
  }
  for (const g of groups) {
    let groupRows = '';
    let heroHTML = '';
    for (const id of g.ids) {
      if (id === '__preset__') heroHTML = presetHero();
      else if (id === '__projection__') heroHTML = projectionHero();
      else if (id === '__flash__') groupRows += flashRow();
      else if (id === '__faders__') heroHTML = faderHero();
      else if (id === '__chrono__') heroHTML = chronoHero();
      else if (id === '__autosave__') heroHTML = autosaveHero();
      else groupRows += rowHTML(byId(id));
    }
    if (heroHTML || groupRows) html += `<div class="stg-secgroup"><div class="microlabel st-microlabel">${g.title}</div>${heroHTML}${groupRows}</div>`;
  }
  if (visibleRows.length === 0 && !html.includes('st-row') && !state.search) html += `<div class="no-results">${icon('i-gear')}<p>No settings in this view.</p></div>`;
  return html;
}

function presetHero() {
  const presets = [
    { id: 'low', name: 'LOW', desc: 'Baseline laptops. 50% render scale, shadows off, GI off.' },
    { id: 'medium', name: 'MEDIUM', desc: 'Balanced default. 2048 shadows, bloom standard, SSR + GTAO on.' },
    { id: 'high', name: 'HIGH', desc: 'Discrete GPUs. All passes on, sharpen at canon 100%.' },
    { id: 'ultra', name: 'ULTRA', desc: 'Full fidelity. 4096 shadows, HIGH GI + bloom, all post.' },
  ];
  const cur = state.pending['graphics.qualityTier'];
  const isCustom = cur === 'custom';
  return `<div class="stg-hero">
    <div class="stg-hero__title">${icon('i-layers')}<span class="st-microlabel" style="font-family:var(--font-mono);font-size:11px;letter-spacing:.2em;color:var(--ink-dim)">MASTER GRAPHICS PROFILE</span></div>
    <div class="preset-grid">${presets.map(p => `
      <button class="preset-card ${cur === p.id ? 'is-active' : ''}" data-preset="${p.id}">
        <div class="preset-card__name">${p.name}</div><div class="preset-card__desc">${p.desc}</div>
      </button>`).join('')}
    </div>
    <div class="custom-note ${isCustom ? '' : 'hidden'}">${icon('i-edit','ic ic--sm')} CUSTOM — INDIVIDUAL ROWS DIFFER FROM THE LAST PRESET. VALUES STAY UNTIL YOU PICK A PRESET AGAIN.</div>
    <div class="pipeline">
      <div class="node is-on"><span class="dot"></span>SHADOWS ${state.pending['graphics.shadowQuality'] === 'OFF' ? 'OFF' : 'ON'}</div><div class="link"></div>
      <div class="node ${state.pending['graphics.voxelGiQuality'] !== 'OFF' ? 'is-on' : ''}"><span class="dot"></span>VOXEL GI</div><div class="link"></div>
      <div class="node ${state.pending['graphics.ssr'] ? 'is-on' : ''}"><span class="dot"></span>SSR + AO</div><div class="link"></div>
      <div class="node ${state.pending['graphics.bloomQuality'] !== 'OFF' ? 'is-on' : ''}"><span class="dot"></span>BLOOM · SHARPEN</div><div class="link"></div>
      <div class="node is-on"><span class="dot"></span>UPSCALE ${state.pending['graphics.renderScale']}%</div>
    </div>
  </div>`;
}

function projectionHero() {
  const fov = state.pending['camera.fov'];
  const spread = Math.min(66, (fov / 110) * 66); // pixel-scaled half-angle, always inside box
  const y1 = 85 - spread, y2 = 85 + spread;
  return `<div class="cam-split">
    <div class="fov-cone">
      <svg viewBox="0 0 320 170">
        <defs><linearGradient id="fovgrad" x1="1" y1="0" x2="0" y2="0"><stop offset="0%" stop-color="rgba(255,180,84,0.30)"/><stop offset="100%" stop-color="rgba(255,180,84,0.02)"/></linearGradient></defs>
        <path d="M320 85 L24 ${y1} L24 ${y2} Z" fill="url(#fovgrad)"/>
        <path d="M320 85 L24 ${y1} M320 85 L24 ${y2}" stroke="var(--amber)" stroke-width="1.4" fill="none"/>
        <circle cx="320" cy="85" r="3.5" fill="var(--amber-hi)"/>
        <line x1="320" y1="85" x2="24" y2="85" stroke="rgba(201,163,90,0.35)" stroke-width="1" stroke-dasharray="3 4"/>
        <text x="24" y="168" fill="var(--ink-faint)" font-size="9" font-family="IBM Plex Mono" letter-spacing="2">TIGHT 55 — CANON 85 — WIDE 110</text>
      </svg>
      <div class="fov-read"><div class="v">${fov}<small style="font-size:13px;color:var(--ink-faint)">°</small></div><div class="m">FIELD OF VIEW · LIVE</div></div>
    </div>
    <div class="fov-cone">
      <svg viewBox="0 0 320 170">
        <rect x="0" y="0" width="320" height="170" fill="none"/>
        <path d="M0 130 Q 80 130 160 ${130 - (state.pending['camera.exposure'] - 0.3) * 40} T 320 ${130 - (state.pending['camera.exposure'] - 0.3) * 78}" stroke="var(--teal)" stroke-width="2" fill="none"/>
        <path d="M0 130 Q 80 130 160 100 T 320 70" stroke="rgba(201,163,90,0.5)" stroke-width="1.2" stroke-dasharray="5 4" fill="none"/>
        <line x1="0" y1="130" x2="320" y2="130" stroke="rgba(201,163,90,0.3)" stroke-width="1"/>
        <text x="8" y="150" fill="var(--ink-faint)" font-size="9" font-family="IBM Plex Mono" letter-spacing="2">TONE RESPONSE · 1.0× REFERENCE (DASHED)</text>
      </svg>
      <div class="fov-read"><div class="v">${state.pending['camera.exposure'].toFixed(2)}<small style="font-size:13px;color:var(--ink-faint)">×</small></div><div class="m">EXPOSURE · TONE MAP</div></div>
    </div>
  </div>`;
}

function flashRow() {
  const s = byId('camera.feelFlash'); return rowHTML(s);
}

function faderHero() {
  const chans = [
    { id: 'audio.masterGain', name: 'MASTER', color: 'var(--amber)' },
    { id: 'audio.sfxGain', name: 'SFX', color: 'var(--amber)' },
    { id: 'audio.ambientGain', name: 'AMBIENT', color: 'var(--teal)' },
    { id: 'audio.uiGain', name: 'UI', color: 'var(--blue)' },
  ];
  return `<div class="stg-hero">
    <div class="stg-hero__title">${icon('i-speaker')}<span style="font-family:var(--font-mono);font-size:11px;letter-spacing:.2em;color:var(--ink-dim)">FIELD MIXER — LIVE FADERS</span>${state.muted ? '<span class="st-pill st-pill--crit" style="margin-left:12px"><span class="led"></span>MUTED</span>' : ''}</div>
    <div class="fader-bank">
      ${chans.map(c => {
        const v = state.pending[c.id];
        const shown = state.muted ? 0 : v;
        const segs = state.muted ? 0 : Math.round(v / 100 * 10);
        return `<div class="fader">
          <div class="fader__head"><span class="fader__name" style="color:${c.color}">${c.name}</span><span class="fader__live"><span class="led"></span>LIVE</span></div>
          <div class="fader__meter">${Array.from({length:10}, (_,i) => `<i class="${i < segs ? 'on' : ''}" style="${i < segs ? `background:${c.color}` : ''}"></i>`).join('')}</div>
          <div class="fader__value" style="${state.muted ? 'color:var(--red);font-size:16px;letter-spacing:.1em' : ''}">${state.muted ? 'MUTE' : shown + '<small>%</small>'}</div>
          <div class="fader__track" data-fader="${c.id}"><div class="fader__rail"></div><div class="fader__fill" style="width:${v}%;background:${state.muted ? 'rgba(51,69,79,0.5)' : `linear-gradient(90deg,${c.color}44,${c.color})`};opacity:${state.muted ? 0.5 : 1}"></div><div class="fader__thumb" style="left:${v}%"></div></div>
        </div>`;
      }).join('')}
    </div>
    <div class="transport">
      <button class="st-btn st-btn--sm ${state.testing ? 'is-disabled' : ''}" id="btnAudioTest">${icon('i-audio-test','ic ic--sm')} AUDIO TEST</button>
      <button class="st-btn st-btn--sm ${state.muted ? 'is-active' : ''}" id="btnMute" style="${state.muted ? 'color:var(--red);border-color:rgba(255,95,82,.5)' : ''}">${icon(state.muted ? 'i-mute' : 'i-speaker','ic ic--sm')} ${state.muted ? 'UNMUTE ALL' : 'MUTE ALL'}</button>
      <span class="last-dispatch">LAST DISPATCH · <b>${state.testing ? 'ui_test_chime // UI BUS // 70%' : 'ui_valve_click // UI BUS // 70%'}</b></span>
    </div>
    <p style="margin-top:12px;font-family:var(--font-mono);font-size:10px;color:var(--ink-faint);letter-spacing:.06em">FADERS APPLY LIVE — THE SHELL STAGES THEM THROUGH APPLY FOR THE CONFIG FILE. METERS SHOW SAMPLE LEVELS.</p>
  </div>`;
}

function chronoHero() {
  const ts = state.pending['sim.timeScale'];
  const frozen = state.pending['sim.freezeTime'];
  const cad = state.pending['sim.autosaveSec'];
  return `<div class="sim-split">
    <div class="chrono">
      <svg viewBox="0 0 300 280" style="position:absolute;inset:0;width:100%;height:100%">
        ${Array.from({length: 60}, (_, i) => {
          const a = (i / 60) * Math.PI * 2 - Math.PI / 2;
          const long = i % 5 === 0;
          const r1 = long ? 100 : 108, r2 = 118;
          return `<line x1="${150 + r1 * Math.cos(a)}" y1="${140 + r1 * Math.sin(a)}" x2="${150 + r2 * Math.cos(a)}" y2="${140 + r2 * Math.sin(a)}" stroke="rgba(201,163,90,${long ? 0.55 : 0.22})" stroke-width="${long ? 1.6 : 1}"/>`;
        }).join('')}
        <circle cx="150" cy="140" r="88" fill="none" stroke="rgba(57,211,197,0.14)" stroke-width="10"/>
        <circle cx="150" cy="140" r="88" fill="none" stroke="${frozen ? 'rgba(255,180,84,0.5)' : 'rgba(57,211,197,0.55)'}" stroke-width="10" stroke-dasharray="${2 * Math.PI * 88}" stroke-dashoffset="${2 * Math.PI * 88 * (1 - parseInt(ts) / 200)}" transform="rotate(-90 150 140)" stroke-linecap="butt"/>
        <text x="150" y="248" text-anchor="middle" fill="var(--ink-faint)" font-size="9" font-family="IBM Plex Mono" letter-spacing="3">0.5× · 0.75× · 1.0× · 1.5× · 2.0×</text>
      </svg>
      <div class="center"><div class="x" style="${frozen ? 'color:var(--amber)' : ''}">${ts}</div><div class="xl">WORLD TICK</div></div>
    </div>
    <div class="u-col" style="gap:12px">
      <div class="freeze-panel ${frozen ? 'is-on' : ''}">
        <div class="u-row" style="justify-content:space-between">
          <div class="u-row">${icon(frozen ? 'i-pause' : 'i-cryo', 'ic ic--md')}<b style="font-family:var(--font-display);letter-spacing:.12em;font-size:14px">${frozen ? 'SIMULATION HELD' : 'WORLD CLOCK GOVERNOR'}</b></div>
          <label class="st-toggle"><input type="checkbox" data-set="sim.freezeTime" ${frozen ? 'checked' : ''}><span class="st-toggle__track"><span class="st-toggle__thumb"></span></span><span class="st-toggle__state">${frozen ? 'ON' : 'OFF'}</span></label>
        </div>
        <p style="margin-top:10px;font-size:12px;color:var(--ink-dim);line-height:1.5">World clock, mob brains and machines idle — the player stays live.</p>
        ${frozen ? `<div class="u-row" style="margin-top:10px;color:var(--amber);font-family:var(--font-mono);font-size:10px;letter-spacing:.14em">${icon('i-warning','ic ic--sm')} SIMULATION HELD — PLAYER REMAINS LIVE</div>` : ''}
      </div>
      <div class="st-panel st-panel--inset">
        <div class="microlabel st-microlabel">AUTOSAVE CADENCE — ${cad} S</div>
        <div class="autosave-ruler">
          ${Array.from({length: Math.floor(300 / cad)}, (_, i) => `<div class="mark" style="left:${(i * cad / 300) * 100 + 1}%"></div>`).join('')}
        </div>
        <div class="u-row" style="justify-content:space-between;margin-top:8px;font-family:var(--font-mono);font-size:9px;color:var(--ink-faint)">
          <span>0 S</span><span>SAVE MARKS OVER A 5-MINUTE RULER — ILLUSTRATIVE</span><span>300 S</span>
        </div>
      </div>
    </div>
  </div>`;
}
function autosaveHero() { return ''; }

/* ---------- display tab extras ---------- */
function displayHero() {
  return `<div class="stg-hero">
    <div class="stg-hero__title">${icon('i-monitor')}<span style="font-family:var(--font-mono);font-size:11px;letter-spacing:.2em;color:var(--ink-dim)">CURRENT DISPLAY</span></div>
    <div class="disp-current">
      <div class="monitor-frame">
        <div class="screen">
          <div class="mode-line" id="curMode">${String(state.pending['display.mode']).toUpperCase()}</div>
          <div class="res-line">${state.pending['display.resolution']} · ${state.pending['display.refresh']}</div>
          <div class="res-line" style="color:var(--ink-dim);font-size:10px">UI ${state.pending['display.uiScale']}</div>
        </div>
        <div class="mon-count">DISPLAY 1 · 2560×1440 · 165 HZ / DISPLAY 2 · 1920×1080 · 60 HZ</div>
      </div>
      <div class="u-grow u-col" style="gap:12px">
        <div class="gpu-facts">
          <div class="gpu-fact"><div class="gpu-fact__label">${icon('i-save','ic ic--sm')} SAVED PREFERENCE</div><div class="gpu-fact__value">AUTO</div><div class="gpu-fact__note">What the config file says.</div></div>
          <div class="gpu-fact"><div class="gpu-fact__label">${icon('i-pulse','ic ic--sm')} DRIVER AVAILABILITY</div><div class="gpu-fact__value">NVIDIA-SMI OK</div><div class="gpu-fact__note">What the driver exposes.</div></div>
          <div class="gpu-fact"><div class="gpu-fact__label">${icon('i-chip','ic ic--sm')} DETECTED ADAPTERS</div><div class="gpu-fact__value">INTEGRATED UHD · RTX 3060</div><div class="gpu-fact__note">Hardware enumeration.</div></div>
          <div class="gpu-fact"><div class="gpu-fact__label">${icon('i-bolt','ic ic--sm')} ACTIVE RENDERER</div><div class="gpu-fact__value" style="color:var(--teal)">RTX 3060 / GL 4.5</div><div class="gpu-fact__note">glGetString(GL_RENDERER) — live.</div></div>
        </div>
        <div class="restart-banner" id="restartBanner">
          ${icon('i-warning','ic ic--md')}
          <div class="u-grow"><b style="font-family:var(--font-display);letter-spacing:.08em;color:var(--amber)">GPU RESTART PENDING</b><div style="font-size:11px;color:var(--ink-dim);margin-top:2px">The adapter choice is injected on restart. The world is saved first.</div></div>
          <button class="st-btn st-btn--sm st-btn--primary" id="btnRestart">APPLY &amp; RESTART</button>
        </div>
      </div>
    </div>
    <div class="candidate-bar" id="candidateBar">
      <span class="lab">CANDIDATE ▸</span>
      <span class="val" id="candidateVal">FULLSCREEN · 2560×1440 · 165 HZ</span>
      <span style="font-family:var(--font-mono);font-size:9px;color:var(--ink-faint);letter-spacing:.1em">YOU WILL HAVE 12 SECONDS TO KEEP OR REVERT</span>
      <button class="st-btn st-btn--sm st-btn--primary u-right" id="btnTryCandidate">TRY CANDIDATE MODE</button>
    </div>
  </div>`;
}

/* ---------- render ---------- */
function render() {
  document.getElementById('tabTitle').innerHTML = `SYSTEM SETTINGS <b>// ${state.tab.toUpperCase()}</b>`;
  document.querySelectorAll('.stg-nav .st-navitem').forEach(b => b.classList.toggle('is-active', b.dataset.tab === state.tab));
  const content = document.getElementById('stgContent');
  let html = '';
  if (state.tab === 'display') html += displayHero();
  html += contentHTML();
  content.innerHTML = `<div class="stg-content-inner">${html}</div>`;
  document.getElementById('dirtyPill').className = 'dirty-pill ' + (dirty().length ? 'dirty-pill--dirty' : 'dirty-pill--clean');
  document.getElementById('dirtyPill').innerHTML = (dirty().length ? icon('i-warning', 'ic ic--sm') + 'UNSAVED CHANGES' : icon('i-apply', 'ic ic--sm') + 'ALL CHANGES APPLIED');
  document.getElementById('btnApply').disabled = dirty().length === 0;
  document.getElementById('btnRevert').disabled = dirty().length === 0;
  wire();
}

function wire() {
  // toggles
  document.querySelectorAll('input[data-set]').forEach(t => t.addEventListener('change', () => {
    const s = byId(t.dataset.set); state.pending[s.id] = t.checked;
    if (s.id === 'sim.freezeTime') render();
    else { t.closest('.st-row').classList.toggle('is-dirty', true); renderDirtyBadge(); }
  }));
  // sliders (drag)
  document.querySelectorAll('[data-slider]').forEach(sl => {
    const s = byId(sl.dataset.slider);
    const body = sl.querySelector('.st-slider__body');
    const move = e => {
      const r = body.getBoundingClientRect();
      let f = Math.max(0, Math.min(1, (e.clientX - r.left) / r.width));
      let v = s.min + f * (s.max - s.min);
      if (s.step) v = Math.round(v / s.step) * s.step;
      else if (s.max > 20) v = Math.round(v);
      state.pending[s.id] = v;
      sl.querySelector('.st-slider__fill').style.width = (f * 100) + '%';
      sl.querySelector('.st-slider__thumb').style.left = (f * 100) + '%';
      sl.querySelector('.st-slider__readout').textContent = fmtVal(s, v);
      sl.closest('.st-row')?.classList.add('is-dirty');
      renderDirtyBadge();
      if (s.id === 'camera.fov' || s.id === 'camera.exposure') { const h = document.querySelector('.cam-split'); if (h) h.outerHTML = projectionHero(); }
    };
    body.addEventListener('mousedown', e => {
      move(e);
      const mm = ev => move(ev), mu = () => { document.removeEventListener('mousemove', mm); document.removeEventListener('mouseup', mu); render(); };
      document.addEventListener('mousemove', mm); document.addEventListener('mouseup', mu);
    });
    body.addEventListener('click', move);
  });
  // segments
  document.querySelectorAll('[data-seg]').forEach(seg => seg.querySelectorAll('.st-seg__opt').forEach(o => o.addEventListener('click', () => {
    const s = byId(seg.dataset.seg); state.pending[s.id] = o.dataset.val; render();
  })));
  // dropdowns
  document.querySelectorAll('[data-dd]').forEach(dd => {
    const s = byId(dd.dataset.dd);
    const btn = dd.querySelector('.st-dd__btn');
    btn.addEventListener('click', () => {
      const open = !dd.querySelector('.st-dd__menu');
      document.querySelectorAll('.st-dd__menu').forEach(m => m.remove());
      if (open) {
        const menu = document.createElement('div'); menu.className = 'st-dd__menu';
        menu.innerHTML = s.options.map(o => `<div class="st-dd__item ${state.pending[s.id] === o ? 'is-selected' : ''}" data-val="${o}">${o.toUpperCase()}</div>`).join('');
        dd.appendChild(menu);
        btn.classList.add('is-open');
        menu.querySelectorAll('.st-dd__item').forEach(it => it.addEventListener('click', () => {
          state.pending[s.id] = it.dataset.val; render();
        }));
      } else btn.classList.remove('is-open');
    });
  });
  // presets
  document.querySelectorAll('[data-preset]').forEach(p => p.addEventListener('click', () => {
    const name = p.dataset.preset;
    const table = {
      low:     { 'graphics.renderScale': 50, 'graphics.shadowQuality': 'OFF', 'graphics.voxelGiQuality': 'OFF', 'graphics.bloomQuality': 'OFF', 'graphics.bloomIntensity': 100, 'graphics.ssr': false, 'graphics.gtao': false, 'graphics.taa': true, 'graphics.sharpenStrength': 100, 'graphics.pom': false, 'graphics.fog': true, 'graphics.vignette': true },
      medium:  { 'graphics.renderScale': 100, 'graphics.shadowQuality': 'HIGH 2048', 'graphics.voxelGiQuality': 'OFF', 'graphics.bloomQuality': 'STANDARD', 'graphics.bloomIntensity': 100, 'graphics.ssr': true, 'graphics.gtao': true, 'graphics.taa': true, 'graphics.sharpenStrength': 100, 'graphics.pom': false, 'graphics.fog': true, 'graphics.vignette': true },
      high:    { 'graphics.renderScale': 100, 'graphics.shadowQuality': 'HIGH 2048', 'graphics.voxelGiQuality': 'STANDARD', 'graphics.bloomQuality': 'STANDARD', 'graphics.bloomIntensity': 100, 'graphics.ssr': true, 'graphics.gtao': true, 'graphics.taa': true, 'graphics.sharpenStrength': 100, 'graphics.pom': false, 'graphics.fog': true, 'graphics.vignette': true },
      ultra:   { 'graphics.renderScale': 100, 'graphics.shadowQuality': 'ULTRA 4096', 'graphics.voxelGiQuality': 'HIGH', 'graphics.bloomQuality': 'HIGH', 'graphics.bloomIntensity': 100, 'graphics.ssr': true, 'graphics.gtao': true, 'graphics.taa': true, 'graphics.sharpenStrength': 100, 'graphics.pom': true, 'graphics.fog': true, 'graphics.vignette': true },
    }[name];
    Object.entries(table).forEach(([k, v]) => state.pending[k] = v);
    state.pending['graphics.qualityTier'] = name;
    render();
  }));
  // faders
  document.querySelectorAll('[data-fader]').forEach(f => {
    const id = f.dataset.fader;
    const move = e => {
      const r = f.getBoundingClientRect();
      const v = Math.round(Math.max(0, Math.min(100, (e.clientX - r.left) / r.width * 100)));
      state.pending[id] = v; state.muted = false; render();
    };
    f.addEventListener('mousedown', e => {
      move(e);
      const mm = ev => move(ev), mu = () => { document.removeEventListener('mousemove', mm); document.removeEventListener('mouseup', mu); };
      document.addEventListener('mousemove', mm); document.addEventListener('mouseup', mu);
    });
  });
  const btnTest = document.getElementById('btnAudioTest');
  if (btnTest) btnTest.addEventListener('click', () => { state.testing = true; render(); setTimeout(() => { state.testing = false; render(); }, 1400); });
  const btnMute = document.getElementById('btnMute');
  if (btnMute) btnMute.addEventListener('click', () => { state.muted = !state.muted; render(); });
  const btnCandidate = document.getElementById('btnTryCandidate');
  if (btnCandidate) btnCandidate.addEventListener('click', () => openCountdown());
  const btnRestart = document.getElementById('btnRestart');
  if (btnRestart) btnRestart.addEventListener('click', () => openModal('gpuRestart'));
  // display candidate bar visibility
  const bar = document.getElementById('candidateBar');
  if (bar) {
    const staged = ['display.mode', 'display.resolution', 'display.refresh'].some(id => JSON.stringify(state.pending[id]) !== JSON.stringify(state.applied[id]));
    bar.classList.toggle('show', staged);
    if (staged) document.getElementById('candidateVal').textContent = `${String(state.pending['display.mode']).toUpperCase()} · ${state.pending['display.resolution'].toUpperCase()} · ${state.pending['display.refresh'].toUpperCase()}`;
  }
  const banner = document.getElementById('restartBanner');
  if (banner) banner.classList.toggle('show', state.pending['display.gpuMode'] !== state.applied['display.gpuMode']);
}

function renderDirtyBadge() {
  const pill = document.getElementById('dirtyPill');
  pill.className = 'dirty-pill ' + (dirty().length ? 'dirty-pill--dirty' : 'dirty-pill--clean');
  pill.innerHTML = dirty().length ? icon('i-warning', 'ic ic--sm') + 'UNSAVED CHANGES' : icon('i-apply', 'ic ic--sm') + 'ALL CHANGES APPLIED';
  document.getElementById('btnApply').disabled = dirty().length === 0;
  document.getElementById('btnRevert').disabled = dirty().length === 0;
}

function clearSearch() { state.search = ''; document.getElementById('stgSearch').value = ''; render(); }

/* ---------- modals & countdown ---------- */
function openModal(kind) {
  const wrap = document.getElementById('modalWrap');
  const modals = {
    reset: `<div class="st-modal"><div class="st-microlabel" style="text-align:center;font-family:var(--font-mono);font-size:9px;letter-spacing:.3em;color:var(--brass-hi);text-transform:uppercase;margin-bottom:12px">CONFIRM // RESET</div>
      <div class="st-modal__title">RESET ALL SETTINGS?</div>
      <div class="st-modal__body">Every row returns to its registry default. This stages the reset — APPLY still commits it.</div>
      <div class="st-modal__actions"><button class="st-btn st-btn--danger" onclick="doReset()">RESET DEFAULTS</button><button class="st-btn" onclick="closeModal()">CANCEL</button></div></div>`,
    discard: `<div class="st-modal"><div class="st-microlabel" style="text-align:center;font-family:var(--font-mono);font-size:9px;letter-spacing:.3em;color:var(--brass-hi);text-transform:uppercase;margin-bottom:12px">CONFIRM // UNSAVED SETTING CHANGES</div>
      <div class="st-modal__title">UNSAVED SETTING CHANGES</div>
      <div class="st-modal__body">You changed ${dirty().length} row${dirty().length === 1 ? '' : 's'} without applying.</div>
      <div class="st-modal__actions"><button class="st-btn st-btn--primary" onclick="doApply(true)">APPLY &amp; CLOSE</button><button class="st-btn st-btn--danger" onclick="doDiscard()">DISCARD</button><button class="st-btn" onclick="closeModal()">CANCEL</button></div></div>`,
    gpuRestart: `<div class="st-modal"><div class="st-microlabel" style="text-align:center;font-family:var(--font-mono);font-size:9px;letter-spacing:.3em;color:var(--brass-hi);text-transform:uppercase;margin-bottom:12px">CONFIRM // GPU ADAPTER</div>
      <div class="st-modal__title">RESTART TO APPLY GPU ADAPTER?</div>
      <div class="st-modal__body">The world is saved first, then the game relaunches on the selected adapter.</div>
      <div class="st-modal__actions"><button class="st-btn st-btn--primary" onclick="closeModal()">APPLY &amp; RESTART</button><button class="st-btn" onclick="closeModal()">CANCEL</button></div></div>`,
  };
  wrap.innerHTML = modals[kind]; wrap.classList.add('show');
}
function closeModal() { document.getElementById('modalWrap').classList.remove('show'); }
function doReset() { SETTINGS.forEach(s => state.pending[s.id] = s.def); closeModal(); render(); }
function doApply(close) { SETTINGS.forEach(s => state.applied[s.id] = state.pending[s.id]); closeModal(); render(); toast('SETTINGS', 'APPLIED', 'success'); }
function doDiscard() { SETTINGS.forEach(s => state.pending[s.id] = state.applied[s.id]); closeModal(); render(); toast('SETTINGS', 'STAGED CHANGES DISCARDED', 'info'); }

let countdownTimer = null;
function openCountdown() {
  const wrap = document.getElementById('modalWrap');
  wrap.innerHTML = `<div class="st-modal">
    <div class="st-microlabel" style="text-align:center;font-family:var(--font-mono);font-size:9px;letter-spacing:.3em;color:var(--brass-hi);text-transform:uppercase;margin-bottom:4px">CONFIRM // DISPLAY</div>
    <div class="st-modal__title">KEEP THIS DISPLAY MODE?</div>
    <div class="candidate-line">${String(state.pending['display.mode']).toUpperCase()} · ${state.pending['display.resolution'].toUpperCase()} · ${state.pending['display.refresh'].toUpperCase()}</div>
    <div class="countdown-ring" id="cdRing">
      <svg width="108" height="108"><circle cx="54" cy="54" r="46" fill="none" stroke="rgba(51,69,79,0.6)" stroke-width="6"/><circle class="arc" id="cdArc" cx="54" cy="54" r="46" fill="none" stroke="var(--amber)" stroke-width="6" stroke-dasharray="289" stroke-dashoffset="0"/></svg>
      <div class="sec"><b id="cdSec">12</b><span>SECONDS</span></div>
    </div>
    <div class="revert-note">REVERTING AUTOMATICALLY IN <span id="cdSec2">12</span> SECONDS…</div>
    <div class="st-modal__actions">
      <button class="st-btn st-btn--primary" onclick="keepMode()">KEEP</button>
      <button class="st-btn st-btn--danger" onclick="revertMode()">REVERT</button>
    </div></div>`;
  wrap.classList.add('show');
  let t = 12;
  const arc = document.getElementById('cdArc');
  clearInterval(countdownTimer);
  countdownTimer = setInterval(() => {
    t--;
    const ring = document.getElementById('cdRing');
    if (ring && t <= 3) { ring.classList.add('critical'); arc.style.stroke = 'var(--red)'; }
    document.getElementById('cdSec').textContent = t;
    document.getElementById('cdSec2').textContent = t;
    arc.style.strokeDashoffset = 289 * (1 - t / 12);
    if (t <= 0) { clearInterval(countdownTimer); revertMode(true); }
  }, 1000);
}
function keepMode() { clearInterval(countdownTimer); ['display.mode','display.resolution','display.refresh'].forEach(id => { state.applied[id] = state.pending[id]; }); closeModal(); render(); toast('DISPLAY', 'MODE KEPT: ' + state.pending['display.resolution'], 'success'); }
function revertMode(timeout) {
  clearInterval(countdownTimer);
  ['display.mode','display.resolution','display.refresh'].forEach(id => { state.pending[id] = state.applied[id]; });
  closeModal(); render();
  toast('DISPLAY', timeout ? 'UNCHANGED — PREVIOUS MODE RESTORED' : 'PREVIOUS MODE RESTORED', 'warn');
}

function toast(title, body, tone) {
  const zone = document.getElementById('toastZone');
  const el = document.createElement('div');
  el.className = `st-toast st-toast--${tone || 'info'}`;
  el.innerHTML = `${icon(tone === 'success' ? 'i-apply' : tone === 'warn' ? 'i-warning' : tone === 'error' ? 'i-danger' : 'i-info', 'ic ic--md')}<div><div class="st-toast__title">${title}</div><div class="st-toast__body">${body}</div></div>`;
  zone.appendChild(el);
  setTimeout(() => el.remove(), 4000);
}

/* ---------- shell events ---------- */
document.getElementById('stgSearch').addEventListener('input', e => { state.search = e.target.value; render(); });
document.getElementById('btnApply').addEventListener('click', () => doApply());
document.getElementById('btnRevert').addEventListener('click', () => doDiscard());
document.getElementById('btnReset').addEventListener('click', () => openModal('reset'));
document.getElementById('btnClose').addEventListener('click', () => { if (dirty().length) openModal('discard'); });
document.getElementById('btnBack').addEventListener('click', () => { if (dirty().length) openModal('discard'); });

/* ---------- QA harness ---------- */
window.setStage = function (stage, arg) {
  if (stage === 'dirty') { state.pending['graphics.qualityTier'] = 'high'; state.pending['graphics.renderScale'] = 75; render(); }
  else if (stage === 'search') { state.search = arg || 'shadow'; document.getElementById('stgSearch').value = state.search; render(); }
  else if (stage === 'searchempty') { state.search = arg || 'raytracing'; document.getElementById('stgSearch').value = state.search; render(); }
  else if (stage === 'custom') { state.pending['graphics.qualityTier'] = 'medium'; state.pending['graphics.bloomIntensity'] = 140; render(); }
  else if (stage === 'pom') { state.pending['graphics.pom'] = true; render(); }
  else if (stage === 'countdown') { openCountdown(); }
  else if (stage === 'restartpending') { state.pending['display.gpuMode'] = 'nvidia (prime offload)'; render(); setTimeout(() => openModal('gpuRestart'), 60); }
  else if (stage === 'candidate') { state.pending['display.mode'] = 'fullscreen'; state.pending['display.resolution'] = '2560x1440'; state.pending['display.refresh'] = '165 Hz'; render(); }
  else if (stage === 'muted') { state.muted = true; render(); }
  else if (stage === 'test') { state.testing = true; render(); }
  else if (stage === 'freeze') { state.pending['sim.freezeTime'] = true; render(); }
  else if (stage === 'fov') { state.pending['camera.fov'] = 105; render(); }
  else if (stage === 'reset') { openModal('reset'); }
  else if (stage === 'ddopen') { render(); setTimeout(() => { const dd = document.querySelector('[data-dd] .st-dd__btn'); if (dd) dd.click(); }, 80); }
  else if (stage === 'reduced') { document.body.classList.add('reduced-motion'); }
  else if (stage === 'hover') { document.querySelector('.preset-card')?.focus(); }
  else if (stage === 'clean') { SETTINGS.forEach(s => state.pending[s.id] = s.def); render(); }
};

/* ---------- boot ---------- */
const q = new URLSearchParams(location.search);
if (q.get('tab') && TABS.some(t => t.id === q.get('tab'))) state.tab = q.get('tab');
if (q.get('state')) setTimeout(() => window.setStage(q.get('state'), q.get('arg')), 100);
buildNav();
render();
