import { Component, input } from '@angular/core';
import { ManoTavolo } from './gioco';

/**
 * I fumetti della dichiarazione a fine mano: la POV e il tavolo mostrano gli
 * stessi testi, quindi il blocco sta qui una volta sola. Nella mano col
 * puntino non si mostra: l'esito del puntino prende il posto.
 */
@Component({
  selector: 'app-esito-dichiarazione',
  styles: [':host { display: contents; }'],
  template: `
    @if (mano().puntino === 0) {
      <div class="fumetti">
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
            «Sono buono io di mano: {{ mano().puntiVincenti }} punti.»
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
      </div>
    }
  `,
})
export class EsitoDichiarazione {
  readonly mano = input.required<ManoTavolo>();

  /** «1 punto» al singolare, «2 punti» al plurale. */
  protected quantitaPunti(punti: number): string {
    return punti === 1 ? 'punto' : 'punti';
  }
}
