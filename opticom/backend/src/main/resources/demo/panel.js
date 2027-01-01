'use strict';

// A door panel for the demo. A real one is device-client/device_client.py.
const $ = id => document.getElementById(id);
const PANEL = { deviceId: 'PANEL_A_001', token: 'demo-token-panel-a', hwInfo: 'Browser demo' };
let socket;

function send(type, payload = {}) {
  socket.send(JSON.stringify({ type, payload }));
}

const answers = {
  REGISTER_ACK() {
    $('who').textContent = PANEL.deviceId;
    $('ring').disabled = false;
    $('state').textContent = 'Ready';
  },
  CALL_INITIATED: p => {
    $('state').textContent = p.notified ? 'Ringing...' : 'Ringing, but nobody has the page open';
  },
  CALL_FAILED() { $('state').textContent = 'There is no such apartment'; },
  CALL_ANSWERED() { $('state').textContent = 'Answered'; },
  CALL_REJECTED() { $('state').textContent = 'Rejected'; },
  DOOR_REQUESTED: p => send('DOOR_READY', p),
  OPEN_DOOR(p) {
    $('state').textContent = 'The door is open';
    send('OPEN_DOOR_ACK', { actionId: p.actionId, ok: true });
  },
};

function connect() {
  socket = new WebSocket(`${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/ws/device`);
  socket.onopen = () => send('REGISTER', PANEL);
  socket.onmessage = event => {
    const { type, payload } = JSON.parse(event.data);
    answers[type]?.(payload);
  };
  socket.onclose = event => {
    $('ring').disabled = true;
    $('who').textContent = 'Not connected';
    $('state').textContent = event.reason || 'Connection lost';
    if (event.code !== 1000 && event.code !== 1008) setTimeout(connect, 3000);
  };
}

for (const key of ['1', '2', '3', '4', '5', '6', '7', '8', '9', 'Clear', '0']) {
  const button = document.createElement('button');
  button.className = 'plain';
  button.textContent = key;
  button.onclick = () => {
    const text = $('screen').value;
    $('screen').value = key === 'Clear' ? '' : (text + key).slice(0, 5);
  };
  $('keys').append(button);
}
$('ring').onclick = () => send('BUTTON_PRESS', { apartmentNumber: $('screen').value });
setInterval(() => { if (socket?.readyState === WebSocket.OPEN && !$('ring').disabled) send('HEARTBEAT'); }, 30000);
connect();
