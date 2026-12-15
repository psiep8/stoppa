import { Component, ElementRef, OnDestroy, OnInit, computed, inject, input, output, signal } from '@angular/core';
import { CanaleStanza } from './canale-stanza';
import { coloreDi } from './colori';
import { EsitoDichiarazione } from './esito-dichiarazione';
import {
  Carta,
  StatoTavolo,
  chiamataApi,
  etichettaSeme,
  etichettaValore,
  quantitaFiches as fichesTesto,
  quantitaPunti as puntiTesto,
  quantitaVolte as volteTesto,
} from './gioco';
import { PiattoFiches } from './piatto-fiches';
import { PilaFiches } from './pila-fiches';
import { PuntateTavolo } from './puntate-tavolo';
import { PuntinoTavolo } from './puntino-tavolo';
import { Suoni } from './suoni';
import { Vista } from './vista';

/** Una casella dell'ordine delle mani: la sequenza e dove sta il puntino. */
export type PianoMani = { ordine: string; etichetta: string; tagli: number[]; testo: string };

/**
 * Numero pseudo-casuale ma stabile: dalla posizione nella pila viene sempre
 * lo stesso valore. Così le carte sotto non ballano a ogni aggiornamento.
 */
function pseudoCasuale(indice: number, seme: number): number {
  let valore = Math.imul(indice + 1, 2654435761) ^ Math.imul(seme + 1, 40503);
  valore = Math.imul(valore ^ (valore >>> 15), 2246822519);
  valore ^= valore >>> 13;
  return ((valore >>> 0) % 10000) / 10000;
}

@Component({
  selector: 'app-tavolo',
  templateUrl: './tavolo.html',
  styleUrls: ['./tavolo.css', './distribuzione.css'],
  imports: [PilaFiches, PiattoFiches, PuntateTavolo, PuntinoTavolo, EsitoDichiarazione],
})
export class Tavolo implements OnInit, OnDestroy {
  readonly esci = output<void>();

  readonly nome = input<string>('Tu');

  readonly codice = input.required<string>();

  readonly sessione = input.required<string>();

  private readonly vista = inject(Vista);

  private readonly suoni = inject(Suoni);

  private readonly canale = inject(CanaleStanza);

  private readonly elemento = inject(ElementRef<HTMLElement>);

  protected readonly stato = signal<StatoTavolo | null>(null);

  protected readonly errore = signal<string | null>(null);

  protected readonly attesa = signal(false);

  protected readonly puntata = signal(1);

  /** Punti da dichiarare: si scelgono con i bottoni o si scrivono. */
  protected readonly dichiarazione = signal(1);

  protected readonly quantitaPunti = puntiTesto;

  protected readonly quantitaGettoni = fichesTesto;

  protected readonly quantitaVolte = volteTesto;

  /** Scena di apertura: mischia, taglio e distribuzione, prima della prima mano. */
  protected readonly faseApertura = signal<'mischia' | 'taglio' | 'distribuzione' | 'gioco'>('gioco');

  /** Con il giro piantato o a partita finita la scena non riparte. */
  private aperturaGiaFatta = false;

  /** Le tue carte compaiono appena ti sono arrivate tutte le tue. */
  protected readonly carteVisibili = signal(false);

  /** I posti dei giocatori misurati in pagina: la carta atterra dove sta il giocatore. */
  protected readonly sediMisurate = signal<Record<number, { x: number; y: number }>>({});

  /** Le carte in volo si vedono solo dopo la misura dei posti veri. */
  protected readonly sediPronte = signal(false);

  private tempiApertura: ReturnType<typeof setTimeout>[] = [];

  /**
   * Le caselle dell'ordine: il piano con la mano da due per ultima, in mezzo o
   * per prima. Senza una mano da due non c'e' niente da scegliere.
   */
  protected readonly piani = computed<PianoMani[]>(() => {
    const stato = this.stato();
    if (!stato) {
      return [];
    }
    const base = this.tagliBase();
    const due = base.indexOf(2);
    if (due < 0) {
      return [];
    }
    const varianti: { ordine: string; etichetta: string }[] = [
      { ordine: 'PUNTINO_ULTIMO', etichetta: 'Puntino per ultimo' },
      { ordine: 'PUNTINO_IN_MEZZO', etichetta: 'Puntino in mezzo' },
      { ordine: 'PUNTINO_PRIMA', etichetta: 'Puntino prima' },
    ];
    const piani: PianoMani[] = [];
    for (const variante of varianti) {
      const tagli = [...base];
      tagli.splice(due, 1);
      const dove =
        variante.ordine === 'PUNTINO_PRIMA'
          ? 0
          : variante.ordine === 'PUNTINO_IN_MEZZO'
            ? Math.floor(tagli.length / 2)
            : tagli.length;
      tagli.splice(dove, 0, 2);
      if (piani.some((piano) => piano.tagli.join('-') === tagli.join('-'))) {
        continue;
      }
      piani.push({ ...variante, tagli, testo: tagli.join(' + ') });
    }
    return piani;
  });

