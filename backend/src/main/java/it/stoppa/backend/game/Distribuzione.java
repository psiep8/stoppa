package it.stoppa.backend.game;

import java.util.List;

	/**
	 * L'intera distribuzione di una partita: le mani in ordine e le carte scartate
	 * perche' il mazzo non si divideva per il numero di giocatori.
	 *
	 * Mani nulle vogliono dire mazzo non ancora distribuito: la scelta
	 * dell'ordine sta ancora davanti al cartaro.
	 */
	public record Distribuzione(List<ManoDistribuita> mani, List<Carta> scartate) {

		public Distribuzione {
			mani = mani == null ? List.of() : List.copyOf(mani);
			scartate = scartate == null ? List.of() : List.copyOf(scartate);
		}

	public ManoDistribuita mano(int indice) {
		return mani.get(indice);
	}

	public int numeroMani() {
		return mani.size();
	}

}
