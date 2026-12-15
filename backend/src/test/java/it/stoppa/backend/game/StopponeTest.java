package it.stoppa.backend.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class StopponeTest {

	private static Giocatore giocatore(String nome, Valore... valori) {
		Giocatore giocatore = new Giocatore(nome);
		List<Carta> carte = new ArrayList<>();
		for (int i = 0; i < valori.length; i++) {
			carte.add(new Carta(Seme.values()[i % Seme.values().length], valori[i]));
		}
		giocatore.raccogli(carte);
		return giocatore;
	}

	private static Giocatore pieno(String nome) {
		return giocatore(nome, Valore.ASSO, Valore.TRE, Valore.QUATTRO, Valore.CINQUE, Valore.SEI, Valore.SETTE,
				Valore.FANTE, Valore.CAVALLO);
	}

	private static Stoppone stoppone(Giocatore primo, Giocatore... altri) {
		List<Giocatore> giocatori = new ArrayList<>();
		giocatori.add(primo);
		giocatori.addAll(List.of(altri));
		return new Stoppone(giocatori, 0);
	}

	@Test
	void chiHaTreDueEliminatoESaltaIlTurno() {
		Stoppone stoppone = stoppone(
				giocatore("A", Valore.DUE, Valore.DUE, Valore.DUE, Valore.ASSO, Valore.TRE, Valore.QUATTRO,
						Valore.CINQUE, Valore.SEI),
				pieno("B"), pieno("C"), pieno("D"), pieno("E"));

		assertTrue(stoppone.eliminati().contains(0));
		assertEquals(1, stoppone.turno());
	}

	@Test
	void buttaUnaCartaAllaVoltaEIlTurnoRestaSuo() {
		Stoppone stoppone = stoppone(
				giocatore("A", Valore.ASSO, Valore.DUE, Valore.TRE, Valore.QUATTRO, Valore.CINQUE, Valore.CINQUE,
						Valore.SETTE, Valore.FANTE),
				pieno("B"), pieno("C"), pieno("D"), pieno("E"));

		stoppone.gioca(0, 0);

		assertEquals(7, stoppone.rimaste(0));
		assertEquals(Valore.DUE.ordine(), stoppone.richiesto());
		assertEquals(0, stoppone.turno());
		assertEquals(1, stoppone.ultimeGiocate().size());
		assertEquals(Valore.ASSO, stoppone.ultimeGiocate().getFirst().valore());
	}

	@Test
	void siButtaLaScalaInOrdineUnaCartaAllaVolta() {
		Stoppone stoppone = stoppone(
				giocatore("A", Valore.ASSO, Valore.DUE, Valore.TRE, Valore.QUATTRO, Valore.CINQUE, Valore.CINQUE,
						Valore.SETTE, Valore.FANTE),
				pieno("B"), pieno("C"), pieno("D"), pieno("E"));

		stoppone.gioca(0, 0);
		stoppone.gioca(0, 0);
		stoppone.gioca(0, 0);
		stoppone.gioca(0, 0);
		stoppone.gioca(0, 0);

		assertEquals(3, stoppone.rimaste(0));
		assertEquals(Valore.SEI.ordine(), stoppone.richiesto());
		assertEquals(0, stoppone.turno());
		assertEquals(5, stoppone.ultimeGiocate().size());
	}

	@Test
	void ilReChiudeERiapreLoStessoGiocatore() {
		Stoppone stoppone = stoppone(
				giocatore("A", Valore.RE, Valore.ASSO, Valore.DUE, Valore.TRE, Valore.QUATTRO, Valore.CINQUE,
						Valore.SEI, Valore.SETTE),
				pieno("B"), pieno("C"), pieno("D"), pieno("E"));

		stoppone.gioca(0, 0);

		assertEquals(7, stoppone.rimaste(0));
		assertTrue(stoppone.apertura());
		assertEquals(0, stoppone.turno());
	}

	@Test
	void dopoUnAssoSiPuoButtareUnAltroAsso() {
		Stoppone stoppone = stoppone(
				giocatore("A", Valore.ASSO, Valore.ASSO, Valore.DUE, Valore.TRE, Valore.QUATTRO,
						Valore.CINQUE, Valore.SEI, Valore.SETTE),
				pieno("B"), pieno("C"), pieno("D"), pieno("E"));

		stoppone.gioca(0, 0);
		assertFalse(stoppone.finito());
		assertEquals(7, stoppone.rimaste(0));
		assertEquals(Valore.DUE.ordine(), stoppone.richiesto());
		assertTrue(stoppone.ammessa(stoppone.carteDi(0).get(0)));

		stoppone.gioca(0, 0);
		assertEquals(6, stoppone.rimaste(0));
		assertEquals(Valore.DUE.ordine(), stoppone.richiesto());
	}

	@Test
	void dopoUnAssoSiPossonoButtareGliAltriAssi() {
		Stoppone stoppone = stoppone(
				giocatore("A", Valore.ASSO, Valore.ASSO, Valore.ASSO, Valore.DUE, Valore.TRE, Valore.QUATTRO,
						Valore.CINQUE, Valore.SEI),
				pieno("B"), pieno("C"), pieno("D"), pieno("E"));

		stoppone.gioca(0, 0);
		stoppone.gioca(0, 0);
		stoppone.gioca(0, 0);
		stoppone.gioca(0, 0);
		stoppone.gioca(0, 0);
		stoppone.gioca(0, 0);
		stoppone.gioca(0, 0);
		stoppone.gioca(0, 0);

		assertTrue(stoppone.finito());
		assertEquals(0, stoppone.vincitore());
	}

	@Test
	void soloLeCarteAmmesseSiPossonoGiocare() {
		Stoppone stoppone = stoppone(
				giocatore("A", Valore.ASSO, Valore.TRE, Valore.QUATTRO, Valore.CINQUE, Valore.SEI, Valore.SETTE,
						Valore.FANTE, Valore.CAVALLO),
				pieno("B"), pieno("C"), pieno("D"), pieno("E"));

		stoppone.gioca(0, 0);
		assertThrows(IllegalArgumentException.class, () -> stoppone.gioca(0, 0));
		assertEquals(7, stoppone.rimaste(0));
		assertEquals(0, stoppone.turno());
	}


	@Test
	void quandoPassanoTuttiSiRiapreLaScala() {
		Stoppone stoppone = stoppone(
				giocatore("A", Valore.ASSO, Valore.DUE, Valore.TRE, Valore.CINQUE, Valore.CINQUE, Valore.SETTE,
						Valore.FANTE, Valore.RE),
				giocatore("B", Valore.ASSO, Valore.TRE, Valore.CINQUE, Valore.SEI, Valore.SETTE, Valore.FANTE,
						Valore.CAVALLO, Valore.RE),
				giocatore("C", Valore.ASSO, Valore.TRE, Valore.CINQUE, Valore.SEI, Valore.SETTE, Valore.FANTE,
						Valore.CAVALLO, Valore.RE),
				giocatore("D", Valore.ASSO, Valore.TRE, Valore.CINQUE, Valore.SEI, Valore.SETTE, Valore.FANTE,
						Valore.CAVALLO, Valore.RE),
				giocatore("E", Valore.ASSO, Valore.TRE, Valore.CINQUE, Valore.SEI, Valore.SETTE, Valore.FANTE,
						Valore.CAVALLO, Valore.RE));

		stoppone.gioca(0, 0);
		assertEquals(Valore.DUE.ordine(), stoppone.richiesto());
		for (int giro = 0; giro < 5; giro++) {
			stoppone.passa(stoppone.turno());
		}

		assertTrue(stoppone.apertura());
		assertEquals(0, stoppone.turno());
		assertFalse(stoppone.finito());
	}

	@Test
	void chiRestaConCinqueCartePagaDueGettoni() {
		assertEquals(2, Stoppone.gettoniDovuti(5));
		assertEquals(4, Stoppone.gettoniDovuti(8));
		assertEquals(0, Stoppone.gettoniDovuti(1));
	}

	@Test
	void ilVincitorePrendeUnGettoneOgniDueCarteRimaste() {
		Stoppone stoppone = stoppone(
				giocatore("A", Valore.ASSO, Valore.DUE, Valore.TRE, Valore.QUATTRO, Valore.CINQUE, Valore.SEI,
						Valore.SETTE, Valore.FANTE),
				pieno("B"), pieno("C"), pieno("D"), pieno("E"));

		for (int i = 0; i < 8; i++) {
			stoppone.gioca(0, 0);
		}

		assertTrue(stoppone.finito());
		assertEquals(0, stoppone.vincitore());
		assertEquals(0, stoppone.rimaste(0));
		assertEquals(16, stoppone.pagamenti().values().stream().mapToInt(Integer::intValue).sum());
		assertEquals(0, stoppone.classifica().getFirst());
	}

}
