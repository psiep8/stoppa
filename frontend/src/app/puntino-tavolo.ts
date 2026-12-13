import { Component, input } from '@angular/core';
import { GiocatoreTavolo, ManoTavolo, quantitaPunti as puntiTesto } from './gioco';

/**
 * Il risultato del puntino: piatto a parte, vincitore e annunci automatici.
 * La stessa vista serve al tavolo e alla POV; cambia solo il testo del titolo.
 */
@Component({
  selector: 'app-puntino',
  template: `
    @if (mano().puntino > 0 && mano().vincitorePuntino) {
      <div class="puntino-esito">
        <p [class]="compatta() ? 'pov-occhiello' : 'occhiello'">Puntino · {{ mano().puntino }} gettoni</p>
        <p [class]="compatta() ? 'pov-esito' : 'testo'">
          Vince {{ mano().vincitorePuntino }} con {{ mano().puntiPuntino }} {{ quantitaPunti(mano().puntiPuntino) }}
        </p>
        <div class="fumetti">
          @for (voce of mano().vociPuntino; track voce.giocatore; let i = $index) {
            <p class="fumetto" [class.risposta]="voce.buono" [style.--i]="i">
              <span class="chi">{{ giocatori()[voce.giocatore].nome }}</span>
              @if (voce.buono) {
                «Sei buono.»
              } @else {
                «Ho {{ voce.punti }} {{ quantitaPunti(voce.punti) }}.»
              }
            </p>
          }
        </div>
      </div>
    }
  `,
})
export class PuntinoTavolo {
  readonly mano = input.required<ManoTavolo>();

  readonly giocatori = input.required<GiocatoreTavolo[]>();

  /** Vero nella POV: testi più piccoli. */
  readonly compatta = input(false);

  protected readonly quantitaPunti = puntiTesto;
}
