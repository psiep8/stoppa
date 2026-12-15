package it.stoppa.backend.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class ManoTest {

	private final Giocatore a = new Giocatore("A");

	private final Giocatore b = new Giocatore("B");

	private final Giocatore c = new Giocatore("C");

	private final Giocatore d = new Giocatore("D");

	private final List<Giocatore> giocatori = List.of(a, b, c, d);

	private Mano mano() {
		return new Mano(1, 0, giocatori, List.of(
				List.of(new Carta(Seme.DENARI, Valore.SETTE), new Carta(Seme.DENARI, Valore.SEI),
						new Carta(Seme.DENARI, Valore.ASSO)),
				List.of(new Carta(Seme.COPPE, Valore.RE), new Carta(Seme.COPPE, Valore.CINQUE)),
				List.of(new Carta(Seme.SPADE, Valore.CINQUE)),
				List.of(new Carta(Seme.BASTONI, Valore.QUATTRO))));
	}

	@Test
	void seTuttiPassanoLaManoNonHaVincitori() {
		Mano mano = mano();
		for (int i = 0; i < 4; i++) {
			mano.passa();
		}

		assertTrue(mano.chiusa());
		assertTrue(mano.senzaPuntate());
		assertEquals(List.of(), mano.vincitori());
		assertEquals(0, mano.totalePuntate());
	}

	@Test
	void nonSiPuoVedereSenzaPuntate() {
		Mano mano = mano();
		assertThrows(IllegalStateException.class, mano::vedo);
	}

	@Test
	void laPuntataStaTraUnoEDieciGettoni() {
		assertThrows(IllegalArgumentException.class, () -> mano().punta(0));
		assertThrows(IllegalArgumentException.class, () -> mano().punta(11));
	}

	@Test
	void chiRestaSoloPrendeLaPuntataSenzaConfronto() {
		Mano mano = new Mano(2, 3, giocatori, List.of(
				List.of(new Carta(Seme.DENARI, Valore.SETTE), new Carta(Seme.DENARI, Valore.SEI),
						new Carta(Seme.DENARI, Valore.ASSO)),
				List.of(new Carta(Seme.COPPE, Valore.RE), new Carta(Seme.COPPE, Valore.CINQUE)),
				List.of(new Carta(Seme.SPADE, Valore.CINQUE)),
				List.of(new Carta(Seme.BASTONI, Valore.QUATTRO))));
		mano.punta(3);
		mano.passa();
		mano.passa();
		mano.passa();

		assertTrue(mano.chiusa());
		assertEquals(List.of(0), mano.vincitori());
		assertEquals(3, mano.totalePuntate());
		assertEquals(7, a.fiches());
	}

	@Test
	void delVincitoreSiMostranoSoloLeCarteCheFannoIlPunto() {
		Mano mano = new Mano(2, 3, giocatori, List.of(
				List.of(new Carta(Seme.DENARI, Valore.SETTE), new Carta(Seme.DENARI, Valore.SEI),
						new Carta(Seme.COPPE, Valore.RE)),
				List.of(new Carta(Seme.COPPE, Valore.CINQUE)),
				List.of(new Carta(Seme.SPADE, Valore.CINQUE)),
				List.of(new Carta(Seme.BASTONI, Valore.QUATTRO))));
		mano.punta(2);
		mano.passa();
		mano.passa();
		mano.passa();

		assertEquals(List.of(new Carta(Seme.DENARI, Valore.SETTE), new Carta(Seme.DENARI, Valore.SEI)),
				mano.carteVincenti());
		assertEquals(39, Punteggio.calcola(mano.carteVincenti()));
	}

	@Test
	void quandoTuttiPareggianoSiApreLaDichiarazione() {
		// Il giro e' B, C, D, A: punta B (25), vedono C, D, A. B dichiara 20, contestato da A (55).
		Mano mano = mano();
		mano.punta(3);
		mano.vedo();
		mano.vedo();
		mano.vedo();

		assertTrue(mano.inDichiarazione());
		assertFalse(mano.chiusa());

		mano.dichiara(mano.dichiarante(), 20);
		mano.contesta(0);

		assertTrue(mano.chiusa());
		assertEquals(12, mano.totalePuntate());
		assertEquals(List.of(0), mano.vincitori());
		assertEquals(3, mano.carteVincenti().size());
		assertEquals(7, a.fiches());
		assertEquals(7, b.fiches());
	}

	@Test
	void nonSiPuoPareggiarePuntando() {
		Mano mano = mano();
		mano.punta(3);

		assertThrows(IllegalArgumentException.class, () -> mano.punta(3));
	}

	@Test
	void aParitaDiPuntoVinceChiHaPuntatoPerPrimo() {
		Mano mano = new Mano(2, 3, giocatori, List.of(
				List.of(new Carta(Seme.DENARI, Valore.SETTE)),
				List.of(new Carta(Seme.COPPE, Valore.SETTE)),
				List.of(new Carta(Seme.SPADE, Valore.QUATTRO)),
				List.of(new Carta(Seme.BASTONI, Valore.TRE))));
		mano.punta(2);
		mano.punta(3);
		mano.vedo();
		mano.vedo();
		mano.vedo();

		assertTrue(mano.inDichiarazione());
		mano.dichiara(mano.dichiarante(), 21);
		mano.contesta(0);

		assertTrue(mano.chiusa());
		assertEquals(List.of(0), mano.vincitori());
		assertEquals("buono-di-mano", mano.esitoDichiarazione());
	}

	@Test
	void chiDiceLaVeritaEAccettatoDaTuttiVince() {
		Mano mano = mano();
		mano.punta(3);
		mano.vedo();
		mano.vedo();
		mano.vedo();

		int dichiarante = mano.dichiarante();
		mano.dichiara(dichiarante, Punteggio.calcola(mano.carteDi(dichiarante)));
		accettanoTutti(mano);

		assertTrue(mano.chiusa());
		assertEquals(List.of(dichiarante), mano.vincitori());
		assertEquals("buono", mano.esitoDichiarazione());
	}

	@Test
	void seTuttiAccettanoUnBluffSiParlaDiNuovo() {
		Mano mano = mano();
		mano.punta(3);
		mano.vedo();
		mano.vedo();
		mano.vedo();

		int dichiarante = mano.dichiarante();
		mano.dichiara(dichiarante, 20);
		accettanoTutti(mano);

		assertFalse(mano.chiusa(), "un bluff accettato non chiude la mano");
		assertTrue(mano.inDichiarazione());
		assertEquals(0, mano.dichiarazione());
		assertTrue(mano.accettato().isEmpty(), "le risposte si azzerano: si risponde di nuovo");
		assertEquals(dichiarante, mano.dichiarante(), "parla sempre chi ha aperto");
		assertEquals(2, mano.bluffRimasti());
	}

	@Test
	void dopoTreBluffAccettatiBisognaDireLaVerita() {
		Mano mano = mano();
		mano.punta(3);
		mano.vedo();
		mano.vedo();
		mano.vedo();

		int dichiarante = mano.dichiarante();
		for (int giro = 1; giro <= Mano.TETTO_BLUFF; giro++) {
			mano.dichiara(dichiarante, 20);
			accettanoTutti(mano);
			assertEquals(Mano.TETTO_BLUFF - giro, mano.bluffRimasti());
		}

		assertTrue(mano.inDichiarazione(), "dopo tre bluff la mano e' ancora aperta");
		assertThrows(IllegalStateException.class, () -> mano.dichiara(dichiarante, 20));

		mano.dichiara(dichiarante, Punteggio.calcola(mano.carteDi(dichiarante)));
		accettanoTutti(mano);

		assertTrue(mano.chiusa());
		assertEquals(List.of(dichiarante), mano.vincitori());
		assertEquals("buono", mano.esitoDichiarazione());
	}

	private static void parlaPuntino(Mano mano) {
		int guardia = 0;
		while (!mano.chiusa() && guardia++ < 12) {
			int giocatore = mano.parlantePuntino();
			int suoi = Punteggio.calcola(mano.carteDi(giocatore));
			if (mano.vociPuntino().isEmpty() || suoi > mano.migliorePuntino()) {
				mano.dichiara(giocatore, suoi);
			} else {
				mano.accetta(giocatore);
			}
		}
	}

	private static void accettanoTutti(Mano mano) {
		for (int giocatore : mano.attivi()) {
			if (giocatore != mano.dichiarante()) {
				mano.accetta(giocatore);
			}
		}
	}

	@Test
	void chiBluffaAlDiSottoDelPuntoAltroVieneSmentito() {
		// Cartaro B (1): il giro e' C, D, A, B. Punta C (vero 14) e dichiara 20 (bluff),
		// contesta B con 21 e vince.
		Mano mano = new Mano(1, 1, giocatori, List.of(
				List.of(new Carta(Seme.DENARI, Valore.DUE)),
				List.of(new Carta(Seme.COPPE, Valore.SETTE)),
				List.of(new Carta(Seme.SPADE, Valore.QUATTRO)),
				List.of(new Carta(Seme.BASTONI, Valore.TRE))));
		mano.punta(3);
		mano.vedo();
		mano.vedo();
		mano.vedo();

		mano.dichiara(mano.dichiarante(), 20);
		mano.contesta(1);

		assertTrue(mano.chiusa());
		assertEquals(List.of(1), mano.vincitori());
		assertEquals("non-sei-buono", mano.esitoDichiarazione());
	}

	@Test
	void chiHaAccettatoNonPuoPiuContestare() {
		Mano mano = mano();
		mano.punta(3);
		mano.vedo();
		mano.vedo();
		mano.vedo();

		// Il giro e' B, C, D, A: dichiara B, C accetta senza contestare.
		mano.dichiara(mano.dichiarante(), 20);
		// C accetta per primo, anche se con 14 punti non potrebbe contestare
		mano.accetta(2);
		IllegalStateException errore = assertThrows(IllegalStateException.class, () -> mano.contesta(2));

		assertTrue(errore.getMessage().contains("accettato"), errore.getMessage());
		assertFalse(mano.chiusa());
	}

	@Test
	void chiHaDichiaratoNonContestaSeStesso() {
		Mano mano = mano();
		mano.punta(3);
		mano.vedo();
		mano.vedo();
		mano.vedo();

		mano.dichiara(mano.dichiarante(), 20);
		int dichiarante = mano.dichiarante();

		assertThrows(IllegalStateException.class, () -> mano.contesta(dichiarante));
		assertFalse(mano.chiusa());
	}

	@Test
	void unaFicheGiaPuntataVaAlSingolare() {
		Mano mano = mano();
		mano.punta(1);
		mano.punta(2);
		mano.vedo();
		mano.vedo();

		IllegalArgumentException errore = assertThrows(IllegalArgumentException.class, () -> mano.punta(1));

		assertTrue(errore.getMessage().contains("1 fiche"), errore.getMessage());
		assertFalse(errore.getMessage().contains("1 fiches"), errore.getMessage());
	}

	@Test
	void ilCartaroParlaPerUltimoComeRicevePerUltimo() {
		Mano mano = new Mano(1, 0, giocatori, List.of(
				List.of(new Carta(Seme.DENARI, Valore.DUE), new Carta(Seme.DENARI, Valore.TRE)),
				List.of(new Carta(Seme.COPPE, Valore.SETTE), new Carta(Seme.SPADE, Valore.DUE)),
				List.of(new Carta(Seme.DENARI, Valore.SEI), new Carta(Seme.DENARI, Valore.CINQUE)),
				List.of(new Carta(Seme.SPADE, Valore.QUATTRO), new Carta(Seme.BASTONI, Valore.RE))));

		assertEquals(1, mano.parlantePuntino(), "il primo a parlare non e' il cartaro");
		parlaPuntino(mano);
		assertEquals(1, mano.vociPuntino().getFirst().giocatore());
		assertEquals(0, mano.vociPuntino().getLast().giocatore(), "il cartaro parla per ultimo");
	}

	@Test
	void nonSiPuoContestareConMenoDelPuntoDichiarato() {
		Mano mano = mano();
		mano.punta(3);
		mano.vedo();
		mano.vedo();
		mano.vedo();

		mano.dichiara(mano.dichiarante(), 20);
		IllegalStateException errore = assertThrows(IllegalStateException.class, () -> mano.contesta(3));

		assertTrue(errore.getMessage().contains("contestare"), errore.getMessage());
		assertFalse(mano.chiusa());
	}

	@Test
	void nonSiPuoDichiarareFuoriDallaDichiarazione() {
		Mano mano = mano();
		mano.punta(2);

		assertThrows(IllegalStateException.class, () -> mano.dichiara(0, 20));
	}

	@Test
			void siPuoPuntareADebitoEIlCambioCopreLaMancanza() {
		Mano mano = mano();
		// Il giro e' B, C, D, A: punta B per primo.
		b.scalaFiches(6);
		assertEquals(4, b.fiches());

		mano.punta(10);
		assertEquals(-6, b.fiches());
		assertEquals(6, b.debito());

		assertTrue(b.cambio());
		assertEquals(4, b.fiches());
		assertFalse(b.cambio());
	}


	@Test
	void ilPuntinoSiPagaNelleManiADueCarte() {
		Mano mano = new Mano(1, 0, giocatori, List.of(
				List.of(new Carta(Seme.DENARI, Valore.SETTE), new Carta(Seme.DENARI, Valore.SEI)),
				List.of(new Carta(Seme.COPPE, Valore.SETTE), new Carta(Seme.SPADE, Valore.DUE)),
				List.of(new Carta(Seme.SPADE, Valore.ASSO), new Carta(Seme.BASTONI, Valore.RE)),
				List.of(new Carta(Seme.COPPE, Valore.TRE), new Carta(Seme.BASTONI, Valore.QUATTRO))));

		assertEquals(4, mano.puntino());
		assertEquals(9, a.fiches());
		assertEquals(9, b.fiches());
		assertEquals(9, c.fiches());
		assertEquals(9, d.fiches());
		assertTrue(mano.inDichiarazione(), "il puntino nasce in dichiarazione, senza puntate");
		assertThrows(IllegalStateException.class, () -> mano.punta(1));
		assertThrows(IllegalStateException.class, mano::passa);

		parlaPuntino(mano);

		assertTrue(mano.chiusa());
		// Giro B, C, D, A (21, 16, 14, 39): vince A, ultimo, con 39.
		assertEquals(0, mano.vincitorePuntino(), "4 giocatori, cartaro A: il giro e' B, C, D, A");
		assertEquals(13, a.fiches(), "9 pagate - 1 puntino + 4 vinte");
	}

	@Test
	void ilPuntinoParlaInOrdineESoloChiSuperaDiceIlPunto() {
		Mano mano = new Mano(1, 0, giocatori, List.of(
				List.of(new Carta(Seme.COPPE, Valore.DUE), new Carta(Seme.DENARI, Valore.TRE)),
				List.of(new Carta(Seme.COPPE, Valore.SETTE), new Carta(Seme.SPADE, Valore.DUE)),
				List.of(new Carta(Seme.DENARI, Valore.SEI), new Carta(Seme.DENARI, Valore.CINQUE)),
				List.of(new Carta(Seme.SPADE, Valore.QUATTRO), new Carta(Seme.BASTONI, Valore.RE))));

		parlaPuntino(mano);

		assertEquals(
				List.of(new VocePuntino(1, 21, false), new VocePuntino(2, 33, false),
						new VocePuntino(3, 0, true), new VocePuntino(0, 0, true)),
				mano.vociPuntino());
		assertEquals(2, mano.vincitorePuntino());
		assertEquals(33, mano.puntiPuntino());
		assertEquals(13, c.fiches());
	}

	@Test
	void nelPuntinoNonSiBluffaESiParlaSoloATurno() {
		Mano mano = new Mano(1, 0, giocatori, List.of(
				List.of(new Carta(Seme.DENARI, Valore.SETTE), new Carta(Seme.DENARI, Valore.SEI)),
				List.of(new Carta(Seme.COPPE, Valore.DUE), new Carta(Seme.SPADE, Valore.TRE)),
				List.of(new Carta(Seme.SPADE, Valore.ASSO), new Carta(Seme.BASTONI, Valore.RE)),
				List.of(new Carta(Seme.COPPE, Valore.TRE), new Carta(Seme.BASTONI, Valore.QUATTRO))));

		assertThrows(IllegalStateException.class, () -> mano.dichiara(0, 55), "niente bluff nel puntino");
		assertThrows(IllegalStateException.class, () -> mano.dichiara(2, 16), "parla solo chi tocca");
		assertThrows(IllegalStateException.class, () -> mano.dichiara(0, 39), "il cartaro parla per ultimo: non dichiara ora");
		assertThrows(IllegalStateException.class, () -> mano.accetta(1), "il primo dice il suo punteggio");

		mano.dichiara(1, 13);
		mano.dichiara(2, 16); // C supera B con il suo vero punteggio
		assertThrows(IllegalStateException.class, () -> mano.dichiara(3, 14), "chi non supera non dichiara: dice sei buono");
		mano.accetta(3);
		assertEquals(0, mano.vociPuntino().getLast().punti());

		parlaPuntino(mano);
		assertEquals(0, mano.vincitorePuntino(), "il cartaro parla per ultimo e dice 39, supera tutti");
	}

	@Test
	void aParitaDiPuntinoVinceChiParlaPrima() {
		Mano mano = new Mano(1, 0, giocatori, List.of(
				List.of(new Carta(Seme.DENARI, Valore.SETTE), new Carta(Seme.COPPE, Valore.DUE)),
				List.of(new Carta(Seme.COPPE, Valore.SETTE), new Carta(Seme.SPADE, Valore.DUE)),
				List.of(new Carta(Seme.SPADE, Valore.CINQUE), new Carta(Seme.BASTONI, Valore.TRE)),
				List.of(new Carta(Seme.BASTONI, Valore.QUATTRO), new Carta(Seme.DENARI, Valore.TRE))));

		parlaPuntino(mano);

		assertEquals(1, mano.vincitorePuntino(), "giro B, C, D, A: B parla prima a 21 punti");
		assertEquals(21, mano.puntiPuntino());
		assertEquals(13, b.fiches());
		assertEquals(9, c.fiches());
		assertTrue(mano.vociPuntino().get(3).buono());
		assertEquals(21, mano.vociPuntino().get(3).punti(), "a parita' la voce segna sei buono di mano");
		// Giro B(21), C(15), D(14), A(21 di mano): il punto resta a B.
		assertEquals(List.of(new Carta(Seme.COPPE, Valore.SETTE)),
				mano.carteVincenti(), "il vincitore mostra le carte che fanno il punto: il DUE vale 0 e non entra nel punto");
	}

	@Test
	void chiAccettaDiceSeiBuonoEDopoUnBluffLeRisposteSiAzzerano() {
		Mano mano = mano();
		mano.punta(3);
		mano.vedo();
		mano.vedo();
		mano.vedo();

		int dichiarante = mano.dichiarante();
		mano.dichiara(dichiarante, 20);
		mano.accetta((dichiarante + 1) % 4);

		assertEquals(1, mano.risposte().size());
		assertEquals((dichiarante + 1) % 4, mano.risposte().getFirst().giocatore());
		assertTrue(mano.risposte().getFirst().buono());

		// accettano anche gli altri due, senza ripetere chi ha gia' detto «sei buono»
		for (int giocatore : mano.attivi()) {
			if (giocatore != dichiarante && giocatore != (dichiarante + 1) % 4) {
				mano.accetta(giocatore);
			}
		}
		assertEquals(0, mano.risposte().size(), "dopo un bluff accettato le risposte si azzerano: si parla di nuovo");
		assertEquals(0, mano.dichiarazione());
	}

	@Test
	void senzaDueCarteATestaNonCEIlPuntino() {
		Mano mano = mano();

		assertEquals(0, mano.puntino());
		for (int i = 0; i < 4; i++) {
			mano.passa();
		}

		assertEquals(-1, mano.vincitorePuntino());
		assertEquals(List.of(), mano.vociPuntino());
	}

}
