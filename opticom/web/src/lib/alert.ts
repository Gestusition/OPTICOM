/** What tells a person about a ring when nobody looks at the page. */
type Kind = 'sound' | 'notification';

export function wants(kind: Kind) {
  try {
    const saved = localStorage.getItem(`opticom-${kind}`);
    return saved === null ? kind === 'sound' : saved === 'on';
  } catch {
    return kind === 'sound';
  }
}

export function setWants(kind: Kind, on: boolean) {
  try {
    localStorage.setItem(`opticom-${kind}`, on ? 'on' : 'off');
  } catch {
    // Cannot be kept, so the next visit starts with the default.
  }
}

let audio: AudioContext | undefined;

/** Two soft tones, like a door bell. Browsers allow it after the first click on the page. */
export function chime() {
  if (!wants('sound')) return;
  audio ??= new AudioContext();
  if (audio.state === 'suspended') void audio.resume();
  for (const [delay, pitch] of [[0, 660], [0.35, 523]]) {
    const at = audio.currentTime + delay;
    const tone = new OscillatorNode(audio, { frequency: pitch });
    const volume = new GainNode(audio, { gain: 0 });
    volume.gain.linearRampToValueAtTime(0.25, at + 0.02);
    volume.gain.exponentialRampToValueAtTime(0.001, at + 0.8);
    tone.connect(volume).connect(audio.destination);
    tone.start(at);
    tone.stop(at + 0.8);
  }
}

export function notify(door: string): Notification | undefined {
  if (!document.hidden || !wants('notification')) return undefined;
  if (!('Notification' in window) || Notification.permission !== 'granted') return undefined;
  try {
    const note = new Notification('Somebody is at the door', { body: door, tag: 'opticom-ring' });
    note.onclick = () => { window.focus(); note.close(); };
    return note;
  } catch {
    return undefined; // Android shows notifications only for installed pages
  }
}