  /** Il piano in uso adesso, con l'ordine che il cartaro ha scelto. */
  protected readonly pianoTagli = computed<number[]>(() => {
    const stato = this.stato();
    if (!stato) {
      return [];
    }
    return this.piani().find((piano) => piano.ordine === stato.ordineMani)?.tagli ?? this.tagliBase();
  });

  /** Le mani del mazzo, prima di decidere dove mettere quella da due. */
  private tagliBase(): number[] {
    const stato = this.stato();
    if (!stato) {
      return [];
    }
    const tagli: number[] = [];
    let rimaste = Math.floor(40 / stato.giocatori.length);
    while (rimaste > 0) {
      const carte = Math.min(3, rimaste);
      tagli.push(carte);
      rimaste -= carte;
    }
    return tagli;
  }

  /** Il piano come lo legge il tavolo: «3 + 3 + 2». */
  protected readonly pianoMani = computed(() => this.pianoTagli().join(' + '));

  /** Chi riceve le carte, partendo dal cartaro: nome e carte della prima mano. */
  protected readonly postiDistribuzione = computed(() => {
    const stato = this.stato();
    if (!stato) {
      return [];
    }
    const quanti = stato.giocatori.length;
    const carte = this.pianoTagli()[0] ?? Math.min(3, Math.floor(40 / quanti));
    const cartaro = Math.max(0, stato.giocatori.findIndex((giocatore) => giocatore.nome === stato.mano.cartaro));
    // Il giro parte dal giocatore alla sinistra del cartaro: riceve per primo.
    // Il cartaro riceve per ultimo, quando ha dato le carte a tutti.
    return stato.giocatori
      .map((_, giro) => stato.giocatori[(cartaro + 1 + giro) % quanti])
      .map((giocatore) => ({ indice: giocatore.indice, nome: giocatore.nome, carte }));
  });

  /** La sede di un giocatore: il seggiolino misurato, altrimenti l'angolo di ripiego. */
  protected sedeDi(indice: number): { x: number; y: number } {
    return this.sediMisurate()[indice] ?? this.angoloRipiego(indice);
  }

  private angoloRipiego(indice: number): { x: number; y: number } {
    const stato = this.stato();
    const quanti = stato?.giocatori.length ?? 0;
    if (!stato || quanti < 2) {
      return { x: 50, y: 50 };
    }
    const tuo = stato.tuoIndice;
    const posto = (((indice - tuo) % quanti) + quanti) % quanti;
    if (posto === 0) {
      return { x: 50, y: 88 };
    }
    const angolo = -90 + (360 / quanti) * posto;
    const rad = (angolo * Math.PI) / 180;
    const raggioX = this.pov() ? 42 : 38;
    const raggioY = this.pov() ? 36 : 34;
    return {
      x: 50 + raggioX * Math.cos(rad),
      y: 50 + raggioY * Math.sin(rad),
    };
  }

  /** Misura i seggiolini e la zona delle tue carte dal DOM vero. */
  private misuraSedi(): boolean {
    const radice = this.elemento.nativeElement;
    const sedi: Record<number, { x: number; y: number }> = {};
    const posti = Array.from(radice.querySelectorAll('[data-sede]')) as HTMLElement[];
    for (const posto of posti) {
      const indice = Number(posto.dataset['sede']);
      if (!Number.isFinite(indice)) {
        continue;
      }
      const r = posto.getBoundingClientRect();
      if (r.width > 0 && r.height > 0) {
        sedi[indice] = { x: ((r.left + r.width / 2) / window.innerWidth) * 100, y: ((r.top + r.height / 2) / window.innerHeight) * 100 };
      }
    }
    const proprie = radice.querySelector('.carte-mia, .pov-carte');
    const tuo = this.stato()?.tuoIndice;
    if (proprie && tuo !== undefined) {
      const r = proprie.getBoundingClientRect();
      if (r.width > 0 && r.height > 0) {
        sedi[tuo] = { x: ((r.left + r.width / 2) / window.innerWidth) * 100, y: ((r.top + r.height / 2) / window.innerHeight) * 100 };
      }
    }
    if (Object.keys(sedi).length === 0) {
      return false;
    }
    this.sediMisurate.set(sedi);
    this.sediPronte.set(true);
    return true;
  }

