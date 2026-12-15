package it.stoppa.backend.tavolo;

import java.util.List;

import it.stoppa.backend.game.VocePuntino;

public record ManoTavolo(int numero, int maniTotali, String cartaro, int piatto, int puntataMassima, boolean chiusa,
		boolean senzaPuntate, List<String> vincitori, List<CartaTavolo> carteVincenti, String dichiarante,
		int puntiVincenti, boolean inDichiarazione, int dichiarazione, String esitoDichiarazione, int bluffRimasti,
		int puntino, int puntiPuntino, String vincitorePuntino, List<VocePuntino> vociPuntino, List<VocePuntino> risposte,
		boolean finale, int totalePuntate, int fichesVinte, String ordineMani) {

	/** Compatta: importi mancanti a zero, ordine di sempre. */
	public ManoTavolo {
		ordineMani = ordineMani == null ? "PUNTINO_ULTIMO" : ordineMani;
	}
}
