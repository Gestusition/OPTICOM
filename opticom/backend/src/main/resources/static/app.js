'use strict';

const $ = id => document.getElementById(id);
const STATUS = {
  INITIATED: 'Ringing', ANSWERED: 'Answered', REJECTED: 'Rejected', MISSED: 'Missed',
};
let session = load();
let me = null;
let timer = null;
let call = null;

// --- session and server ------------------------------------------------------

function load() {
  try { return JSON.parse(localStorage.getItem('opticom')); } catch { return null; }
}

function keep(value) {
  session = value;
  try {
    if (value) localStorage.setItem('opticom', JSON.stringify(value));
    else localStorage.removeItem('opticom');
  } catch { /* private window: the session ends with the page */ }
}

async function send(method, path, body, token) {
  const headers = {};
  if (body) headers['Content-Type'] = 'application/json';
  if (token) headers.Authorization = `Bearer ${token}`;
  let response;
  try {
    // Without a limit one request that hangs would stop the page from seeing any ring.
    response = await fetch(path, {
      method, headers, body: body && JSON.stringify(body), signal: AbortSignal.timeout(8000),
    });
  } catch {
    throw Object.assign(new Error('Cannot reach the server'), { offline: true });
  }
  const text = await response.text();
  let data = {};
  try { data = text ? JSON.parse(text) : {}; } catch { /* not JSON */ }
  return { ok: response.ok, status: response.status, data };
}

/** Calls the API and renews the session once when it ran out. */
async function api(method, path, body) {
  let answer = await send(method, path, body, session?.accessToken);
  if (answer.status === 401 && session) {
    const renewed = await send('POST', '/api/auth/refresh', { refreshToken: session.refreshToken });
    if (renewed.status !== 401 && !renewed.ok) throw new Error('The server has a problem, trying again');
    if (!renewed.ok) {
      signOut();
      throw new Error('Your session has ended, please sign in again');
    }
    keep(renewed.data);
    answer = await send(method, path, body, session.accessToken);
  }
  if (!answer.ok) {
    throw Object.assign(new Error(answer.data.error || `Error ${answer.status}`), { status: answer.status });
  }
  return answer.data;
}

function say(text, bad = false) {
  $('message').textContent = text;
  $('message').classList.toggle('bad', bad);
}

/** Runs an action, disables its button meanwhile, and shows what went wrong. */
async function run(button, action) {
  button.disabled = true;
  try {
    await action();
  } catch (e) {
    say(e.message, true);
  } finally {
    button.disabled = false;
  }
}

function signOut() {
  clearTimeout(timer);
  keep(null);
  me = null;
  show();
}

// --- drawing -------------------------------------------------------------------

function item(text, detail, extra) {
  const li = document.createElement('li');
  const main = document.createElement('div');
  main.append(text);
  if (detail) {
    const small = document.createElement('small');
    small.textContent = detail;
    main.append(document.createElement('br'), small);
  }
  li.append(main);
  if (extra) li.append(extra);
  return li;
}

function fill(id, items, empty) {
  $(id).replaceChildren(...(items.length ? items : [item(empty)]));
}

function when(text) {
  return new Date(text).toLocaleString('en-GB', { dateStyle: 'short', timeStyle: 'short' });
}

function show() {
  $('login-view').hidden = Boolean(me);
  $('home-view').hidden = !me;
  $('logout').hidden = !me;
  $('admin').hidden = me?.role !== 'ADMIN';
  $('device-token').hidden = true;
  $('building').textContent = me?.buildingName || 'Opticom';
  $('who').textContent = me ? (me.fullName || me.username) : '';
}

async function start() {
  me = await api('GET', '/api/users/me');
  say('');
  show();
  live(); // first, so that a problem with the lists never hides a ring
  await Promise.all([doors(), announcements(), calls()]);
}

/** Opens the page with the kept session, and tries until the server answers. */
async function resume() {
  try {
    await start();
  } catch (e) {
    say(e.message, true);
    if (session && !me) setTimeout(resume, 3000);
  }
}

async function doors() {
  const list = await api('GET', '/api/devices');
  fill('doors', list.map(d => {
    const button = document.createElement('button');
    button.textContent = 'Open';
    const state = d.stuck ? 'The door may be stuck open!' : d.online ? 'Online' : 'Offline';
    button.disabled = !d.online;
    button.setAttribute('aria-label', `Open ${d.name || d.deviceId}`);
    button.onclick = () => run(button, () => open(d.deviceId));
    return item(d.name || d.deviceId, state, button);
  }), 'No door panels yet.');
}