  private attendiSedi(quandoPronte?: () => void, passi: number = 0): void {
    if (this.misuraSedi()) {
      quandoPronte?.();
      return;
    }
    if (passi > 30) {
      // Posti non ancora misurabili: si usano gli angoli di ripiego.
      this.sediPronte.set(true);
      quandoPronte?.();
      return;
    }
    window.setTimeout(() => this.attendiSedi(quandoPronte, passi + 1), 50);
  }

  /** La posizione del mazzo in mano al cartaro sul tavolo, in percentuale. */
  protected readonly cartaroPosizione = computed(() => {
    const stato = this.stato();
    if (!stato || !stato.giocatori.length) {
      return { x: 50, y: 12 };
    }
    const cartaro = stato.giocatori.findIndex((giocatore) => giocatore.nome === stato.mano.cartaro);
    const indiceCartaro = cartaro >= 0 ? cartaro : 0;
    const sede = this.sedeDi(indiceCartaro);
    // Il mazzo resta dentro il tavolo e non copre le cose in basso: quando
    // il cartaro sei tu, il suo posto e' in fondo allo schermo, quindi il
    // mazzo si ferma piu' in alto, sopra le tue carte e i comandi.
    return {
      x: Math.min(94, Math.max(6, sede.x)),
      y: Math.min(64, Math.max(10, sede.y)),
    };
  });

  /** Una carta lanciata per posto, una per giro, un giro alla volta. Dorso sempre visibile. */
  protected readonly voliDistribuzione = computed(() => {
    const stato = this.stato();
    if (!stato) {
      return [];
    }
    const da = this.cartaroPosizione();
    const posti = this.postiDistribuzione();
    const voli: {
      chiave: string;
      indice: number;
      daX: number;
      daY: number;
      aX: number;
      aY: number;
      rotazione: number;
      ritardo: number;
    }[] = [];
    const cadenza = 450;
    let ordineCarta = 0;
    // Le carte vanno una alla volta, giocatore per giocatore: a ognuno le sue
    // tre (o due) di seguito, poi si passa al prossimo. Il cartaro stesso e'
    // per primo nella lista? No: e' l'ultimo: distribuisce a tutti e poi a se'.
    for (let p = 0; p < posti.length; p++) {
      const posto = posti[p];
      const sede = this.sedeDi(posto.indice);
      for (let giro = 0; giro < posto.carte; giro++) {
        const scarto = (giro - 1) * 1.1;
        voli.push({
          chiave: `${posto.indice}-${giro}`,
          indice: posto.indice,
          daX: da.x,
          daY: da.y,
          aX: sede.x + scarto,
          aY: sede.y + scarto * 0.6,
          rotazione: (pseudoCasuale(posto.indice * 3 + giro, 7) * 2 - 1) * 14,
          ritardo: ordineCarta * cadenza,
        });
        ordineCarta++;
      }
    }
    return this.sediPronte() ? voli : [];
  });

  protected readonly stoppone = computed(() => this.stato()?.stoppone ?? null);

  /** Reveal del vincitore dello Stoppone: si vede per 5 s prima del resoconto. */
  protected readonly revealStoppone = signal(false);

  private tempiReveal: ReturnType<typeof setTimeout>[] = [];

  private revealGiaFatto = false;

  /** Il vincitore dello Stoppone, a reveal: nome e pagamenti. */
  protected readonly vincitoreStoppone = computed(() => {
    const s = this.stato();
    if (!s?.stoppone?.finito) return null;
    const nome = s.stoppone.vincitore || s.classifica[0]?.nome || null;
    if (!nome) return null;
    return { nome, pagamenti: s.stoppone.pagamenti };
  });

  /** La vista POV: il tavolo davanti e le carte in mano, anche da PC. */
  protected readonly pov = this.vista.pov;

  /** POV immersiva: tavolo in 3D sfocato e carte in primo piano. */
  protected readonly immersiva = this.vista.immersiva;

