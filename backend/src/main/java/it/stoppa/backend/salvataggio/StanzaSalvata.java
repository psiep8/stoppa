package it.stoppa.backend.salvataggio;

import java.util.List;

/**
 * Una stanza della lobby come sta nel file: i posti, se la partita e' partita,
 * se e' chiusa agli esterni, lo Stoppone scelto e il PIN (che resta nel file,
 * non esce mai verso i client).
 */
public record StanzaSalvata(String codice, List<PostoSalvato> posti, boolean avviata, boolean chiusa,
		boolean stoppone, String pin) {
}
