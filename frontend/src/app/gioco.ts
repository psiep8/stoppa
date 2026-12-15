export type Carta = {
  seme: string;
  valore: string;
  file: string;
  punti: number;
};

export type GiocatoreTavolo = {
  indice: number;
  nome: string;
  fiches: number;
  debito: number;
  puntata: number;
  inGioco: boolean;
  diTurno: boolean;
  bot: boolean;
  numeroCarte: number;
  carte: Carta[];
  /** Falso quando il giocatore tiene le fiches coperte: fiches vale -1. */
  fichesInVista: boolean;
  /** I cambi automatici: -1 per gli altri se il giocatore tiene coperte le fiches. */
  cambi: number;
};

/** Una voce del puntino: i punti detti, o "sei buono" per chi non supera. */
export type VocePuntino = {
  giocatore: number;
  punti: number;
  buono: boolean;
};

export type ManoTavolo = {
  numero: number;
  maniTotali: number;
  cartaro: string;
  piatto: number;
  puntataMassima: number;
  chiusa: boolean;
  senzaPuntate: boolean;
  vincitori: string[];
  carteVincenti: Carta[];
  /** Chi apre le dichiarazioni a fine mano (ultimo rilancio o primo puntatore). */
  dichiarante: string;
  puntiVincenti: number;
  /** Fase di dichiarazione aperta: le carte sono ancora coperte. */
  inDichiarazione: boolean;
  /** Punti dichiarati da chi ha aperto (0 se non ha ancora parlato). */
  dichiarazione: number;
  /** Esito deciso dal server: accettata, buono, buono-di-mano, non-sei-buono. */
  esitoDichiarazione: string;
  /** Bluff ancora concessi a chi apre: a zero si puo' dire solo la verita'. */
  bluffRimasti: number;
  /**
   * Il puntino delle mani a due carte: fiches nel piatto a parte, zero se
   * non c'e'. A mano chiusa arrivano anche il vincitore e le voci automatiche.
   */
  puntino: number;
  puntiPuntino: number;
  vincitorePuntino: string;
  vociPuntino: VocePuntino[];
  /** Le risposte alla dichiarazione: «sei buono» per chi accetta. */
  risposte: VocePuntino[];
  /** La stoppa finale: tutte le carte raccolte, tutto il piatto in palio. */
  finale: boolean;
  /** Totale delle puntate della mano: a mano chiusa va al vincitore. */
  totalePuntate: number;
  /** Totale vinto dal vincitore: puntate piu' fiche del piatto (o tutto il piatto nella finale). */
  fichesVinte: number;
  /** L'ordine delle mani salvato per tutta la partita. */
  ordineMani: string;
};

/** Una riga della classifica di fine partita. */
export type ClassificaTavolo = {
  posizione: number;
  indice: number;
  nome: string;
  punteggio: number;
  fiches: number;
  debito: number;
  cambi: number;
};

/** Un giocatore visto durante lo Stoppone: carte rimaste ed eventuale eliminazione. */
export type GiocatoreStoppone = { indice: number; nome: string; rimaste: number; eliminato: boolean };

/** Quanto paga un giocatore al vincitore dello Stoppone. */
export type VoceStoppone = { indice: number; nome: string; gettoni: number };

/** Lo Stoppone: scala richiesta, carte in mano e pagamenti. */
export type StopponeTavolo = {
  finito: boolean;
  turno: number;
  nomeTurno: string;
  apertura: boolean;
  /** Valore richiesto 1..10; zero quando si apre da una carta qualsiasi. */
  richiesto: number;
  toccaATe: boolean;
  tueCarte: Carta[];
  ultimeGiocate: Carta[];
  giocatori: GiocatoreStoppone[];
  vincitore: string;
  pagamenti: VoceStoppone[];
  /** Una per carta in mano: vero se puoi buttarla adesso. */
  ammesse: boolean[];
};