  /** Carte alzate (tavolo sfocato) o abbassate (tavolo chiaro e comandi). */
  protected readonly alzate = this.vista.alzate;

  private partenzaTocco?: number;

  private precedente: StatoTavolo | null = null;

  private trascinamento?: { elemento: HTMLElement; x: number; sinistra: number };

  private stacca?: () => void;

  protected readonly io = computed(() => {
    const stato = this.stato();
    return stato ? stato.giocatori[stato.tuoIndice] : null;
  });

  /**
   * Le tue carte si vedono appena sono arrivate tutte le tue.
   * Prima vedi solo i dorsi che ti arrivano. Se sei tu il cartaro, le tue
   * arrivano per ultime: le vedi solo alla fine.
   */
  protected readonly carteTuaMano = computed(() => {
    const fase = this.faseApertura();
    if (fase === 'gioco' || (fase === 'distribuzione' && this.carteVisibili())) {
      return this.io()?.carte ?? [];
    }
    return [];
  });

  protected readonly avversari = computed(() => {
    const stato = this.stato();
    return stato ? stato.giocatori.filter((giocatore) => giocatore.indice !== stato.tuoIndice) : [];
  });

  protected readonly costoVedo = computed(() => {
    const stato = this.stato();
    const io = this.io();
    return stato && io ? Math.max(0, stato.mano.puntataMassima - io.puntata) : 0;
  });

  protected readonly turnoNome = computed(
    () => this.stato()?.giocatori.find((giocatore) => giocatore.diTurno)?.nome ?? '',
  );

  /**
   * L'ultima mano: quella del mazzo (dopo c'e' la stoppa finale) o quella piantata.
   * Con lo Stoppone acceso il pulsante lo fa partire dopo il punto finale.
   */
  protected readonly ultimaMano = computed(() => {
    const stato = this.stato();
    const mano = stato?.mano;
    return !!mano && mano.finale;
  });

  /** Il titolo grande in alto: la stoppa finale si vede subito. */
  protected readonly titoloMano = computed(() => {
    const stato = this.stato();
    const mano = stato?.mano;
    if (!stato || !mano) {
      return '';
    }
    if (mano.finale) {
      return 'Stoppa finale';
    }
    if (mano.maniTotali === 0) {
      return 'Si mischia';
    }
    return `Mano ${mano.numero} di ${mano.maniTotali}`;
  });

  /** Il pannello con le proprie fiches: si apre quando serve, sempre aggiornato. */
  protected readonly info = signal(false);

  protected alternaInfo(): void {
    this.info.update((aperto) => !aperto);
  }

  /** Quante mani si sono giocate: con il giro piantato non sono quelle del mazzo. */
  protected readonly maniGiocate = computed(() => {
    const stato = this.stato();
    if (!stato) {
      return '';
    }
    const quante = stato.giroPiantato ? stato.mano.numero : stato.mano.maniTotali;
    return quante === 1 ? '1 mano' : `${quante} mani`;
  });

  /**
   * Piantare il giro: chiunque puo' chiederlo, ma la partita non finisce
   * subito. Si chiude la mano in corso, con tutti i suoi turni, e poi si smette.
   */
  protected async piantaGiro(): Promise<void> {
    await this.azione('/pianta-giro', {});
  }

  /** Sulla stoppa finale il pulsante chiude la partita o fa partire lo Stoppone. */
  protected readonly etichettaProssimaMano = computed(() =>
    this.ultimaMano()
      ? this.stato()?.stopponePrevisto
        ? 'Lo Stoppone'
        : 'Fine partita'
      : 'Prossima mano',
  );

  /** Il posto di chi ha vinto la mano: le fiches puntate volano lì. */
  protected readonly vincitoreIndice = computed(() => {
    const stato = this.stato();
    if (!stato || !stato.mano.chiusa || !stato.mano.vincitori.length) {
      return -1;
    }
    const nome = stato.mano.vincitori[0];
    return stato.giocatori.find((giocatore) => giocatore.nome === nome)?.indice ?? -1;
  });

  ngOnInit(): void {
    this.vista.inGioco.set(true);
    this.stacca = this.canale.ascolta((avviso) => {
      this.attesa.set(false);
      if (avviso.tipo === 'stato') {
        this.applica(avviso.stato);
      } else {
        this.errore.set(avviso.messaggio);
      }
    });
    this.canale.apri(this.codice(), this.sessione());
    void this.carica();
  }

