import { Component, computed, input } from '@angular/core';

/**
 * Le fiches come oggetti: una pila di dischi con il conto accanto.
 * Il numero non sta mai sopra la ficha, si legge a fianco come su un tavolo.
 */
@Component({
  selector: 'app-pila',
  template: `
    <span
      class="pila"
      [class.piccola]="piccola()"
      [class.coperte]="coperte()"
      [attr.aria-label]="coperte() ? 'fiches coperte' : quantita() + ' fiches'"
      [attr.title]="coperte() ? 'fiches coperte' : null"
    >
      <span class="dischi">
        @for (disco of dischi(); track disco.indice) {
          <span
            [class]="'disco ficha ' + (coperte() ? 'nero' : colore()) + (disco.testo ? ' pacchetto' : '')"
            [attr.title]="disco.testo ? disco.testo + ' fiches in un disco' : null"
          >
            @if (disco.testo) {
              <span class="pacchetto-testo">{{ disco.testo }}</span>
            }
          </span>
        }
      </span>
      @if (!coperte()) {
        <span class="conto">{{ quantita() }}</span>
      }
    </span>
  `,
  styles: [
    `
      .pila {
        display: inline-flex;
        align-items: center;
        gap: 0.3rem;
        vertical-align: middle;
      }

      .dischi {
        display: inline-flex;
        align-items: center;
      }

      .dischi .disco:first-child {
        margin-left: 0;
      }

      .pacchetto-testo {
        font-size: 0.52rem;
        font-weight: 800;
        line-height: 1;
        letter-spacing: -0.02em;
      }

      .piccola .pacchetto-testo {
        font-size: 0.44rem;
      }

      .pila .disco {
        width: 22px;
        height: 22px;
        margin-left: -11px;
      }

      .piccola .disco {
        width: 17px;
        height: 17px;
        margin-left: -9px;
      }

      .conto {
        font-variant-numeric: tabular-nums;
        font-weight: 600;
        font-size: 0.84rem;
        line-height: 1;
      }

      .piccola .conto {
        font-size: 0.72rem;
      }

      /* da PC le fiches si vedono da lontano, come su un tavolo vero */
      @media (min-width: 900px) {
        .pila .disco {
          width: 38px;
          height: 38px;
          margin-left: -19px;
        }

        .dischi .disco:first-child {
          margin-left: 0;
        }

        .piccola .disco {
          width: 30px;
          height: 30px;
          margin-left: -15px;
        }

        .conto {
          font-size: 0.98rem;
        }

        .piccola .conto {
          font-size: 0.84rem;
        }
      }
    `,
  ],
})
export class PilaFiches {
  readonly quantita = input.required<number>();

  readonly colore = input('oro');

  readonly piccola = input(false);

  /** Fiches coperte: chi non le mostra tiene la pila scoperta ma senza conto. */
  readonly coperte = input(false);

  /**
   * Una riga sola, senza pile alte: ogni 10 fiches stanno in un disco solo,
   * scritto «10×». Il resto sta in dischi normali, uno per fiche.
   * Esempio: 13 mostrate = un disco «10×» + 3 dischi = 13, e il numero
   * accanto dice 13. Da coperte: 3 dischi neri fissi, nessun numero.
   */
  protected readonly dischi = computed(() => {
    if (this.coperte()) {
      return [0, 1, 2].map((indice) => ({ indice, testo: '' }));
    }
    const totale = Math.max(0, this.quantita());
    const pacchetti = Math.floor(totale / 10);
    const resto = totale % 10;
    const dischi: { indice: number; testo: string }[] = [];
    for (let i = 0; i < pacchetti; i++) {
      dischi.push({ indice: dischi.length, testo: '10×' });
    }
    for (let i = 0; i < resto; i++) {
      dischi.push({ indice: dischi.length, testo: '' });
    }
    return dischi;
  });
}
