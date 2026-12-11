// Efeitos sonoros sintetizados com Web Audio (sem arquivos de áudio):
// oscilador + varredura de frequência + envelope de volume; ruído para impactos.

let ctx = null;
let master = null;
let muted = localStorage.getItem("armazem:mute") === "1";

function audio() {
  if (!ctx) {
    ctx = new AudioContext();
    master = ctx.createGain();
    master.gain.value = 0.22;
    master.connect(ctx.destination);
  }
  if (ctx.state === "suspended") ctx.resume();
  return ctx;
}

function tone({ freq, to = freq, dur = 0.1, type = "square", gain = 0.6, delay = 0 }) {
  if (muted) return;
  const a = audio();
  const t0 = a.currentTime + delay;
  const osc = a.createOscillator();
  const env = a.createGain();
  osc.type = type;
  osc.frequency.setValueAtTime(freq, t0);
  osc.frequency.exponentialRampToValueAtTime(Math.max(20, to), t0 + dur);
  env.gain.setValueAtTime(0.0001, t0);
  env.gain.exponentialRampToValueAtTime(gain, t0 + 0.008);
  env.gain.exponentialRampToValueAtTime(0.0001, t0 + dur);
  osc.connect(env).connect(master);
  osc.start(t0);
  osc.stop(t0 + dur + 0.02);
}

function noise({ dur = 0.12, gain = 0.5, delay = 0, cutoff = 1200 }) {
  if (muted) return;
  const a = audio();
  const t0 = a.currentTime + delay;
  const buffer = a.createBuffer(1, Math.ceil(a.sampleRate * dur), a.sampleRate);
  const data = buffer.getChannelData(0);
  for (let i = 0; i < data.length; i++) data[i] = Math.random() * 2 - 1;
  const src = a.createBufferSource();
  src.buffer = buffer;
  const filter = a.createBiquadFilter();
  filter.type = "lowpass";
  filter.frequency.value = cutoff;
  const env = a.createGain();
  env.gain.setValueAtTime(gain, t0);
  env.gain.exponentialRampToValueAtTime(0.0001, t0 + dur);
  src.connect(filter).connect(env).connect(master);
  src.start(t0);
}

const NOTES = { C5: 523.25, E5: 659.25, G5: 783.99, C6: 1046.5, A4: 440, F4: 349.23, D4: 293.66 };

export const sfx = {
  click: () => tone({ freq: 880, to: 660, dur: 0.05, gain: 0.25 }),
  step: () => tone({ freq: 140, to: 110, dur: 0.05, type: "triangle", gain: 0.35 }),
  pick: () => tone({ freq: 420, to: 840, dur: 0.09, gain: 0.35 }),
  deliver: () => {
    tone({ freq: NOTES.E5, dur: 0.08, gain: 0.35 });
    tone({ freq: NOTES.C6, dur: 0.16, gain: 0.35, delay: 0.07 });
  },
  bump: () => {
    noise({ dur: 0.12, gain: 0.6, cutoff: 900 });
    tone({ freq: 120, to: 60, dur: 0.14, type: "sawtooth", gain: 0.3 });
  },
  fail: () => [NOTES.A4, NOTES.F4, NOTES.D4].forEach((f, i) =>
    tone({ freq: f, to: f * 0.97, dur: 0.18, type: "triangle", gain: 0.45, delay: i * 0.16 })),
  error: () => {
    tone({ freq: 220, to: 110, dur: 0.25, type: "sawtooth", gain: 0.3 });
    noise({ dur: 0.08, gain: 0.3, cutoff: 600 });
  },
  win: () => [NOTES.C5, NOTES.E5, NOTES.G5, NOTES.C6].forEach((f, i) =>
    tone({ freq: f, dur: i === 3 ? 0.35 : 0.12, gain: 0.4, delay: i * 0.1 })),
  /** Entrega em combo: a nota sobe a cada passo do multiplicador (1,1× … 2,0×). */
  combo: (multiplier) => {
    const step = Math.round((multiplier - 1) * 10);
    const freq = NOTES.C5 * 2 ** (step / 12 * 2);
    tone({ freq, dur: 0.07, gain: 0.3 });
    tone({ freq: freq * 1.5, dur: 0.12, gain: 0.3, delay: 0.06 });
  },
  golden: () => [NOTES.C5, NOTES.E5, NOTES.G5, NOTES.C6, NOTES.G5, NOTES.C6].forEach((f, i) =>
    tone({ freq: f, dur: 0.1, gain: 0.35, delay: i * 0.06 })),
  star: (n) => tone({ freq: 660 + n * 220, to: 990 + n * 220, dur: 0.14, gain: 0.35 }),
  start: () => {
    tone({ freq: 330, to: 660, dur: 0.12, gain: 0.3 });
    tone({ freq: 660, to: 990, dur: 0.12, gain: 0.3, delay: 0.1 });
  },
};

export function isMuted() {
  return muted;
}

export function toggleMute() {
  muted = !muted;
  localStorage.setItem("armazem:mute", muted ? "1" : "0");
  if (!muted) sfx.click();
  return muted;
}