  ngOnDestroy(): void {
    this.vista.inGioco.set(false);
    this.tempiApertura.forEach((tempo) => clearTimeout(tempo));
    this.tempiReveal.forEach((tempo) => clearTimeout(tempo));
    this.stacca?.();
  }

  /**
   * Il cartaro sceglie l'ordine mentre mischia: il server mescola e
   * distribuisce una volta sola, e la scena va avanti con taglio e carte.
   */
  protected async scegliOrdine(piano: PianoMani): Promise<void> {
    await this.azione('/ordine', { ordineMani: piano.ordine });
    if (!this.errore()) {
      this.proseguiApertura();
    }
  }

  protected descrizione(carta: Carta): string {
    return `${etichettaValore(carta.valore)} di ${etichettaSeme(carta.seme)}`;
  }

  protected immagine(file: string): string {
    return `/assets/carte/${file}.svg`;
  }

  protected dorsi(quante: number): number[] {
    return Array.from({ length: quante }, (_, indice) => indice);
  }

  protected rotazione(indice: number): string {
    const carte = this.io()?.carte ?? [];
    const centro = (carte.length - 1) / 2;
    return `rotate(${(indice - centro) * 3.5}deg)`;
  }

  /**
   * Pila dello Stoppone, come a Uno: rotazioni e scarti sempre diversi,
   * ma fissi per posizione, così la stessa carta non si muove a ogni rinfresco.
   */
  protected rotazionePila(indice: number): string {
    return `${(pseudoCasuale(indice, 1) * 2 - 1) * 14}deg`;
  }

  protected spostamentoPila(indice: number): string {
    return `${(pseudoCasuale(indice, 2) * 2 - 1) * 14}px`;
  }

  protected spostamentoPilaVerticale(indice: number): string {
    return `${(pseudoCasuale(indice, 3) * 2 - 1) * 10}px`;
  }

  protected colore(indice: number): string {
    return coloreDi(indice);
  }

  /** Una fiche in più, con il rumore della ficha che si posa. */
  protected piu(): void {
    const stato = this.stato();
    if (!stato || this.puntata() >= stato.puntataMassima) {
      return;
    }
    this.puntata.set(this.puntata() + 1);
    this.suoni.fiche();
  }

  protected meno(): void {
    const stato = this.stato();
    if (!stato || this.puntata() <= stato.puntataMinima) {
      return;
    }
    this.puntata.set(this.puntata() - 1);
    this.suoni.fiche();
  }

  protected async carica(): Promise<void> {
    await this.azione('');
  }

  protected async passa(): Promise<void> {
    if (!this.inviaMossa({ tipo: 'passa' })) {
      await this.azione('/passa', {});
    }
  }

  protected async vedo(): Promise<void> {
    if (!this.inviaMossa({ tipo: 'vedo' })) {
      await this.azione('/vedo', {});
    }
  }

  protected async punta(): Promise<void> {
    if (!this.inviaMossa({ tipo: 'punta', gettoni: this.puntata() })) {
      await this.azione('/punta', { gettoni: this.puntata() });
    }
  }

  protected piuDichiarazione(): void {
    this.dichiarazione.update((punti) => Math.min(55, punti + 1));
  }

  protected menoDichiarazione(): void {
    this.dichiarazione.update((punti) => Math.max(1, punti - 1));
  }

  protected scriviDichiarazione(evento: Event): void {
    const valore = Number((evento.target as HTMLInputElement).value);
    this.dichiarazione.set(Number.isFinite(valore) ? Math.min(55, Math.max(1, Math.round(valore))) : 1);
  }

  protected async dichiara(): Promise<void> {
    if (!this.inviaMossa({ tipo: 'dichiara', gettoni: this.dichiarazione() })) {
      await this.azione('/dichiara', { punti: this.dichiarazione() });
    }
  }

  protected async contesta(): Promise<void> {
    if (!this.inviaMossa({ tipo: 'contesta' })) {
      await this.azione('/contesta', {});
    }
  }

  protected async accetta(): Promise<void> {
    if (!this.inviaMossa({ tipo: 'accetta' })) {
      await this.azione('/accetta', {});
    }
  }

