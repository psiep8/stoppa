package it.stoppa.backend.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class PartitaTest {

	private static final List<String> QUATTRO = List.of("A", "B", "C", "D");

	/** Quattro giocatori da dieci gettoni: quattro finiscono subito nel piatto. */
	private static final int GETTONI_IN_TAVOLO = 40;

	private static Partita partita() {
		return new Partita(QUATTRO, new Random(11));
	}

	private static int gettoniInGioco(Partita partita) {
		return partita.piatto() + partita.giocatori().stream().mapToInt(Giocatore::fiches).sum();
	}

	@Test
	void aInizioPartitaOgnunoPagaUnGettoneNelPiatto() {
		Partita partita = partita();

		assertEquals(4, partita.piatto());
		assertEquals(4, partita.maniTotali());
		assertEquals(1, partita.numeroMano());
		assertEquals(0, partita.cartaro());
		partita.giocatori().forEach(giocatore -> assertEquals(9, giocatore.fiches()));
		assertEquals(GETTONI_IN_TAVOLO, gettoniInGioco(partita));
	}

	@Test
	void servonoDaQuattroAOttogiocatori() {
		assertThrows(IllegalArgumentException.class, () -> new Partita(List.of("A", "B", "C"), new Random(1)));
		assertThrows(IllegalArgumentException.class,
				() -> new Partita(List.of("A", "B", "C", "D", "E", "F", "G", "H", "I"), new Random(1)));
	}

	private static Partita cinque() {
		return new Partita(List.of("A", "B", "C", "D", "E"), new Random(7));
	}

	/** Cinque giocatori con il mazzo ancora da dare: la scelta viene prima. */
	private static Partita cinqueSenzaCarte() {
		return new Partita(List.of("A", "B", "C", "D", "E"), new Random(7), false,
				OrdineMani.PUNTINO_ULTIMO, false);
	}

	@Test
	void ilCartaroSceglieIlPuntinoInMezzoPrimaDiGiocare() {
		Partita partita = cinqueSenzaCarte();
		assertTrue(partita.senzaOrdineScelto(), "prima della scelta le carte non ci sono");
		assertEquals(0, partita.maniTotali());
		assertTrue(partita.mano() == null);
		assertTrue(partita.giocatori().stream().allMatch(giocatore -> giocatore.fiches() == 9),
				"il puntino non si paga prima della scelta");

		partita.scegliOrdine(OrdineMani.PUNTINO_IN_MEZZO);

		assertFalse(partita.senzaOrdineScelto());
		assertEquals(OrdineMani.PUNTINO_IN_MEZZO, partita.ordineDelleMani());
		assertTrue(partita.ordineScelto());
		assertEquals(3, partita.mano().carteDi(0).size(), "la prima mano e' da tre");
		assertEquals(List.of(3, 2, 3), Mazziere.tagli(8, partita.ordineDelleMani()));
	}

	@Test
	void conIlPuntinoPrimaLaPrimaManoEPiccolaEIlPuntinoSiPaga() {
		Partita partita = cinqueSenzaCarte();

		partita.scegliOrdine(OrdineMani.PUNTINO_PRIMA);

		assertEquals(2, partita.mano().carteDi(0).size());
		assertEquals(5, partita.mano().puntino());
		partita.giocatori().forEach(giocatore -> assertEquals(8, giocatore.fiches()));
		assertEquals(5, partita.piatto(), "il piatto del tavolo non cambia");
	}

	@Test
	void lOrdineNonSiCambiaDopoLaPrimaMossa() {
		Partita partita = cinque();
		partita.punta(1);

		assertThrows(IllegalStateException.class, () -> partita.scegliOrdine(OrdineMani.PUNTINO_PRIMA));
	}

	@Test
	void lOrdineSiSceglieUnaVoltaSola() {
		Partita partita = cinqueSenzaCarte();
		partita.scegliOrdine(OrdineMani.PUNTINO_PRIMA);

		assertThrows(IllegalStateException.class, () -> partita.scegliOrdine(OrdineMani.PUNTINO_IN_MEZZO));
		assertEquals(OrdineMani.PUNTINO_PRIMA, partita.ordineDelleMani());
	}

	@Test
	void lOrdineSceltoRestaDopoIlSalvataggio() {
		Partita partita = cinqueSenzaCarte();
		partita.scegliOrdine(OrdineMani.PUNTINO_PRIMA);

		Partita ripresa = Partita.da(partita.salva());

		assertEquals(OrdineMani.PUNTINO_PRIMA, ripresa.ordineDelleMani());
		assertTrue(ripresa.ordineScelto());
		assertEquals(partita.mano().carteDi(0), ripresa.mano().carteDi(0));
	}

	@Test
	void unaManoSenzaPuntatePagaUnGettoneAlCartaro() {
		Partita partita = partita();
		for (int i = 0; i < 4; i++) {
			partita.passa();
		}

		assertTrue(partita.mano().chiusa());
		assertEquals(3, partita.piatto());
		assertEquals(10, partita.giocatori().get(partita.cartaro()).fiches());
		assertEquals(GETTONI_IN_TAVOLO, gettoniInGioco(partita));
	}

	@Test
	void chiVincePrendeLePuntateEUnGettoneDalPiatto() {
		Partita partita = partita();
		partita.punta(2);
		partita.vedo();
		partita.vedo();
		partita.vedo();

		assertTrue(partita.mano().inDichiarazione());
		partita.dichiara(partita.mano().dichiarante(), 1);
		partita.contesta((partita.mano().dichiarante() + 1) % 4);

		assertTrue(partita.mano().chiusa());
		int vincitore = partita.mano().vincitori().getFirst();
		assertEquals(16, partita.giocatori().get(vincitore).fiches());
		assertEquals(3, partita.piatto());
		assertEquals(GETTONI_IN_TAVOLO, gettoniInGioco(partita));
	}

	@Test
	void laManoSeguenteMantieneLoStessoPrimoGiocatore() {
		Partita partita = partita();
		for (int i = 0; i < 4; i++) {
			partita.passa();
		}

		partita.prossimaMano();

		assertEquals(2, partita.numeroMano());
		assertEquals(0, partita.cartaro());
		// Stesso giro: il cartaro resta 0 e parla per ultimo, tocca a 1.
		assertEquals(1, partita.mano().giocatoreDiTurno());
	}

	@Test
	void dopoLeManiNormaliC_eLaStoppaFinaleConLeCarteRaccolte() {
		Partita partita = partita();
		for (int mano = 0; mano < partita.maniTotali(); mano++) {
			for (int i = 0; i < 4; i++) {
				partita.passa();
			}
			partita.prossimaMano();
		}

		assertTrue(partita.mano().finale());
		assertEquals(partita.maniTotali() + 1, partita.mano().numero());
		assertTrue(partita.stoppaFinalePartita());
		assertFalse(partita.finita());
		for (int i = 0; i < 4; i++) {
			assertEquals(10, partita.mano().carteDi(i).size());
		}

		for (int i = 0; i < 4; i++) {
			partita.passa();
		}
		assertTrue(partita.mano().chiusa());
		assertEquals(0, partita.piatto());
		partita.prossimaMano();
		assertTrue(partita.finita());
	}

	@Test
	void laStoppaFinaleAssegnaPuntateEPiattoAlVincitore() {
		Partita partita = partita();
		for (int mano = 0; mano < partita.maniTotali(); mano++) {
			for (int i = 0; i < 4; i++) {
				partita.passa();
			}
			partita.prossimaMano();
		}

		int piattoPrima = partita.piatto();
		partita.punta(2);
		partita.vedo();
		partita.vedo();
		partita.vedo();
		java.util.List<Integer> prima = partita.giocatori().stream().map(Giocatore::fiches).toList();
		partita.dichiara(partita.mano().dichiarante(), 1);
		partita.contesta((partita.mano().dichiarante() + 1) % 4);
		int vincitore = partita.mano().vincitori().getFirst();
		assertEquals(0, partita.piatto());
		assertEquals(prima.get(vincitore) + 8 + piattoPrima, partita.giocatori().get(vincitore).fiches());
	}

	@Test
	void aFinePartitaIlPiattoAvanzaAlPuntoPiuAlto() {
		Partita partita = partita();
		for (int mano = 0; mano < partita.maniTotali(); mano++) {
			for (int i = 0; i < 4; i++) {
				partita.passa();
			}
			partita.prossimaMano();
		}

		assertTrue(partita.mano().finale());
		for (int i = 0; i < 4; i++) {
			partita.passa();
		}
		assertTrue(partita.mano().chiusa());
		partita.prossimaMano();

		assertTrue(partita.finita());
		assertEquals(0, partita.piatto());
		assertEquals(GETTONI_IN_TAVOLO, gettoniInGioco(partita));
	}

	@Test
	void conIlGiroPiantatoLaPartitaFinisceDopoLaManoInCorso() {
		Partita partita = partita();
		partita.piantaGiro();

		assertTrue(partita.giroPiantato());
		assertEquals(1, partita.numeroMano());

		for (int i = 0; i < 4; i++) {
			partita.passa();
		}

		assertTrue(partita.mano().chiusa());
		assertTrue(partita.finita());
		assertEquals(1, partita.numeroMano());
		assertEquals(0, partita.piatto());
		assertEquals(GETTONI_IN_TAVOLO, gettoniInGioco(partita));
	}

	@Test
	void ilGiroPiantatoNonChiudeLaManoAPezzi() {
		Partita partita = partita();
		partita.passa();
		partita.piantaGiro();

		assertFalse(partita.finita());
		assertFalse(partita.mano().chiusa());

		for (int i = 0; i < 3; i++) {
			partita.passa();
		}

		assertTrue(partita.mano().chiusa());
		assertTrue(partita.finita());
	}

	@Test
	void piantareUnaManoGiaChiusaChiudeLaPartita() {
		Partita partita = partita();
		for (int i = 0; i < 4; i++) {
			partita.passa();
		}

		assertTrue(partita.mano().chiusa());
		assertFalse(partita.finita());

		partita.piantaGiro();
		partita.prossimaMano();

		assertTrue(partita.finita());
		assertEquals(1, partita.numeroMano());
	}

	@Test
	void conLoStopponeIlGiroNonSiPuoPiantare() {
		Partita partita = new Partita(List.of("A", "B", "C", "D", "E"), new Random(7), true);

		assertThrows(IllegalStateException.class, partita::piantaGiro);
		assertFalse(partita.giroPiantato());
	}

	@Test
	void ilRiepilogoRaccontaIlTavolo() {
		Partita partita = partita();
		partita.punta(3);

		RiepilogoPartita riepilogo = partita.riepilogo();

		assertEquals(4, riepilogo.giocatori().size());
		// Il giro e' B, C, D, A: chi punta per primo e' B (giocatori().get(1)).
		assertEquals(partita.giocatori().get(1).nome(), riepilogo.giocatori().get(1).nome());
		assertEquals(3, riepilogo.giocatori().get(1).puntata());
		assertEquals(6, riepilogo.giocatori().get(1).fiches());
		assertEquals(partita.giocatori().get(partita.cartaro()).nome(), riepilogo.cartaro());
	}

}
