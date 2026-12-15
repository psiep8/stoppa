import { ComponentFixture, TestBed } from '@angular/core/testing';
import { AvvisoCanale, CanaleStanza } from './canale-stanza';
import { Carta, GiocatoreTavolo, ManoTavolo, StatoTavolo } from './gioco';
import { Tavolo } from './tavolo';

/** Il canale senza WebSocket: il test decide quando arriva un avviso. */
class CanaleFinto {
  private lettori = new Set<(avviso: AvvisoCanale) => void>();

  ascolta(lettore: (avviso: AvvisoCanale) => void): () => void {
    this.lettori.add(lettore);
    return () => this.lettori.delete(lettore);
  }

  avvisa(avviso: AvvisoCanale): void {
    this.lettori.forEach((lettore) => lettore(avviso));
  }

  apri(): void {}

  invia(): boolean {
    return false;
  }
}

const SETTE_DENARI: Carta = { seme: 'denari', valore: '7', file: 'denari-07', punti: 21 };

function giocatore(indice: number, nome: string): GiocatoreTavolo {
  return {
    indice,
    nome,
    fiches: 9,
    debito: 0,
    puntata: 0,
    inGioco: true,
    diTurno: false,
    bot: indice > 0,
    numeroCarte: 1,
    carte: indice === 0 ? [SETTE_DENARI] : [],
    fichesInVista: true,
    cambi: 0,
  };
}

function stato(over: Partial<StatoTavolo> = {}, mano: Partial<ManoTavolo> = {}): StatoTavolo {
  const base: StatoTavolo = {
    tuoIndice: 0,
    nomeTuo: 'Peppa',
    giocatori: [giocatore(0, 'Peppa'), giocatore(1, 'Bot 1')],
    mano: {
      numero: 1,
      maniTotali: 4,
      cartaro: 'Peppa',
      piatto: 2,
      puntataMassima: 1,
      chiusa: false,
      senzaPuntate: false,
      vincitori: [],
      carteVincenti: [],
      dichiarante: 'Peppa',
      puntiVincenti: 0,
      inDichiarazione: false,
      dichiarazione: 0,
      esitoDichiarazione: '',
      bluffRimasti: 3,
      puntino: 0,
      puntiPuntino: 0,
      vincitorePuntino: '',
      vociPuntino: [],
      risposte: [],
      finale: false,
      totalePuntate: 0,
      fichesVinte: 0,
      ordineMani: 'PUNTINO_ULTIMO',
    },
    toccaATe: false,
    finita: false,
    eventi: [],
    puntataMinima: 1,
    puntataMassima: 10,
    puoiDichiarare: false,
    puoiRispondere: false,
    puoiContestare: false,
    tuoiPunti: 31,
    classifica: [],
    classificaPunti: [],
    puntoFinale: false,
    ordineMani: 'PUNTINO_ULTIMO',
    sceltaOrdine: false,
    distribuzione: false,
    creatore: false,
    puoiProssimaMano: false,
    stopponePrevisto: false,
    giroPiantato: false,
    stoppone: null,
  };
  return { ...base, ...over, mano: { ...base.mano, ...mano } };
}

/** Lo stato in cui tocca a te aprire la dichiarazione con il tuo punto. */
function inDichiarazione(punti: number): StatoTavolo {
  return stato({ puoiDichiarare: true, tuoiPunti: punti }, { inDichiarazione: true, dichiarazione: 0 });
}

/** Mano chiusa in cui Bot 1 ha dichiarato e non e' buono. */
function chiusaNonSeiBuono(dichiarazione: number): StatoTavolo {
  return stato(
    {},
    {
      chiusa: true,
      piatto: 1,
      vincitori: ['Peppa'],
      esitoDichiarazione: 'non-sei-buono',
      dichiarante: 'Bot 1',
      dichiarazione,
      puntiVincenti: 28,
    },
  );
}