  /** Scelta personale: far vedere le proprie fiches, o tornare a coprirle. */
  protected async mostraFiches(): Promise<void> {
    const mostra = !(this.io()?.fichesInVista ?? false);
    this.suoni.fiche();
    if (!this.inviaMossa({ tipo: 'mostra-fiches', mostra })) {
      await this.azione('/mostra-fiches', { mostra });
    }
  }

  /** In POV immersiva: giù per abbassare le carte e vedere il tavolo. */
  protected iniziaGesto(evento: PointerEvent): void {
    if (!this.immersiva()) {
      return;
    }
    this.partenzaTocco = evento.clientY;
  }

  /** Su per rialzare le carte; la soglia evita di scambiare un tocco per uno swipe. */
  protected finisciGesto(evento: PointerEvent): void {
    if (!this.immersiva() || this.partenzaTocco === undefined) {
      return;
    }
    const scarto = evento.clientY - this.partenzaTocco;
    this.partenzaTocco = undefined;
    if (scarto > 30) {
      this.vista.alzate.set(false);
    } else if (scarto < -30) {
      this.vista.alzate.set(true);
    }
  }

  /** Alternativa al gesto, per chi non puo' trascinare (o da tastiera). */
  protected alternaAlzate(): void {
    this.vista.alzate.update((alzate) => !alzate);
  }

  /** Una carta alla volta: clicchi la carta ammessa e cade sul tavolo. */
  protected async giocaCartaStoppone(indice: number): Promise<void> {
    if (!this.inviaMossa({ tipo: 'stoppone-gioca', indice })) {
      await this.azione('/stoppone/gioca', { indice });
    }
  }

  protected async passaStoppone(): Promise<void> {
    if (!this.inviaMossa({ tipo: 'stoppone-passa' })) {
      await this.azione('/stoppone/passa', {});
    }
  }

  protected carteRimanenti(quante: number): string {
    return quante === 1 ? '1 carta' : `${quante} carte`;
  }

  /** Le carte rimaste a fine Stoppone, per la tabella finale. */
  protected carteFinali(indice: number): number {
    return this.stato()?.stoppone?.giocatori.find((g) => g.indice === indice)?.rimaste ?? 0;
  }

  /** Il nome del valore richiesto, o l'invito ad aprire. */
  protected richiestoStoppone(): string {
    const stoppone = this.stoppone();
    if (!stoppone) {
      return '';
    }
    if (stoppone.apertura) {
      return stoppone.toccaATe ? 'Apri tu la scaletta' : 'Scaletta aperta';
    }
    const nomi = ['Asso', 'Due', 'Tre', 'Quattro', 'Cinque', 'Sei', 'Sette', 'Fante', 'Cavallo', 'Re'];
    return `Serve ${nomi[stoppone.richiesto - 1] ?? ''}`;
  }

  protected async prossimaMano(): Promise<void> {
    if (!this.inviaMossa({ tipo: 'prossima-mano' })) {
      await this.azione('/prossima-mano', {});
    }
  }

  protected async nuovaPartita(): Promise<void> {
    if (!this.inviaMossa({ tipo: 'nuova-partita' })) {
      await this.azione('/nuova', {});
    }
  }

  protected iniziaTrascinamento(evento: PointerEvent): void {
    const elemento = evento.currentTarget as HTMLElement;
    this.trascinamento = { elemento, x: evento.clientX, sinistra: elemento.scrollLeft };
    elemento.setPointerCapture(evento.pointerId);
  }

  protected muoviTrascinamento(evento: PointerEvent): void {
    if (!this.trascinamento) {
      return;
    }
    const delta = evento.clientX - this.trascinamento.x;
    this.trascinamento.elemento.scrollLeft = this.trascinamento.sinistra - delta;
  }

  protected fineTrascinamento(evento: PointerEvent): void {
    if (!this.trascinamento) {
      return;
    }
    const elemento = this.trascinamento.elemento;
    this.trascinamento = undefined;
    if (elemento.hasPointerCapture(evento.pointerId)) {
      elemento.releasePointerCapture(evento.pointerId);
    }
  }

  /** Manda la mossa sul canale; false se non e' aperto (si usa la REST). */
  private inviaMossa(messaggio: object): boolean {
    if (!this.canale.invia(messaggio)) {
      return false;
    }
    this.errore.set(null);
    this.attesa.set(true);
    return true;
  }

