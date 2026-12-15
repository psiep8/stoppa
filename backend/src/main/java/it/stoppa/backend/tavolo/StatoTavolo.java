package it.stoppa.backend.tavolo;

import java.util.List;

public record StatoTavolo(int tuoIndice, String nomeTuo, List<GiocatoreTavolo> giocatori, ManoTavolo mano,
		boolean toccaATe, boolean finita, List<String> eventi, int puntataMinima, int puntataMassima,
		boolean puoiDichiarare, boolean puoiRispondere, boolean puoiContestare, int tuoiPunti,
		List<ClassificaTavolo> classifica, boolean creatore, boolean puoiProssimaMano,
		boolean stopponePrevisto, StopponeTavolo stoppone, boolean giroPiantato,
		List<ClassificaTavolo> classificaPunti, boolean puntoFinale, String ordineMani,
		boolean sceltaOrdine, boolean distribuzione) {

	/** Compatta: ordine mancante = puntino per ultimo. */
	public StatoTavolo {
		ordineMani = ordineMani == null ? "PUNTINO_ULTIMO" : ordineMani;
	}
}