async function announcements() {
  const list = await api('GET', `/api/buildings/${me.buildingId}/announcements`);
  fill('announcements', list.map(a => item(a.title, [a.body, when(a.createdAt)].filter(Boolean).join(' · '))),
    'No announcements.');
}

async function calls() {
  const list = await api('GET', `/api/users/${me.id}/calls?limit=5`);
  fill('calls', list.map(c => item(STATUS[c.status] || c.status, `${c.deviceId} · ${when(c.startedAt)}`)),
    'No calls.');
}

// --- doors and calls -------------------------------------------------------------

/** Says that the door is open only when the panel confirmed it. */
async function open(deviceId) {
  say('Opening the door...');
  const path = `/api/devices/${encodeURIComponent(deviceId)}/open-door`;
  let sent;
  try {
    sent = await api('POST', path, {});
  } catch (e) {
    throw e.status === 503 ? new Error('The panel is offline, the door was not opened') : e;
  }
  for (let i = 0; i < 20; i++) {
    const { status } = await api('GET', `${path}/${sent.logId}`);
    if (status === 'OPENED') return say('The door is open');
    if (status === 'EXPIRED') throw new Error('The panel was too slow, the door was not opened. Try again');
    if (status !== 'SENT' && status !== 'OPENING') throw new Error('The panel could not open the door');
    await new Promise(done => setTimeout(done, 500));
  }
  throw new Error('The panel did not answer, the door may still be closed');
}

async function live() {
  clearTimeout(timer);
  if (!me) return;
  try {
    const now = await api('GET', '/api/live');
    const next = now.ringing[0] || null;
    if (next?.id !== call?.id) {
      if (next && navigator.vibrate) navigator.vibrate([300, 150, 300]);
      calls().catch(() => {});
    }
    call = next;
    $('ringing').hidden = !call;
    $('ringing-where').textContent = call ? (call.deviceName || call.deviceId) : '';
    document.title = call ? 'Somebody is at the door!' : 'Opticom';
    $('alarms').hidden = !now.alarms.length;
    fill('alarm-list', now.alarms.map(a =>
      item(`Apartment ${a.apartmentNumber || '?'} (${a.username})`, [a.location, when(a.createdAt)].filter(Boolean).join(' · '))), '');
    if ($('message').dataset.offline) {
      delete $('message').dataset.offline;
      say('');
    }
  } catch (e) {
    if (e.offline) $('message').dataset.offline = '1';
    say(e.message, true);
  }
  if (me) timer = setTimeout(live, 2000);
}

// --- buttons and forms -------------------------------------------------------------

function onSubmit(id, action) {
  $(id).addEventListener('submit', event => {
    event.preventDefault();
    const form = event.target;
    const values = Object.fromEntries([...new FormData(form)].filter(([, v]) => v !== ''));
    run(form.querySelector('button'), () => action(values, form));
  });
}

onSubmit('login', async (values, form) => {
  const answer = await send('POST', '/api/auth/login', values);
  if (!answer.ok) throw new Error(answer.status === 401 ? 'Wrong username or password' : 'Could not sign in');
  keep(answer.data);
  form.reset();
  await start();
});

onSubmit('add-user', async (values, form) => {
  await api('POST', '/api/users', values);
  form.reset();
  say(`Added ${values.username}`);
});

onSubmit('add-device', async (values, form) => {
  const { token } = await api('POST', '/api/devices', values);
  form.reset();
  $('device-token').querySelector('code').textContent = token;
  $('device-token').hidden = false;
  say(`Added ${values.deviceId}`);
  await doors();
});

onSubmit('add-announcement', async (values, form) => {
  await api('POST', `/api/buildings/${me.buildingId}/announcements`, values);
  form.reset();
  say('Announcement published');
  await announcements();
});

$('logout').onclick = () => { signOut(); say(''); };

$('ring-open').onclick = event => run(event.target, async () => {
  const { id, deviceId } = call;
  await api('POST', `/api/calls/${id}/answer`);
  await open(deviceId);
  await live();
});

$('ring-reject').onclick = event => run(event.target, async () => {
  await api('POST', `/api/calls/${call.id}/reject`);
  say('Call rejected');
  await live();
});

$('panic').onclick = event => {
  if (!confirm('Report an emergency to the administrator?')) return;
  run(event.target, async () => {
    const answer = await api('POST', `/api/buildings/${me.buildingId}/panic`, {});
    if (answer.notified) say(`Administrators who see it now: ${answer.notified}`);
    else throw new Error('Recorded, but nobody can see it right now. Call security or 112.');
  });
};

setInterval(() => { if (me) doors().catch(() => {}); }, 10000);
show();
if (session) resume();
