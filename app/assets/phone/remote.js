'use strict';

const HOLD_MS = 420;
const REPEAT_MS = 130;
const SWIPE_STEP = 46;
const MAX_WAITING = 3;

const $ = id => document.getElementById(id);
const key = new URLSearchParams(location.search).get('k');
const pad = $('pad');
const standalone = navigator.standalone || matchMedia('(display-mode: standalone)').matches;
const iPhone = /iPhone|iPad/.test(navigator.userAgent);

/* The page is opened by the box's name. When nobody answers to the name, its last address is tried. */
const SHORT_MS = 2500;
let base = '';

async function ask(where, path, options, ms) {
  return fetch(`${where}/api/${path}`, { ...options, signal: AbortSignal.timeout(ms) });
}

async function call(path, body) {
  const options = { headers: { 'X-Key': key } };
  if (body !== undefined) Object.assign(options, { method: 'POST', body });
  const ms = ['key', 'pair', 'code'].includes(path) ? 15000 : 5000;
  let reply;
  try {
    reply = await ask(base, path, options, ms);
  } catch (error) {
    const other = base ? '' : localStorage.getItem('address');
    if (other === null || !await answers(other)) throw error;
    base = other;
    /* The press may have arrived even though its answer was late, so it is not sent twice. */
    if (body !== undefined && error.name === 'TimeoutError') throw error;
    reply = await ask(base, path, options, ms);
  }
  if (reply.status === 403) $('blocked').hidden = false;
  return reply;
}
async function answers(where) {
  try { return (await fetch(where + '/ping', { signal: AbortSignal.timeout(SHORT_MS) })).ok; } catch { return false; }
}

/* What the box said, shown between the buttons at the top. */
let clearing;
function say(text, problem, ms) {
  clearTimeout(clearing);
  $('status').textContent = text;
  $('status').classList.toggle('problem', !!problem);
  if (ms) clearing = setTimeout(() => say(''), ms);
}
const OFFLINE = 'אין קשר למכשיר. אולי הוא במצב שינה, או שהטלפון לא ב-Wi-Fi של הבית.';
const offline = () => say(OFFLINE, true);

/* Google's service on the TV may have forgotten us, and then the way back is a new code. */
async function refused(reply) {
  say(await reply.text(), true, 6000);
  if (!(await (await call('state')).json()).paired) openPairing();
}

/* Presses go out one at a time, so that they arrive in order. */
let last = Promise.resolve();
let waiting = 0;
function press(name, repeated) {
  if (repeated && waiting >= MAX_WAITING) return;
  waiting++;
  last = last.then(() => call('key', name)).then(async reply => {
    if (reply.ok) say('');
    else if (reply.status !== 403) await refused(reply);
  }).catch(offline).finally(() => { waiting--; });
}

function repeatWhileHeld(name, delay) {
  let timer = setTimeout(function again() {
    press(name, true);
    timer = setTimeout(again, REPEAT_MS);
  }, delay);
  return () => clearTimeout(timer);
}

/* Ordinary buttons. Click is left for VoiceOver and keyboards, which send no pointer. */
for (const button of document.querySelectorAll('[data-key]')) {
  const name = button.dataset.key;
  let stop = null;
  const up = () => {
    button.classList.remove('pressed');
    if (stop) stop();
    stop = null;
  };
  button.addEventListener('pointerdown', event => {
    if (event.button) return;
    button.classList.add('pressed');
    press(name);
    if ('repeat' in button.dataset) stop = repeatWhileHeld(name, HOLD_MS);
  });
  for (const type of ['pointerup', 'pointercancel', 'pointerleave']) button.addEventListener(type, up);
  button.addEventListener('click', event => { if (event.detail === 0) press(name); });
}

/* The planet: tap the middle for OK, an edge for an arrow, or swipe across it. */
const WAYS = { up: [0, -1], down: [0, 1], left: [-1, 0], right: [1, 0] };
let touch = null;