  private async azione(percorso: string, corpo?: unknown): Promise<void> {
    this.attesa.set(true);
    this.errore.set(null);
    try {
      const stato = await chiamataApi<StatoTavolo>(
        `/api/tavolo/${this.codice()}${percorso}`,
        corpo,
        this.sessione(),
      );
      this.applica(stato);
    } catch (eccezione) {
      this.errore.set(eccezione instanceof Error ? eccezione.message : 'Errore di rete');
    } finally {
      this.attesa.set(false);
    }
  }

  /** Il documento di fine partita: HTML da esportare, con le fiches di ognuno. */
  protected scaricaVerbale(): void {
    const codice = this.codice();
    this.attesa.set(true);
    fetch(`/api/tavolo/${codice}/verbale`, { headers: { 'X-Sessione': this.sessione() } })
      .then((risposta) => {
        if (!risposta.ok) {
          throw new Error('verbale non disponibile');
        }
        return risposta.blob();
      })
      .then((documento) => {
        const url = URL.createObjectURL(documento);
        const link = document.createElement('a');
        link.href = url;
        link.download = `stoppa-${codice}.html`;
        link.click();
        URL.revokeObjectURL(url);
      })
      .catch(() => this.errore.set('Non riesco a preparare il verbale'))
      .finally(() => this.attesa.set(false));
  }

  /** Reveal del vincitore: per 5 s il pannello grande (a partita gia' finita), poi il resoconto. Reset alla nuova partita. */
  private gestisciRevealStoppone(nuovo: StatoTavolo): void {
    const finito = !!nuovo.stoppone?.finito;
    if (!nuovo.stoppone) {
      this.revealGiaFatto = false;
      this.revealStoppone.set(false);
      this.tempiReveal.forEach((tempo) => clearTimeout(tempo));
      this.tempiReveal = [];
    } else if (finito) {
      this.revealStoppone.set(true);
      if (!this.revealGiaFatto) {
        this.revealGiaFatto = true;
        this.tempiReveal.forEach((tempo) => clearTimeout(tempo));
        this.tempiReveal.push(setTimeout(() => this.revealStoppone.set(false), 5000));
      }
    }
  }

  private applica(nuovo: StatoTavolo): void {
    this.riproduciSuoni(this.precedente, nuovo);
    const scena = this.faseApertura();
    if (scena === 'gioco' || scena === 'taglio') {
      // Sedi vecchie: alla prossima misura si ricalcolano. A scena finita
      // (o durante il taglio) si puo' azzerare; durante il lancio no,
      // altrimenti gli aggiornamenti del cartaro bot svuotano i voli.
      this.sediMisurate.set({});
      this.sediPronte.set(false);
    }
    this.gestisciRevealStoppone(nuovo);
    this.aperturaMano(nuovo);
    this.aggiornaAlzate(nuovo);
    const prima = this.precedente;
    this.precedente = nuovo;
    this.stato.set(nuovo);
    if (this.puntata() < nuovo.puntataMinima || this.puntata() > nuovo.puntataMassima) {
      this.puntata.set(nuovo.puntataMinima);
    }
    // Si parte dal punto reale appena tocca a te; un valore gia' in scrittura
    // non si tocca se lo stato arriva di nuovo.
    if (nuovo.puoiDichiarare && !prima?.puoiDichiarare) {
      this.dichiarazione.set(nuovo.tuoiPunti);
    }
  }

  /**
   * Il respiro di apertura: a partita nuova si vede mischia, taglio e
   * distribuzione con i suoni, poi si gioca. Suoni e tempi dalla scena.
   */
  private aperturaMano(nuovo: StatoTavolo): void {
    if (nuovo.finita || nuovo.stoppone) {
      return;
    }
    const prima = this.precedente;
    // Una partita nuova riparte dalla mischia, anche dopo un'altra partita.
    if (prima?.finita) {
      this.aperturaGiaFatta = false;
    }
    // La distribuzione e' appena arrivata dopo la scelta del cartaro: la
    // scena in mischia va avanti con il taglio e le carte date.
    if (
      prima &&
      prima.mano.maniTotali === 0 &&
      nuovo.mano.maniTotali > 0 &&
      this.faseApertura() === 'mischia'
    ) {
      this.proseguiApertura();
      return;
    }
    if (this.aperturaGiaFatta) {
      return;
    }
    if (
      prima &&
      prima.mano.numero === nuovo.mano.numero &&
      !prima.mano.chiusa &&
      prima.mano.maniTotali > 0
    ) {
      return;
    }
    this.aperturaGiaFatta = true;
    this.carteVisibili.set(false);
    this.tempiApertura.forEach((tempo) => clearTimeout(tempo));
    this.tempiApertura = [];
    this.faseApertura.set('mischia');
    this.suoni.mischia();
    if (nuovo.mano.maniTotali === 0) {
      // Mazzo non ancora dato: la scena resta in mischia finche' il cartaro
      // non sceglie. Nessun conto alla rovescia: se non sceglie, si aspetta.
    } else {
      this.tempiApertura.push(setTimeout(() => this.proseguiApertura(), 1600));
    }
  }

