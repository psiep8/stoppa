import { Component, input } from '@angular/core';
import { GiocatoreTavolo, ManoTavolo, quantitaPunti as puntiTesto } from './gioco';

/**
 * I fumetti della dichiarazione: durante la dichiarazione si vedono le risposte
 * «Sei buono.» di chi accetta; a fine mano resta l'esito. La POV e il tavolo
 * mostrano gli stessi testi, quindi il blocco sta qui una volta sola. Nella
 * mano col puntino non si mostra: l'esito del puntino prende il posto.
 */
@Component({
  selector: 'app-esito-dichiarazione',
  styles: [':host { display: contents; }'],
  template: `
    @if (mano().puntino === 0) {
      <div class="fumetti">
        @for (voce of mano().risposte; track voce.giocatore; let i = $index) {
          @if (voce.buono) {
            <p class="fumetto risposta" style="--i: {{ i + 1 }}">
              <span class="chi">{{ giocatori()[voce.giocatore].nome }}</span>
              «Sei buono.»
            </p>
          }
        }
        @if (!mano().inDichiarazione) {
        @if (mano().esitoDichiarazione === 'non-sei-buono') {
          <p class="fumetto bluff" style="--i: 0">
            <span class="chi">{{ mano().dichiarante }}</span>
            «Ho detto {{ mano().dichiarazione }} {{ quantitaPunti(mano().dichiarazione) }}.»
          </p>
          <p class="fumetto risposta" style="--i: 1">
            <span class="chi">{{ mano().vincitori[0] }}</span>
            «Non sei buono: ne ho {{ mano().puntiVincenti }}.»
          </p>
        } @else if (mano().esitoDichiarazione === 'buono-di-mano') {
          <p class="fumetto risposta" style="--i: 0">
            <span class="chi">{{ mano().vincitori[0] }}</span>
            «Sono buono io di mano: {{ mano().puntiVincenti }} {{ quantitaPunti(mano().puntiVincenti) }}.»
          </p>
        } @else if (mano().esitoDichiarazione === 'buono') {
          <p class="fumetto risposta" style="--i: 0">
            <span class="chi">{{ mano().vincitori[0] }}</span>
            «Sono buono io: ne ho {{ mano().puntiVincenti }}.»
          </p>
        } @else if (mano().esitoDichiarazione === 'accettata') {
          <p class="fumetto" style="--i: 0">
            <span class="chi">{{ mano().dichiarante }}</span>
            «Nessuno contesta: è mia con {{ mano().dichiarazione }} {{ quantitaPunti(mano().dichiarazione) }}.»
          </p>
        }
        }
      </div>
    }
  `,
})
export class EsitoDichiarazione {
  readonly mano = input.required<ManoTavolo>();

  readonly giocatori = input.required<GiocatoreTavolo[]>();

  protected readonly quantitaPunti = puntiTesto;
}
