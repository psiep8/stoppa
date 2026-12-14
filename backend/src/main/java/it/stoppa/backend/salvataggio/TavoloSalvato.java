package it.stoppa.backend.salvataggio;

import java.util.List;
import java.util.Set;

import it.stoppa.backend.game.Partita;
import it.stoppa.backend.tavolo.PostoTavolo;

/**
 * Un tavolo come sta nel file: i posti, il registro degli eventi, chi mostra le
 * fiches e la partita in corso, con le carte e le puntate di ogni mano.
 */
public record TavoloSalvato(String codice, List<PostoTavolo> posti, List<String> eventi, Set<String> fichesInVista,
		boolean stoppone, Partita.Stato partita) {
}