  /** Dopo la scelta (o dopo la mischia): il taglio, le carte date, poi il gioco. */
  private proseguiApertura(): void {
    if (this.faseApertura() !== 'mischia') {
      return;
    }
    this.tempiApertura.forEach((tempo) => clearTimeout(tempo));
    this.tempiApertura = [];
    this.faseApertura.set('taglio');
    this.suoni.taglio();
    this.tempiApertura.push(
      setTimeout(() => {
        this.attendiSedi(() => {
          this.faseApertura.set('distribuzione');
          this.suoni.carteDistribuite();
          this.avviaDistribuzioneSuoni();
          this.verificaFineDistribuzione();
          this.programmaVisibilitaCarteMie();
        });
      }, 900),
    );
  }

  /** Un fruscio per ogni carta, allo stesso ritmo dei lanci. */
  private avviaDistribuzioneSuoni(): void {
    const voli = this.voliDistribuzione();
    for (const volo of voli) {
      this.tempiApertura.push(setTimeout(() => this.suoni.swoosh(), volo.ritardo));
    }
  }

  /**
   * Mostra le tue carte quando l'ultima carta per te e' atterrata.
   * Il volo dura 550 ms (10 ms con movimento ridotto, come nel CSS).
   */
  private programmaVisibilitaCarteMie(): void {
    const tuo = this.stato()?.tuoIndice;
    const voli = this.voliDistribuzione().filter((volo) => volo.indice === tuo);
    if (!voli.length) {
      this.carteVisibili.set(true);
      return;
    }
    const durata = window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 10 : 550;
    const arrivo = Math.max(...voli.map((volo) => volo.ritardo)) + durata;
    this.tempiApertura.push(setTimeout(() => this.carteVisibili.set(true), arrivo));
  }

  /** La scena si chiude quando l'ultima carta e' atterrata, piu' un respiro. */
  private verificaFineDistribuzione(): void {
    const voli = this.voliDistribuzione();
    const ultimo = voli.length ? Math.max(...voli.map((volo) => volo.ritardo)) : 0;
    const fine = ultimo + 650;
    this.tempiApertura.push(setTimeout(() => this.faseApertura.set('gioco'), fine));
  }

  /**
   * In POV immersiva le carte si abbassano da sole quando c'e' da leggere
   * (dichiarazione o mano chiusa) e si rialzano all'inizio della mano dopo.
   */
  private aggiornaAlzate(nuovo: StatoTavolo): void {
    const prima = this.precedente;
    if (!this.immersiva() || !prima) {
      return;
    }
    const daLeggere = nuovo.mano.chiusa || nuovo.mano.inDichiarazione;
    const eraDaLeggere = prima.mano.chiusa || prima.mano.inDichiarazione;
    if (daLeggere && !eraDaLeggere) {
      this.vista.alzate.set(false);
    } else if (nuovo.mano.numero !== prima.mano.numero) {
      this.vista.alzate.set(true);
    }
  }

  private riproduciSuoni(prima: StatoTavolo | null, dopo: StatoTavolo): void {
    if (!prima) {
      this.suoni.carteDistribuite();
      return;
    }
    if (dopo.mano.numero !== prima.mano.numero) {
      this.suoni.carteDistribuite();
    }
    if (dopo.mano.chiusa && !prima.mano.chiusa) {
      this.suoni.swishCarte();
      this.suoni.raccogliFiches();
    }
    if (dopo.mano.piatto < prima.mano.piatto) {
      this.suoni.piatto();
    }
    if (dopo.finita && !prima.finita) {
      this.suoni.vittoria();
    }
    for (const evento of dopo.eventi.filter((testo) => !prima.eventi.includes(testo))) {
      if (/passa/i.test(evento)) {
        this.suoni.passata();
      } else if (/punta|rilancia|vede/i.test(evento)) {
        this.suoni.gettaFiches();
      }
    }
  }
}