function light(name) {
  pad.classList.toggle('center', name === 'ok');
  if (WAYS[name]) {
    pad.style.setProperty('--x', WAYS[name][0]);
    pad.style.setProperty('--y', WAYS[name][1]);
  }
  pad.classList.add('pressed');
}
function rest() {
  pad.classList.remove('pressed', 'center');
}
function zone(event) {
  const box = pad.getBoundingClientRect();
  const x = (event.clientX - box.left) / box.width - .5;
  const y = (event.clientY - box.top) / box.height - .5;
  if (Math.hypot(x, y) < .2) return 'ok';
  return toward(x, y);
}
function toward(x, y) {
  if (Math.abs(x) > Math.abs(y)) return x > 0 ? 'right' : 'left';
  return y > 0 ? 'down' : 'up';
}

pad.addEventListener('pointerdown', event => {
  if (touch || event.button) return;
  pad.setPointerCapture(event.pointerId);
  const name = zone(event);
  touch = { id: event.pointerId, name, x: event.clientX, y: event.clientY, used: false };
  light(name);
  const mine = touch;
  touch.timer = setTimeout(() => {
    mine.used = true;
    if (name === 'ok') {
      press('hold');
    } else {
      press(name);
      mine.stop = repeatWhileHeld(name, REPEAT_MS);
    }
  }, HOLD_MS);
});
pad.addEventListener('pointermove', event => {
  if (!touch || event.pointerId !== touch.id || touch.stop) return;
  const x = event.clientX - touch.x;
  const y = event.clientY - touch.y;
  if (Math.hypot(x, y) > 14) {
    clearTimeout(touch.timer);
    touch.moved = true;
  }
  if (Math.max(Math.abs(x), Math.abs(y)) < SWIPE_STEP) return;
  const name = toward(x, y);
  touch.x = event.clientX;
  touch.y = event.clientY;
  touch.used = true;
  light(name);
  press(name, true);
});
function release(event) {
  if (!touch || event.pointerId !== touch.id) return;
  clearTimeout(touch.timer);
  if (touch.stop) touch.stop();
  if (event.type === 'pointerup' && !touch.used) {
    const x = event.clientX - touch.x;
    const y = event.clientY - touch.y;
    const name = touch.moved ? toward(x, y) : touch.name;
    light(name);
    press(name);
  }
  touch = null;
  setTimeout(() => { if (!touch) rest(); }, 120);
}
pad.addEventListener('pointerup', release);
pad.addEventListener('pointercancel', release);
for (const button of pad.querySelectorAll('button')) {
  button.addEventListener('click', event => { if (event.detail === 0) press(button.dataset.pad); });
}

const ARROWS = { ArrowUp: 'up', ArrowDown: 'down', ArrowLeft: 'left', ArrowRight: 'right', Backspace: 'back' };
addEventListener('keydown', event => {
  if (!$('typing').hidden || !ARROWS[event.key]) return;
  event.preventDefault();
  press(ARROWS[event.key], event.repeat);
});

/* Typing. The TV does not tell whether a text field is chosen, so the words say what to do. */
const text = $('text');
const edited = () => {
  /* With "auto" alone, an empty field would run from left to right. */
  text.dir = text.value ? 'auto' : 'rtl';
  $('send').disabled = !text.value;
};
function closeTyping() {
  text.blur();
  $('typing').hidden = true;
}
$('keys').addEventListener('click', () => {
  text.value = '';
  $('hint').textContent = 'קודם בחר בטלוויזיה שדה טקסט או חיפוש.';
  $('typing').hidden = false;
  edited();
  text.focus();
});
text.addEventListener('input', edited);
$('done').addEventListener('click', closeTyping);
$('typing').addEventListener('submit', async event => {
  event.preventDefault();
  if ($('send').disabled) return;
  $('send').disabled = true;
  try {
    const reply = await call('text', text.value);
    closeTyping();
    if (reply.ok) say('נשלח. לא רואים? בחר את שדה הטקסט בטלוויזיה ושלח שוב.', false, 6000);
    else await refused(reply);
  } catch {
    $('hint').textContent = OFFLINE;
  } finally {
    edited();
  }
});

