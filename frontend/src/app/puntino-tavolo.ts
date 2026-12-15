import { Component, input } from '@angular/core';
import { GiocatoreTavolo, ManoTavolo, VocePuntino, quantitaPunti as puntiTesto } from './gioco';

/**
 * Il puntino: piatto a parte, dichiarazioni vere in ordine (senza bluff), «sei
 * buono» per chi non supera e «sei buono di mano» a parità. A mano chiusa anche
 * il vincitore e le carte che fanno il punto.
 */
@Component({
  selector: 'app-puntino',
  template: `
    @if (mano().puntino > 0 && !mano().chiusa) {
      <div class="puntino-corpo">
        <p [class]="(compatta() ? 'pov-occhiello' : 'occhiello') + ' puntino-parla'">
          Puntino · dichiarazioni vere · {{ mano().puntino }} fiches in un piatto a parte
        </p>
        <div class="fumetti puntino-fumetti">
          @for (voce of voci(); track voce.giocatore; let i = $index) {
            <p class="fumetto" [class.risposta]="voce.buono" [style.--i]="i">
              <span class="chi">{{ giocatori()[voce.giocatore].nome }}</span>{{ testoVoce(voce) }}
            </p>
          }
        </div>
      </div>
    }
    @if (mano().puntino > 0 && mano().vincitorePuntino) {
      <div class="puntino-esito">
        <p [class]="compatta() ? 'pov-occhiello' : 'occhiello'">Puntino · piatto a parte · {{ mano().puntino }} fiches</p>
        <p [class]="compatta() ? 'pov-esito' : 'testo'">
          Vince {{ mano().vincitorePuntino }}: si prende tutto il piatto con {{ mano().puntiPuntino }} {{ quantitaPunti(mano().puntiPuntino) }}
        </p>
        <div class="fumetti">
          @for (voce of mano().vociPuntino; track voce.giocatore; let i = $index) {
            <p class="fumetto" [class.risposta]="voce.buono" [style.--i]="i">
              <span class="chi">{{ giocatori()[voce.giocatore].nome }}</span>{{ testoVoce(voce) }}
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

  protected voci(): VocePuntino[] {
    return this.mano().vociPuntino;
  }

  protected testoVoce(voce: VocePuntino): string {
    if (!voce.buono) {
      return `«Ho ${voce.punti} ${puntiTesto(voce.punti)}.»`;
    }
    // Voce buono con punti uguali al migliore: «sei buono di mano».
    return voce.punti > 0 ? '«Sei buono di mano.»' : '«Sei buono.»';
  }
}