describe('Tavolo', () => {
  let canale: CanaleFinto;

  beforeEach(() => {
    sessionStorage.clear();
    vi.stubGlobal('fetch', vi.fn(() => Promise.reject(new Error('offline'))));
    canale = new CanaleFinto();
    TestBed.configureTestingModule({ providers: [{ provide: CanaleStanza, useValue: canale }] });
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  function apriTavolo(): ComponentFixture<Tavolo> {
    const fixture = TestBed.createComponent(Tavolo);
    fixture.componentRef.setInput('codice', 'ABCD');
    fixture.componentRef.setInput('sessione', 'sessione-1');
    fixture.detectChanges();
    return fixture;
  }

  function invia(fixture: ComponentFixture<Tavolo>, nuovo: StatoTavolo): void {
    canale.avvisa({ tipo: 'stato', stato: nuovo });
    fixture.detectChanges();
  }

  function campo(fixture: ComponentFixture<Tavolo>): HTMLInputElement | null {
    return (fixture.nativeElement as HTMLElement).querySelector<HTMLInputElement>(
      'input.dichiarazione-numero',
    );
  }

  function scrivi(fixture: ComponentFixture<Tavolo>, valore: string): void {
    const input = campo(fixture);
    if (!input) {
      throw new Error('campo della dichiarazione assente');
    }
    input.value = valore;
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
  }

  it('la dichiarazione parte dal punto reale della mano', () => {
    const fixture = apriTavolo();
    invia(fixture, stato({}, { inDichiarazione: false }));
    invia(fixture, inDichiarazione(31));

    expect(campo(fixture)?.value).toBe('31');
  });

  it('non sovrascrive il valore che stai scrivendo', () => {
    const fixture = apriTavolo();
    invia(fixture, stato({}, { inDichiarazione: false }));
    invia(fixture, inDichiarazione(31));
    scrivi(fixture, '25');

    invia(fixture, inDichiarazione(31));

    expect(campo(fixture)?.value).toBe('25');
  });

  it('riparte dal punto reale quando la dichiarazione si riapre', () => {
    const fixture = apriTavolo();
    invia(fixture, stato({}, { inDichiarazione: false }));
    invia(fixture, inDichiarazione(31));
    scrivi(fixture, '25');

    // ho dichiarato 25: la fase si chiude e si riapre dopo un bluff accettato
    invia(fixture, stato({ puoiDichiarare: false }, { inDichiarazione: true, dichiarazione: 25 }));
    invia(fixture, inDichiarazione(31));

    expect(campo(fixture)?.value).toBe('31');
  });

  it('a fine mano mostra il puntino e i "sei buono"', () => {
    const fixture = apriTavolo();
    invia(
      fixture,
      stato(
        {},
        {
          chiusa: true,
          piatto: 1,
          vincitori: ['Peppa'],
          puntino: 2,
          puntiPuntino: 39,
          vincitorePuntino: 'Peppa',
          vociPuntino: [
            { giocatore: 0, punti: 39, buono: false },
            { giocatore: 1, punti: 0, buono: true },
          ],
        },
      ),
    );

    const esito = (fixture.nativeElement as HTMLElement).querySelector('.puntino-esito');
    expect(esito?.textContent).toContain('Puntino');
    expect(esito?.textContent).toContain('si prende tutto il piatto');
    expect(esito?.textContent).toContain('Sei buono');
  });

  it('nella mano con puntino non ripete la dichiarazione normale', () => {
    const fixture = apriTavolo();
    invia(
      fixture,
      stato(
        {},
        {
          chiusa: true,
          piatto: 1,
          vincitori: ['Peppa'],
          esitoDichiarazione: 'non-sei-buono',
          dichiarante: 'Bot 1',
          dichiarazione: 16,
          puntiVincenti: 28,
          puntino: 2,
          puntiPuntino: 39,
          vincitorePuntino: 'Peppa',
          vociPuntino: [
            { giocatore: 0, punti: 39, buono: false },
            { giocatore: 1, punti: 0, buono: true },
          ],
        },
      ),
    );

    const pagina = fixture.nativeElement as HTMLElement;
    expect(pagina.querySelector('.puntino-esito')).toBeTruthy();
    expect(pagina.textContent).not.toContain('Ho detto 16');
    expect(pagina.querySelector('.fumetti')?.textContent).toContain('Ho 39 punti');
  });

  it('a fine mano senza puntino mostra i fumetti della dichiarazione', () => {
    const fixture = apriTavolo();
    invia(fixture, chiusaNonSeiBuono(16));

    const fumetti = (fixture.nativeElement as HTMLElement).querySelector('.fumetti');
    expect(fumetti?.textContent).toContain('Ho detto 16 punti');
    expect(fumetti?.textContent).toContain('Non sei buono');
  });

  it('con un punto la dichiarazione va al singolare', () => {
    const fixture = apriTavolo();
    invia(fixture, chiusaNonSeiBuono(1));

    const fumetti = (fixture.nativeElement as HTMLElement).querySelector('.fumetti');
    expect(fumetti?.textContent).toContain('Ho detto 1 punto.');
    expect(fumetti?.textContent).not.toContain('Ho detto 1 punti');
  });

  it('con una fiche e un bluff usa i singolari', () => {
    const fixture = apriTavolo();
    const giocatori = [{ ...giocatore(0, 'Peppa'), fiches: 1 }, giocatore(1, 'Bot 1')];
    invia(
      fixture,
      stato(
        { giocatori, puoiDichiarare: true },
        { inDichiarazione: true, dichiarazione: 0, bluffRimasti: 1 },
      ),
    );

    const pagina = fixture.nativeElement as HTMLElement;
    expect(pagina.textContent).toContain('1 fiche');
    expect(pagina.textContent).toContain('ancora 1 volta');
    expect(pagina.textContent).not.toContain('1 fiches');
    expect(pagina.textContent).not.toContain('1 volte');
  });

  it('con un punto anche la dichiarazione aperta va al singolare', () => {
    const fixture = apriTavolo();
    invia(
      fixture,
      stato(
        { puoiRispondere: true, puoiContestare: false },
        { inDichiarazione: true, dichiarante: 'Bot 1', dichiarazione: 1 },
      ),
    );

    const sezione = (fixture.nativeElement as HTMLElement).querySelector('.dichiarazione');
    expect(sezione?.textContent).toContain('«Ho 1 punto.»');
    expect(sezione?.textContent).toContain('Hai meno di 1 punto:');
    expect(sezione?.textContent).not.toContain('Ho 1 punti');
    expect(sezione?.textContent).not.toContain('meno di 1 punti');
  });
});