/* Connecting to the TV, once. */
const code = $('code');
function openPairing() {
  closeTyping();
  $('enter').hidden = true;
  $('show').hidden = false;
  $('wrong').textContent = '';
  $('pairing').hidden = false;
}
async function askForCode() {
  code.value = '';
  $('pair').disabled = true;
  $('show').hidden = true;
  $('enter').hidden = false;
  $('wrong').textContent = '';
  /* iPhones open the keyboard only during the tap itself, so before the TV has answered. */
  code.focus();
  try {
    const reply = await call('pair', '');
    if (reply.ok) return;
    openPairing();
    $('wrong').textContent = await reply.text();
  } catch {
    openPairing();
    $('wrong').textContent = OFFLINE;
  }
}
$('show').addEventListener('click', askForCode);
$('again').addEventListener('click', askForCode);
code.addEventListener('input', () => {
  code.value = code.value.toUpperCase().replace(/[^0-9A-F]/g, '');
  $('pair').disabled = code.value.length !== 6;
});
$('pairing').addEventListener('submit', async event => {
  event.preventDefault();
  if ($('pair').disabled) return;
  $('pair').disabled = true;
  try {
    const reply = await call('code', code.value);
    if (reply.ok) {
      code.blur();
      $('pairing').hidden = true;
      say('השלט מחובר.', false, 3000);
    } else {
      const why = await reply.text();
      openPairing();
      $('wrong').textContent = `${why} הצג קוד חדש ונסה שוב.`;
    }
  } catch {
    $('wrong').textContent = OFFLINE;
    $('pair').disabled = false;
  }
});

/* Apps on the box. The ones opened most from this phone come first. */
function counts() {
  try { return JSON.parse(localStorage.getItem('opened')) || {}; } catch { return {}; }
}
async function loadApps() {
  const { apps } = await (await call('apps')).json();
  const opened = counts();
  apps.sort((a, b) => (opened[b.id] || 0) - (opened[a.id] || 0));
  $('apps').replaceChildren(...apps.map(app => {
    const button = document.createElement('button');
    const image = document.createElement('img');
    const name = document.createElement('span');
    image.src = `${base}/api/icon?app=${encodeURIComponent(app.id)}&k=${encodeURIComponent(key)}`;
    image.alt = '';
    name.textContent = app.name;
    name.dir = 'auto';
    button.append(image, name);
    button.addEventListener('click', async () => {
      button.classList.add('pressed');
      setTimeout(() => button.classList.remove('pressed'), 400);
      try {
        const reply = await call('open', app.id);
        if (!reply.ok) return await refused(reply);
        say(`פותח את ${app.name}`, false, 2500);
        const now = counts();
        now[app.id] = (now[app.id] || 0) + 1;
        localStorage.setItem('opened', JSON.stringify(now));
      } catch {
        offline();
      }
    });
    return button;
  }));
}

/* Move from the box's address, which can change, to its name, before the icon is saved. */
async function moveToName() {
  if (standalone || !/^[0-9.]+$/.test(location.hostname)) return false;
  try {
    const name = await (await fetch('/ping', { signal: AbortSignal.timeout(SHORT_MS) })).text();
    const there = `http://${name}:${location.port}`;
    if (await (await fetch(there + '/ping', { signal: AbortSignal.timeout(SHORT_MS) })).text() !== name) return false;
    location.replace(`${there}/${location.search}`);
    return true;
  } catch {
    return false;
  }
}

async function refresh() {
  try {
    const reply = await call('state');
    if (!reply.ok) return;
    const state = await reply.json();
    if (state.address) localStorage.setItem('address', `http://${state.address}:${location.port}`);
    say(state.on ? '' : 'הטלוויזיה כבויה. לחיצה על כל כפתור מדליקה אותה.');
    if (!state.paired) openPairing();
    await loadApps();
  } catch {
    offline();
  }
}

document.addEventListener('contextmenu', event => event.preventDefault());
if (!key) {
  $('blocked').hidden = false;
} else {
  moveToName().then(moved => {
    if (moved) return;
    $('install').hidden = standalone || !iPhone;
    refresh();
  });
  $('skip').addEventListener('click', () => { $('install').hidden = true; });
  document.addEventListener('visibilitychange', () => { if (!document.hidden) refresh(); });
}
