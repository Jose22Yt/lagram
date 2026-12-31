/**
 * Lightweight procedural Web Audio synthesizer (zero audio file weight).
 * Automatically suspends AudioContext on mute or background pause for zero DSP drain.
 */
export class SoundFX {
  constructor() {
    this.ctx = null;
    this.enabled = true;
    this.paused = false;
    this.focused = true;
    this.silenceTimer = null;
  }

  unlock() {
    if (!this.enabled || this.paused || !this.focused) return;
    if (!this.ctx && (window.AudioContext || window.webkitAudioContext)) {
      const AC = window.AudioContext || window.webkitAudioContext;
      try { this.ctx = new AC(); } catch { return; }
      this._sleepAfterSilence();
    }
    if (this.ctx && this.ctx.state === "suspended") {
      this._sleepAfterSilence();
      this.ctx.resume().catch(() => {});
    }
  }

  _sleepAfterSilence() {
    clearTimeout(this.silenceTimer);
    this.silenceTimer = setTimeout(() => {
      if (this.ctx?.state === "running") this.ctx.suspend().catch(() => {});
    }, 2000);
  }

  setFocus(hasFocus) {
    this.focused = Boolean(hasFocus);
    if (!this.focused && this.ctx) {
      clearTimeout(this.silenceTimer);
      this.ctx.suspend().catch(() => {});
    }
  }

  suspend() {
    this.paused = true;
    clearTimeout(this.silenceTimer);
    if (this.ctx) {
      this.ctx.suspend().catch(() => {});
    }
  }

  dispose() {
    this.paused = true;
    clearTimeout(this.silenceTimer);
    if (this.ctx && this.ctx.state !== "closed") this.ctx.close().catch(() => {});
    this.ctx = null;
  }

  resume() {
    this.paused = false;
  }

  setEnabled(on) {
    this.enabled = Boolean(on);
    if (!this.enabled && this.ctx) {
      clearTimeout(this.silenceTimer);
      this.ctx.suspend().catch(() => {});
    }
  }

  _tone(freq, endFreq, dur, type = "sine", vol = 0.08, delay = 0) {
    if (!this.enabled || this.paused || !this.focused || !this.ctx) return;
    if (this.ctx.state === "suspended") this.ctx.resume().catch(() => {});
    this._sleepAfterSilence();
    const t0 = this.ctx.currentTime + delay;
    const osc = this.ctx.createOscillator();
    const gain = this.ctx.createGain();
    osc.type = type;
    osc.frequency.setValueAtTime(freq, t0);
    if (endFreq !== freq) {
      osc.frequency.exponentialRampToValueAtTime(Math.max(40, endFreq), t0 + dur);
    }
    gain.gain.setValueAtTime(vol, t0);
    gain.gain.exponentialRampToValueAtTime(0.0001, t0 + dur);
    osc.connect(gain);
    gain.connect(this.ctx.destination);
    osc.start(t0);
    osc.stop(t0 + dur + 0.02);
  }

  jump(role) {
    const base = role === "fire" ? 290 : 340;
    this._tone(base, base * 1.8, 0.12, "triangle", 0.07);
  }

  diamond(role) {
    const base = role === "fire" ? 660 : 784;
    this._tone(base, base * 1.25, 0.09, "sine", 0.09);
    this._tone(base * 1.5, base * 1.5, 0.14, "sine", 0.06, 0.05);
  }

  lever() {
    this._tone(180, 110, 0.08, "square", 0.05);
  }

  plate() {
    this._tone(420, 520, 0.06, "triangle", 0.05);
  }

  death() {
    this._tone(240, 65, 0.32, "sawtooth", 0.08);
  }

  victory() {
    this._tone(523, 523, 0.14, "triangle", 0.09, 0);
    this._tone(659, 659, 0.14, "triangle", 0.09, 0.11);
    this._tone(784, 784, 0.16, "triangle", 0.09, 0.22);
    this._tone(1046, 1046, 0.32, "sine", 0.1, 0.34);
  }

  chatPop() {
    this._tone(587, 740, 0.06, "sine", 0.05);
  }
}
