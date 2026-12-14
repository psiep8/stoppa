package it.stoppa.backend.salvataggio;

import java.util.List;

import it.stoppa.backend.lobby.Sessione;

/**
 * Tutto quello che il server tiene in memoria, in un colpo: le sessioni (cosi'
 * chi ricarica la pagina resta lo stesso giocatore), le stanze della lobby e i
 * tavoli con la partita in corso.
 *
 * Al caricamento l'ordine conta: prima le sessioni, poi le stanze, poi i tavoli.
 */
public record StatoSalvato(List<Sessione> sessioni, List<StanzaSalvata> stanze, List<TavoloSalvato> tavoli) {

	public StatoSalvato {
		sessioni = sessioni == null ? List.of() : List.copyOf(sessioni);
		stanze = stanze == null ? List.of() : List.copyOf(stanze);
		tavoli = tavoli == null ? List.of() : List.copyOf(tavoli);
	}

}
