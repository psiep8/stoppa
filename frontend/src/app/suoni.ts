import { Injectable } from '@angular/core';

/**
 * Effetti di gioco in file m4a leggeri (sottomazzo, fiches, piatto) e loop
 * jazz di sottofondo, piu' pochi toni sintetici per i gesti senza file.
 * L'AudioContext nasce al primo gesto dell'utente.
 */
@Injectable({ providedIn: 'root' })
export class Suoni {
  private contesto?: AudioContext;

  private rumore?: AudioBuffer;

  private silenzio = false;

  /** Loop jazz lounge di sottofondo: parte al primo gesto, a volume bassissimo. */
  private sottofondo?: HTMLAudioElement;

  private sottofondoVolume = 0.06;

  attivo(): boolean {
    return !this.silenzio;
  }

  impostaAttivo(attivo: boolean): void {
    this.silenzio = !attivo;
    if (attivo) {
      this.sblocca();
    } else if (this.sottofondo) {
      this.sottofondo.pause();
    }
  }

  /** Da chiamare su un click: i browser non fanno partire l'audio prima. */
  sblocca(): void {
    this.avviaSottofondo();
    if (!this.contesto) {
      const costruzione = window.AudioContext ?? (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
      if (!costruzione) {
        return;
      }
      this.contesto = new costruzione();
    }
    void this.contesto.resume();
  }

  /** Bussare sul tavolo: si passa. */
  passata(): void {
    this.rumoreBreve(0, 0.07, 380, 'lowpass', 0.22);
    this.rumoreBreve(0.11, 0.07, 340, 'lowpass', 0.2);
    this.tono(115, 0.1, 0.07);
  }

  /** Mazzo che si distribuisce. */
  carteDistribuite(): void {
    this.effetto('distribuzione', 0.35);
    for (let i = 0; i < 7; i++) {
      this.rumoreBreve(i * 0.06, 0.055, 2300 + Math.random() * 1400, 'bandpass', 0.09);
    }
  }

  /** Carte girate al confronto. */
  swishCarte(): void {
    for (let i = 0; i < 5; i++) {
      this.rumoreBreve(i * 0.045, 0.14, 1500 + i * 620, 'bandpass', 0.11);
    }
  }

  /** Fiche trascinate o puntate. */
  fiche(): void {
    this.effetto('fiches', 0.5);
    this.tono(1760, 0.09, 0.045);
    this.tono(2440, 0.07, 0.03, 0.012);
    this.rumoreBreve(0, 0.05, 5200, 'highpass', 0.05);
  }

  /** Fiche lanciate sul panno: un tic e poi il tonfo della pila. */
  gettaFiches(): void {
    this.effetto('fiches', 0.55);
    this.tono(1980, 0.08, 0.05);
    this.tono(1320, 0.12, 0.05, 0.1);
    this.rumoreBreve(0.08, 0.06, 3600, 'bandpass', 0.08);
  }

  /** Il vincitore raccoglie: le fiches sfiorano il panno e si raccolgono. */
  raccogliFiches(): void {
    this.effetto('piatto', 0.5);
    this.rumoreBreve(0, 0.16, 2900, 'bandpass', 0.1);
    this.tono(1650, 0.1, 0.04, 0.06);
    this.tono(2200, 0.09, 0.035, 0.2);
  }

  /** Monete che cadono nel piatto. */
  piatto(): void {
    this.effetto('piatto', 0.45);
    this.tono(1380, 0.12, 0.05);
    this.tono(2070, 0.1, 0.035, 0.06);
    this.rumoreBreve(0, 0.09, 4300, 'highpass', 0.07);
  }

  /** Il mazziere mischia: usato dalla scena di mischia e taglio. */
  mischia(): void {
    this.effetto('mischia', 0.55);
  }

  /** Il taglio del mazzo, dalla parte di chi distribuisce. */
  taglio(): void {
    this.effetto('taglio', 0.55);
  }

  /** Carte che volano sul tavolo: distribuzione e gesti veloci. */
  swoosh(): void {
    this.effetto('swoosh', 0.4);
  }

  /** Un effetto m4a breve, a basso volume, sopra il sottofondo jazz. */
  private effetto(nome: string, volume: number): void {
    if (this.silenzio) {
      return;
    }
    const elemento = new Audio(`/assets/audio/${nome}.m4a`);
    elemento.volume = volume;
    void elemento.play().catch(() => {});
  }

  /** Chiusura di partita. */
  vittoria(): void {
    [523.25, 659.25, 783.99, 1046.5].forEach((frequenza, indice) =>
      this.tono(frequenza, 0.36, 0.055, indice * 0.09, 'triangle'),
    );
  }

  /** Loop jazz di 120 secondi: volume molto basso, sotto alle voci della chat. */
  private avviaSottofondo(): void {
    if (this.silenzio || this.sottofondo) {
      return;
    }
    const elemento = new Audio('/assets/audio/jazz-lounge.m4a');
    elemento.loop = true;
    elemento.volume = this.sottofondoVolume;
    elemento.preload = 'auto';
    this.sottofondo = elemento;
    void elemento.play().catch(() => {
      this.sottofondo = undefined;
    });
  }

  /** Il loop resta sotto alle voci: quando la chat parla, abbasso ancora di piu'. */
  impostaSottofondoVolume(volume: number): void {
    this.sottofondoVolume = Math.min(0.2, Math.max(0.02, volume));
    if (this.sottofondo) {
      this.sottofondo.volume = this.sottofondoVolume;
    }
  }

  private tono(frequenza: number, durata: number, volume: number, ritardo = 0, forma: OscillatorType = 'sine'): void {
    const contesto = this.pronto();
    if (!contesto) {
      return;
    }
    const oscillatore = contesto.createOscillator();
    oscillatore.type = forma;
    oscillatore.frequency.value = frequenza;
    const guadagno = contesto.createGain();
    const inizio = contesto.currentTime + ritardo;
    guadagno.gain.setValueAtTime(0, inizio);
    guadagno.gain.linearRampToValueAtTime(volume, inizio + 0.005);
    guadagno.gain.exponentialRampToValueAtTime(0.0001, inizio + durata);
    oscillatore.connect(guadagno).connect(contesto.destination);
    oscillatore.start(inizio);
    oscillatore.stop(inizio + durata + 0.03);
  }

  private rumoreBreve(
    ritardo: number,
    durata: number,
    frequenza: number,
    tipo: BiquadFilterType,
    volume: number,
  ): void {
    const contesto = this.pronto();
    if (!contesto) {
      return;
    }
    const sorgente = contesto.createBufferSource();
    sorgente.buffer = this.bufferRumore(contesto);
    const filtro = contesto.createBiquadFilter();
    filtro.type = tipo;
    filtro.frequency.value = frequenza;
    filtro.Q.value = 0.9;
    const guadagno = contesto.createGain();
    const inizio = contesto.currentTime + ritardo;
    guadagno.gain.setValueAtTime(0, inizio);
    guadagno.gain.linearRampToValueAtTime(volume, inizio + 0.004);
    guadagno.gain.exponentialRampToValueAtTime(0.0001, inizio + durata);
    sorgente.connect(filtro).connect(guadagno).connect(contesto.destination);
    sorgente.start(inizio);
    sorgente.stop(inizio + durata + 0.02);
  }

  private bufferRumore(contesto: AudioContext): AudioBuffer {
    if (!this.rumore) {
      const lunghezza = Math.floor(contesto.sampleRate);
      const buffer = contesto.createBuffer(1, lunghezza, contesto.sampleRate);
      const dati = buffer.getChannelData(0);
      for (let i = 0; i < lunghezza; i++) {
        dati[i] = Math.random() * 2 - 1;
      }
      this.rumore = buffer;
    }
    return this.rumore;
  }

  private pronto(): AudioContext | undefined {
    return this.silenzio ? undefined : this.contesto;
  }
}
