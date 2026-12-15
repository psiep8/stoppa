package it.stoppa.backend.tavolo;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import it.stoppa.backend.game.OrdineMani;
import it.stoppa.backend.game.Partita;
import it.stoppa.backend.salvataggio.TavoloSalvato;

/**
 * Una partita per stanza: le carte in gioco, i posti e gli eventi da mostrare.
 * Ogni tavolo ha il suo mazzo e i suoi dadi, cosi' le stanze non si mescolano.
 */
final class PartitaTavolo {

	static final int MAX_EVENTI = 30;

	final String codice;

	final List<PostoTavolo> posti;

	final Deque<String> eventi = new ArrayDeque<>();

	final Random random = new Random();

	/** Chi ha scelto di far vedere le proprie fiches: gli altri le vedono coperte. */
	final Set<String> fichesInVista = new HashSet<>();

	/** Lo Stoppone scelto in lobby, valido per tutte le partite della stanza. */
	final boolean stoppone;

	Partita partita;

	PartitaTavolo(String codice, List<PostoTavolo> posti) {
		this(codice, posti, false);
	}

	PartitaTavolo(String codice, List<PostoTavolo> posti, boolean stoppone) {
		this.codice = codice;
		this.posti = List.copyOf(posti);
		this.stoppone = stoppone;
		Set<String> sessioni = new HashSet<>();
		for (PostoTavolo posto : posti) {
			if (posto.sessioneId() != null && !sessioni.add(posto.sessioneId())) {
				throw new IllegalArgumentException("la sessione " + posto.sessioneId() + " occupa due posti");
			}
		}
		this.partita = nuovaPartita();
	}

	/** Riprende il tavolo da un salvataggio: stesse carte, stesse puntate, stessi eventi. */
	PartitaTavolo(TavoloSalvato salvato) {
		this.codice = salvato.codice();
		this.posti = List.copyOf(salvato.posti());
		this.stoppone = salvato.stoppone();
		this.eventi.addAll(salvato.eventi());
		this.fichesInVista.addAll(salvato.fichesInVista());
		this.partita = Partita.da(salvato.partita());
	}

	/** I dati del tavolo, per il salvataggio su file. */
	TavoloSalvato salva() {
		return new TavoloSalvato(codice, posti, List.copyOf(eventi), Set.copyOf(fichesInVista), stoppone,
				partita.salva());
	}

	/**
	 * Una partita nuova nasce senza carte: il mazzo si mescola e si distribuisce
	 * una volta sola, quando il cartaro sceglie l'ordine delle mani.
	 */
	Partita nuovaPartita() {
		return new Partita(posti.stream().map(PostoTavolo::nome).toList(), random, stoppone,
				OrdineMani.PUNTINO_ULTIMO, false);
	}

	/** Il posto che appartiene a questa sessione, o un errore: nessun indice dal client. */
	int indiceDi(String sessioneId) {
		for (int i = 0; i < posti.size(); i++) {
			if (posti.get(i).di(sessioneId)) {
				return i;
			}
		}
		throw new IllegalStateException("la tua sessione non ha un posto a questo tavolo");
	}

}
