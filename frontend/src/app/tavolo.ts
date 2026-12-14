import { Component, OnDestroy, OnInit, computed, inject, input, output, signal } from '@angular/core';
import { CanaleStanza } from './canale-stanza';
import { coloreDi } from './colori';
import { EsitoDichiarazione } from './esito-dichiarazione';
import {
  Carta,
  StatoTavolo,
  chiamataApi,
  etichettaSeme,
  etichettaValore,
  quantitaGettoni as gettoniTesto,
  quantitaPunti as puntiTesto,
  quantitaVolte as volteTesto,
} from './gioco';
import { PiattoFiches } from './piatto-fiches';
import { PilaFiches } from './pila-fiches';
import { PuntateTavolo } from './puntate-tavolo';
import { PuntinoTavolo } from './puntino-tavolo';
import { Suoni } from './suoni';
import { Vista } from './vista';

@Component({
  selector: 'app-tavolo',
  templateUrl: './tavolo.html',
  styleUrl: './tavolo.css',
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

  protected readonly stato = signal<StatoTavolo | null>(null);

  protected readonly errore = signal<string | null>(null);

  protected readonly attesa = signal(false);

  protected readonly puntata = signal(1);

  /** Punti da dichiarare: si scelgono con i bottoni o si scrivono. */
  protected readonly dichiarazione = signal(1);

  protected readonly quantitaPunti = puntiTesto;

  protected readonly quantitaGettoni = gettoniTesto;

  protected readonly quantitaVolte = volteTesto;

  protected readonly stoppone = computed(() => this.stato()?.stoppone ?? null);

  /** Indice della prima carta scelta per la scala dello Stoppone. */
  protected readonly cartaScelta = signal<number | null>(null);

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
   * L'ultima mano: quella del mazzo o quella piantata. Il pulsante chiude la
   * partita invece di aprirne un'altra.
   */
  protected readonly ultimaMano = computed(() => {
    const stato = this.stato();
    const mano = stato?.mano;
    return !!mano && (mano.numero >= mano.maniTotali || !!stato?.giroPiantato);
  });

  /** Il pannello con i propri gettoni: si apre quando serve, sempre aggiornato. */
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

  /** Sull'ultima mano con lo Stoppone acceso il pulsante lo fa partire. */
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
    this.stacca?.();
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

  protected colore(indice: number): string {
    return coloreDi(indice);
  }

  /** Un gettone in più, con il rumore della ficha che si posa. */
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

  protected scegliCartaStoppone(indice: number): void {
    this.cartaScelta.update((prima) => (prima === indice ? null : indice));
  }

  protected async giocaStoppone(): Promise<void> {
    const indice = this.cartaScelta();
    if (indice === null) {
      return;
    }
    this.cartaScelta.set(null);
    if (!this.inviaMossa({ tipo: 'stoppone-gioca', indice })) {
      await this.azione('/stoppone/gioca', { indice });
    }
  }

  protected async passaStoppone(): Promise<void> {
    this.cartaScelta.set(null);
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

  /** Il documento di fine partita: HTML da esportare, con i gettoni di ognuno. */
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

  private applica(nuovo: StatoTavolo): void {
    this.riproduciSuoni(this.precedente, nuovo);
    this.aggiornaAlzate(nuovo);
    const prima = this.precedente;
    this.precedente = nuovo;
    this.stato.set(nuovo);
    if (nuovo.stoppone?.turno !== prima?.stoppone?.turno) {
      this.cartaScelta.set(null);
    }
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
        this.suoni.fiche();
      }
    }
  }
}

