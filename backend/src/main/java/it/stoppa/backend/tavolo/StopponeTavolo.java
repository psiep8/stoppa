package it.stoppa.backend.tavolo;

import java.util.List;

/**
 * Lo Stoppone come lo vede il browser: carte in mano a chi guarda, scala
 * richiesta, turno e pagamenti. {@code richiesto} e' zero quando si apre.
 */
public record StopponeTavolo(boolean finito, int turno, String nomeTurno, boolean apertura, int richiesto,
		boolean toccaATe, List<CartaTavolo> tueCarte, List<CartaTavolo> ultimeGiocate,
		List<GiocatoreStoppone> giocatori, String vincitore, List<VoceStoppone> pagamenti,
		List<Boolean> ammesse) {

	/** Vecchi salvataggi e chiamanti senza lista: nessuna carta ammessa marcata. */
	public StopponeTavolo {
		if (ammesse == null) {
			ammesse = List.of();
		}
		if (ammesse.isEmpty() && tueCarte != null && !tueCarte.isEmpty()) {
			ammesse = tueCarte.stream().map(carta -> Boolean.FALSE).toList();
		}
	}

	public record GiocatoreStoppone(int indice, String nome, int rimaste, boolean eliminato) {
	}

	public record VoceStoppone(int indice, String nome, int gettoni) {
	}

}