export type StatoTavolo = {
  tuoIndice: number;
  nomeTuo: string;
  giocatori: GiocatoreTavolo[];
  mano: ManoTavolo;
  toccaATe: boolean;
  finita: boolean;
  eventi: string[];
  puntataMinima: number;
  puntataMassima: number;
  puoiDichiarare: boolean;
  puoiRispondere: boolean;
  /** Solo chi ha davvero il punto dichiarato puo' contestare. */
  puoiContestare: boolean;
  /** Il punto delle tue carte: serve per dire la verita'. */
  tuoiPunti: number;
  /** Classifica ordinata, popolata solo a partita finita. */
  classifica: ClassificaTavolo[];
  /** Vero per chi ha creato la stanza. */
  creatore: boolean;
  /** La mano la manda avanti il cartaro o chi crea la lobby. */
  puoiProssimaMano: boolean;
  /** Lo Stoppone scelto in lobby: parte dopo l'ultima mano. */
  stopponePrevisto: boolean;
  /** Il giro e' piantato: la partita finisce quando la mano in corso si chiude. */
  giroPiantato: boolean;
  /** Lo Stoppone in corso o concluso: null finche' non parte. */
  stoppone: StopponeTavolo | null;
  /** La classifica per punto finale, visibile prima e durante lo Stoppone. */
  classificaPunti: ClassificaTavolo[];
  /** Vero quando devi vedere prima il punto finale: lo Stoppone non e' ancora partito. */
  puntoFinale: boolean;
  /** L'ordine delle mani scelto dal cartaro e salvato per tutta la partita. */
  ordineMani: string;
  /** Vero per il cartaro mentre mischia: puo' ancora scegliere l'ordine delle mani. */
  sceltaOrdine: boolean;
  /** Vero mentre il mazziere sta ancora dando le carte: nessuno puo' muovere. */
  distribuzione: boolean;
};

export type PostoLobby = { indice: number; nome: string; bot: boolean };

export type StanzaLobby = {
  codice: string;
  posti: PostoLobby[];
  postiTotali: number;
  minimoGiocatori: number;
  avviata: boolean;
  chiusa: boolean;
  conPin: boolean;
  creatore: boolean;
  tuoIndice: number;
  /** Lo Stoppone scelto in lobby. */
  stoppone: boolean;
  /** Vero solo con esattamente cinque posti: e' l'unico tavolo valido. */
  stopponeDisponibile: boolean;
};

export type IngressoLobby = { sessione: string; stanza: StanzaLobby };

/** Quello che sceglie la home: nome, codice stanza (vuoto = crea) e PIN. */
export type RichiestaAccesso = { nome: string; codice: string; pin: string };

export type ErroreApi = { errore?: string };

export async function inviaApi<T>(
  url: string,
  metodo: 'GET' | 'POST' | 'DELETE',
  corpo?: unknown,
  sessione?: string,
): Promise<T> {
  const intestazioni: Record<string, string> = {};
  if (corpo !== undefined) {
    intestazioni['Content-Type'] = 'application/json';
  }
  if (sessione) {
    intestazioni['X-Sessione'] = sessione;
  }
  const risposta = await fetch(url, {
    method: metodo,
    headers: Object.keys(intestazioni).length ? intestazioni : undefined,
    body: corpo === undefined ? undefined : JSON.stringify(corpo),
  });
  const dati = (await risposta.json()) as T & ErroreApi;
  if (!risposta.ok) {
    throw new Error(dati.errore ?? `Errore ${risposta.status}`);
  }
  return dati;
}

export function chiamataApi<T>(url: string, corpo?: unknown, sessione?: string): Promise<T> {
  return inviaApi<T>(url, corpo === undefined ? 'GET' : 'POST', corpo, sessione);
}

/** La parola giusta per una quantita': «1 fiche», «2 fiches». */
export function quantita(numero: number, singolare: string, plurale: string): string {
  return numero === 1 ? singolare : plurale;
}

/** «1 punto» al singolare, «2 punti» al plurale. */
export function quantitaPunti(punti: number): string {
  return quantita(punti, 'punto', 'punti');
}

/** «1 fiche» al singolare, «2 fiches» al plurale. */
export function quantitaFiches(fiches: number): string {
  return quantita(fiches, 'fiche', 'fiches');
}

/** «1 volta» al singolare, «2 volte» al plurale. */
export function quantitaVolte(volte: number): string {
  return quantita(volte, 'volta', 'volte');
}

export function etichettaSeme(seme: string): string {
  return seme.charAt(0) + seme.slice(1).toLowerCase();
}

export function etichettaValore(valore: string): string {
  const nomi: Record<string, string> = {
    ASSO: 'Asso',
    DUE: 'Due',
    TRE: 'Tre',
    QUATTRO: 'Quattro',
    CINQUE: 'Cinque',
    SEI: 'Sei',
    SETTE: 'Sette',
    FANTE: 'Fante',
    CAVALLO: 'Cavallo',
    RE: 'Re',
  };
  return nomi[valore] ?? valore;
}
