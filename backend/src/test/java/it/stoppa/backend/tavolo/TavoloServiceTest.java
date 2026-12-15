package it.stoppa.backend.tavolo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import it.stoppa.backend.game.Carta;
import it.stoppa.backend.game.Punteggio;
import it.stoppa.backend.game.Seme;
import it.stoppa.backend.game.Valore;
import it.stoppa.backend.lobby.SessioniService;

class TavoloServiceTest {

	private static final String CODICE = "TEST";

	private final SessioniService sessioni = new SessioniService();

	private final List<StatoTavoloCambiato> annunci = new ArrayList<>();

	private final TavoloService tavolo = new TavoloService(sessioni,
			evento -> annunci.add((StatoTavoloCambiato) evento), 45);

	private String sessione(String nome, boolean creatore) {
		return sessioni.crea(nome, CODICE, creatore).id();
	}

	/** I posti degli umani passati, completati con i bot fino a quattro giocatori. */
	private List<PostoTavolo> conBot(String... umani) {
		List<PostoTavolo> posti = new ArrayList<>();
		for (int i = 0; i < umani.length; i++) {
			posti.add(new PostoTavolo(umani[i], i == 0 ? "Tu" : "Giocatore " + i));
		}
		for (int i = 0; i < 4 - umani.length; i++) {
			posti.add(new PostoTavolo(null, "Bot " + (i + 1)));
		}
		return posti;
	}

	@Test
	void ilTavoloParteConQuattroGiocatoriEMostraSoloLeTueCarte() {
		String creatore = sessione("Tu", true);
		tavolo.crea(CODICE, conBot(creatore));

		StatoTavolo stato = tavolo.stato(CODICE, creatore);

		assertEquals(4, stato.giocatori().size());
		assertEquals("Tu", stato.nomeTuo());
		GiocatoreTavolo io = stato.giocatori().get(stato.tuoIndice());
		assertFalse(io.carte().isEmpty());
		assertTrue(io.carte().size() <= 3);
		stato.giocatori().stream().filter(GiocatoreTavolo::bot).forEach(bot -> assertTrue(bot.carte().isEmpty(),
				"le carte di " + bot.nome() + " non devono uscire dal server"));
		assertEquals(4, stato.mano().piatto());
		// Il cartaro e' l'ultimo del giro: i bot hanno gia' mosso quando si guarda,
		// quindi le loro fiches possono essere meno di nove, ma non di piu'.
		assertEquals(9, io.fiches(), "il cartaro parla per ultimo e non ha ancora mosso");
		assertTrue(stato.giocatori().stream().allMatch(giocatore -> giocatore.fiches() <= 9));
	}

	@Test
	void ilCartaroSceglieLOrdineDelleManiAlTavolo() {
		String creatore = sessione("Tu", true);
		List<PostoTavolo> posti = List.of(new PostoTavolo(creatore, "Tu"), new PostoTavolo(null, "Bot 1"),
				new PostoTavolo(null, "Bot 2"), new PostoTavolo(null, "Bot 3"), new PostoTavolo(null, "Bot 4"));
		tavolo.crea(CODICE, posti);

		StatoTavolo prima = tavolo.stato(CODICE, creatore);
		assertTrue(prima.sceltaOrdine(), "il cartaro sceglie l'ordine mentre mischia");
		assertTrue(prima.giocatori().get(0).carte().isEmpty(), "prima della scelta nessuna carta e' stata data");
		assertEquals(0, prima.mano().maniTotali());
		assertEquals(9, prima.giocatori().get(0).fiches(), "il puntino non si paga prima della scelta");
		assertEquals(5, prima.mano().piatto());
		assertFalse(prima.toccaATe(), "prima della distribuzione non tocca a nessuno");

		StatoTavolo dopo = tavolo.scegliOrdine(CODICE, creatore, "PUNTINO_PRIMA");
		assertFalse(dopo.sceltaOrdine());
		assertEquals("PUNTINO_PRIMA", dopo.ordineMani());
		assertEquals(2, dopo.giocatori().get(0).carte().size());
		assertEquals(5, dopo.mano().puntino());
		assertEquals(8, dopo.giocatori().get(0).fiches(), "il puntino si paga una volta sola, dopo la scelta");
		assertEquals(3, dopo.mano().maniTotali());
		assertTrue(dopo.eventi().contains("Ordine delle mani · 2 + 3 + 3"), dopo.eventi().toString());
		assertThrows(IllegalStateException.class, () -> tavolo.scegliOrdine(CODICE, creatore, "PUNTINO_ULTIMO"));
	}

	@Test
	void ilVerbaleRiportaFichesGiocateERimaste() {
		String creatore = sessione("Tu", true);
		tavolo.crea(CODICE, conBot(creatore));

		String verbale = tavolo.verbale(CODICE, creatore);

		assertTrue(verbale.startsWith("<!doctype html>"), verbale);
		assertTrue(verbale.contains("<th>Iniziali</th>"), verbale);
		assertTrue(verbale.contains("<th>Finali</th>"), verbale);
		assertTrue(verbale.contains("<th>Cambi</th>"), verbale);
		assertTrue(verbale.contains("<td>Bot 1</td>"), verbale);
		// ognuno parte da dieci fiches
		assertTrue(verbale.contains("<td>Tu</td><td>10</td>"), verbale);
		assertFalse(verbale.contains("Classifica"), verbale);
	}

	@Test
	void ilVerbaleNonSiPrendeSenzaSessione() {
		assertThrows(IllegalStateException.class, () -> tavolo.verbale(CODICE, null));
	}

	@Test
	void ogniSessioneVedeSoloLeProprieCarte() {
		String peppa = sessione("Peppa", true);
		String anna = sessione("Anna", false);
		tavolo.crea(CODICE, conBot(peppa, anna));

		StatoTavolo vistaPeppa = tavolo.stato(CODICE, peppa);
		StatoTavolo vistaAnna = tavolo.stato(CODICE, anna);

		assertEquals(0, vistaPeppa.tuoIndice());
		assertEquals(1, vistaAnna.tuoIndice());
		assertFalse(vistaPeppa.giocatori().get(0).carte().isEmpty());
		assertTrue(vistaPeppa.giocatori().get(1).carte().isEmpty());
		assertFalse(vistaAnna.giocatori().get(1).carte().isEmpty());
		assertTrue(vistaAnna.giocatori().get(0).carte().isEmpty());
	}

	@Test
	void ogniMossaAvvisaLaStanza() {
		String creatore = sessione("Tu", true);
		tavolo.crea(CODICE, conBot(creatore));

		int prima = annunci.size();
		tavolo.passa(CODICE, creatore);

		assertEquals(prima + 1, annunci.size(), "una mossa deve avvisare la stanza una volta sola");
		assertEquals(CODICE, annunci.getLast().codice());
	}

	@Test
	void unaSessioneNonPuoOccupareDuePosti() {
		String creatore = sessione("Tu", true);
		List<PostoTavolo> doppioni = List.of(new PostoTavolo(creatore, "Tu"), new PostoTavolo(creatore, "Doppione"),
				new PostoTavolo(null, "Bot 1"), new PostoTavolo(null, "Bot 2"));

		assertThrows(IllegalArgumentException.class, () -> tavolo.crea(CODICE, doppioni));
	}

	@Test
	void ilCodiceDellaStanzaNonCambiaConLeMaiuscole() {
		String creatore = sessione("Tu", true);
		tavolo.crea(CODICE, conBot(creatore));

		assertEquals(0, tavolo.stato("test", creatore).tuoIndice());
	}

	@Test
	void unaSessioneSenzaPostoNonVedeLeCarte() {
		String creatore = sessione("Tu", true);
		tavolo.crea(CODICE, conBot(creatore));
		String senzaPosto = sessione("Senza posto", false);

		IllegalStateException errore = assertThrows(IllegalStateException.class,
				() -> tavolo.stato(CODICE, senzaPosto));

		assertTrue(errore.getMessage().contains("posto"), errore.getMessage());
	}

	@Test
	void unaSessioneDiUnAltraStanzaNonVedeIlTavolo() {
		String creatore = sessione("Tu", true);
		tavolo.crea(CODICE, conBot(creatore));
		String intruso = sessioni.crea("Intruso", "ALTRA", false).id();

		assertThrows(IllegalStateException.class, () -> tavolo.stato(CODICE, intruso));
		assertEquals(0, tavolo.stato(CODICE, creatore).tuoIndice());
	}

	@Test
	void nonSiPuoVedereSeNessunoHaPuntato() {
		String peppa = sessione("Peppa", true);
		String anna = sessione("Anna", false);
		String marta = sessione("Marta", false);
		String luca = sessione("Luca", false);
		List<PostoTavolo> posti = List.of(new PostoTavolo(peppa, "Peppa"), new PostoTavolo(anna, "Anna"),
				new PostoTavolo(marta, "Marta"), new PostoTavolo(luca, "Luca"));
		tavolo.crea(CODICE, posti);

		StatoTavolo stato = tavolo.stato(CODICE, anna);

		// Il giro segue le carte: il cartaro Peppa e' ultimo, parla per prima Anna.
		assertTrue(stato.toccaATe(), "alla sinistra del cartaro: tocca ad Anna");
		assertEquals(0, stato.mano().puntataMassima());
		assertThrows(IllegalStateException.class, () -> tavolo.vedo(CODICE, anna));
	}

	@Test
	void unaMossaFuoriTurnoNonPassa() {
		String peppa = sessione("Peppa", true);
		String anna = sessione("Anna", false);
		tavolo.crea(CODICE, conBot(peppa, anna));

		// Anna e' alla sinistra del cartaro Peppa: parla per prima, Peppa per ultima.
		assertThrows(IllegalStateException.class, () -> tavolo.passa(CODICE, peppa));
	}

	@Test
	void unaPartitaSiGiocaDallInizioAllaFine() {
		String creatore = sessione("Tu", true);
		tavolo.crea(CODICE, conBot(creatore));

		StatoTavolo stato = giocaFinoAllaFine(creatore);

		assertTrue(stato.finita(), "la partita non si e' conclusa");
		String verbale = tavolo.verbale(CODICE, creatore);
		assertTrue(verbale.contains("partita conclusa"), verbale);
		assertTrue(verbale.contains("<th>Cambi</th>"), verbale);
		assertFalse(verbale.contains("Classifica"), verbale);
	}

	@Test
	void piantareUnaManoGiaChiusaChiudeLaPartita() {
		String creatore = sessione("Tu", true);
		tavolo.crea(CODICE, conBot(creatore));
		chiudiMano(creatore);

		StatoTavolo piantato = tavolo.piantaGiro(CODICE, creatore);

		assertTrue(piantato.giroPiantato());
		assertTrue(piantato.finita(), "il giro piantato a mano chiusa chiude la partita");
		assertEquals(1, piantato.mano().numero());
		assertEquals(1, eventiFinali(piantato), "l'esito finale si annuncia una volta sola");
		assertTrue(tavolo.verbale(CODICE, creatore).contains("1 mano giocata"),
				"il verbale conta le mani giocate, non quelle del mazzo");
	}

	@Test
	void laPartitaFinitaNonRipeteLEsitoFinale() {
		String creatore = sessione("Tu", true);
		tavolo.crea(CODICE, conBot(creatore));
		StatoTavolo fine = giocaFinoAllaFine(creatore);
		assertTrue(fine.finita());

		StatoTavolo ancora = tavolo.prossimaMano(CODICE, creatore);

		assertTrue(ancora.finita());
		assertEquals(1, eventiFinali(ancora), "la fine della partita non si ripete");
	}

	/** Quante volte gli eventi annunciano la fine della partita. */
	private static long eventiFinali(StatoTavolo stato) {
		return stato.eventi().stream().filter(evento -> evento.startsWith("Partita finita")).count();
	}

	@Test
	void unaNuovaPartitaAzzeraIlTavolo() {
		String creatore = sessione("Tu", true);
		tavolo.crea(CODICE, conBot(creatore));
		giocaFinoAllaFine(creatore);

		StatoTavolo nuova = tavolo.nuovaPartita(CODICE, creatore);

		assertEquals(1, nuova.mano().numero());
		assertEquals(4, nuova.mano().piatto());
		// I bot muovono prima del cartaro: chi crea la lobby e' ultimo e ha ancora 9 fiches.
		assertEquals(9, nuova.giocatori().get(nuova.tuoIndice()).fiches());
		assertTrue(nuova.giocatori().stream().allMatch(giocatore -> giocatore.fiches() <= 9));
		assertFalse(nuova.finita());
	}

	@Test
	void nuovaPartitaNonAzzeraUnaManoAperta() {
		String creatore = sessione("Tu", true);
		tavolo.crea(CODICE, conBot(creatore));
		StatoTavolo prima = tavolo.stato(CODICE, creatore);

		IllegalStateException errore = assertThrows(IllegalStateException.class,
				() -> tavolo.nuovaPartita(CODICE, creatore));

		assertTrue(errore.getMessage().contains("non e' finita"), errore.getMessage());
		StatoTavolo dopo = tavolo.stato(CODICE, creatore);
		assertFalse(dopo.mano().chiusa());
		assertEquals(prima.eventi(), dopo.eventi(), "la mano aperta non si tocca");
	}

	@Test
	void nuovaPartitaNonSiPrendeDaChiNonCreaLaLobby() {
		String peppa = sessione("Peppa", true);
		String anna = sessione("Anna", false);
		tavolo.crea(CODICE, conBot(peppa, anna));

		IllegalStateException errore = assertThrows(IllegalStateException.class,
				() -> tavolo.nuovaPartita(CODICE, anna));

		assertTrue(errore.getMessage().contains("crea la lobby"), errore.getMessage());
	}

	@Test
	void laProssimaManoLaChiamaSoloIlPrimoGiocatoreOIlCreatore() {
		String peppa = sessione("Peppa", true);
		String anna = sessione("Anna", false);
		tavolo.crea(CODICE, conBot(peppa, anna));

		chiudiMano(peppa, anna);
		assertTrue(tavolo.stato(CODICE, peppa).mano().chiusa());
		assertTrue(tavolo.stato(CODICE, peppa).puoiProssimaMano(), "la chiama chi crea la lobby");
		assertFalse(tavolo.stato(CODICE, anna).puoiProssimaMano(), "Anna non e' primo giocatore ne' creatrice");
		IllegalStateException errore = assertThrows(IllegalStateException.class,
				() -> tavolo.prossimaMano(CODICE, anna));
		assertTrue(errore.getMessage().contains("cartaro"), errore.getMessage());

		assertEquals(2, tavolo.prossimaMano(CODICE, peppa).mano().numero());
		assertEquals("Tu", tavolo.stato(CODICE, peppa).mano().cartaro());

		// il primo giocatore non cambia mai: anche nella mano 2 chiama Peppa, mai Anna
		chiudiMano(peppa, anna);
		assertEquals("Tu", tavolo.stato(CODICE, peppa).mano().cartaro());
		assertFalse(tavolo.stato(CODICE, anna).puoiProssimaMano());
		assertThrows(IllegalStateException.class, () -> tavolo.prossimaMano(CODICE, anna));
		assertEquals(3, tavolo.prossimaMano(CODICE, peppa).mano().numero());
	}

	@Test
	void ilPuntinoArrivaConLeManiADueCarte() {
		String creatore = sessione("Tu", true);
		List<PostoTavolo> posti = new ArrayList<>();
		posti.add(new PostoTavolo(creatore, "Tu"));
		for (int i = 1; i <= 4; i++) {
			posti.add(new PostoTavolo(null, "Bot " + i));
		}
		tavolo.crea(CODICE, posti);
		// Cinque giocatori: con le carte ancora da dare il cartaro sceglie prima.
		StatoTavolo stato = tavolo.scegliOrdine(CODICE, creatore, "PUNTINO_ULTIMO");
		while (stato.mano().numero() < 3) {
			chiudiMano(creatore);
			stato = tavolo.prossimaMano(CODICE, creatore);
		}

		assertEquals(3, stato.mano().numero());
		assertEquals(2, stato.giocatori().get(stato.tuoIndice()).numeroCarte());
		assertEquals(5, stato.mano().puntino());

		chiudiMano(creatore);
		StatoTavolo chiuso = tavolo.stato(CODICE, creatore);
		assertTrue(chiuso.mano().chiusa());
		assertFalse(chiuso.mano().vincitorePuntino().isEmpty());
		assertEquals(5, chiuso.mano().vociPuntino().size());
	}

	/** Servizio con orologio a mano: il tempo avanza solo quando il test lo sposta. */
	private TavoloService aTempo(long[] adesso, int secondi) {
		return new TavoloService(sessioni, evento -> {
		}, secondi, () -> adesso[0]);
	}

	/** Quante volte il registro dice che il tempo e' scaduto. */
	private static long volteScaduto(StatoTavolo stato) {
		return stato.eventi().stream().filter(evento -> evento.endsWith("tempo scaduto")).count();
	}

	@Test
	void chiNonGiocaEntroIlTempoPassaDaSolo() {
		long[] adesso = { 0 };
		TavoloService aTempo = aTempo(adesso, 30);
		String creatore = sessione("Tu", true);
		String anna = sessione("Anna", false);
		List<PostoTavolo> posti = List.of(new PostoTavolo(creatore, "Tu"), new PostoTavolo(anna, "Anna"),
				new PostoTavolo(null, "Bot 1"), new PostoTavolo(null, "Bot 2"));
		aTempo.crea(CODICE, posti);

		aTempo.controllaTempi();
		assertTrue(aTempo.stato(CODICE, anna).toccaATe(), "senza tempo scaduto il turno resta ad Anna");

		adesso[0] = 30_001;
		aTempo.controllaTempi();

		StatoTavolo dopo = aTempo.stato(CODICE, creatore);
		assertTrue(dopo.eventi().contains("Anna passa · tempo scaduto"), dopo.eventi().toString());
		assertEquals(1, volteScaduto(dopo), "la mossa scaduta si scrive nel registro una volta sola");
	}

	@Test
	void ilTempoNonScorreDuranteLaSceltaEDopoParteDaZero() {
		long[] adesso = { 0 };
		TavoloService aTempo = aTempo(adesso, 30);
		String creatore = sessione("Tu", true);
		List<PostoTavolo> posti = List.of(new PostoTavolo(creatore, "Tu"), new PostoTavolo(null, "Bot 1"),
				new PostoTavolo(null, "Bot 2"), new PostoTavolo(null, "Bot 3"), new PostoTavolo(null, "Bot 4"));
		aTempo.crea(CODICE, posti);

		// Mezz'ora di mischia: il turno non parte e nessuno gioca da solo.
		adesso[0] = 30 * 60 * 1000L;
		aTempo.controllaTempi();
		StatoTavolo prima = aTempo.stato(CODICE, creatore);
		assertTrue(prima.sceltaOrdine(), "la scelta e' ancora aperta");
		assertFalse(prima.toccaATe());
		assertEquals(0, prima.mano().maniTotali());
		assertEquals(0, volteScaduto(prima));

		// Il cartaro sceglie a mezz'ora: da qui il turno ha il suo tempo pieno.
		StatoTavolo dopo = aTempo.scegliOrdine(CODICE, creatore, "PUNTINO_ULTIMO");
		// Il giro e' Bot 1, Bot 2, Bot 3, Bot 4, Tu: i bot giocano fino al cartaro.
		assertTrue(dopo.toccaATe(), "a turno in corso non e' ancora scaduto niente");
		adesso[0] += 29_000;
		aTempo.controllaTempi();
		dopo = aTempo.stato(CODICE, creatore);
		assertTrue(dopo.toccaATe(), "a turno in corso non e' ancora scaduto niente");
		assertEquals(0, volteScaduto(dopo));

		adesso[0] += 2_000;
		aTempo.controllaTempi();
		dopo = aTempo.stato(CODICE, creatore);
		assertTrue(dopo.eventi().contains("Tu passa · tempo scaduto"), dopo.eventi().toString());
		assertEquals(1, volteScaduto(dopo));
	}

	@Test
	void ilTempoDelTurnoNonSuperaSessantaSecondi() {
		long[] adesso = { 0 };
		TavoloService aTempo = aTempo(adesso, 600);
		String creatore = sessione("Tu", true);
		String anna = sessione("Anna", false);
		List<PostoTavolo> posti = List.of(new PostoTavolo(creatore, "Tu"), new PostoTavolo(anna, "Anna"),
				new PostoTavolo(null, "Bot 1"), new PostoTavolo(null, "Bot 2"));
		aTempo.crea(CODICE, posti);

		adesso[0] = 59_000;
		aTempo.controllaTempi();
		assertEquals(0, volteScaduto(aTempo.stato(CODICE, creatore)),
				"prima dei sessanta secondi non scade niente");

		adesso[0] = 60_001;
		aTempo.controllaTempi();
		assertTrue(aTempo.stato(CODICE, creatore).eventi().contains("Anna passa · tempo scaduto"),
				"il tetto e' sessanta secondi, non i seicento chiesti");
	}

	@Test
	void chiNonSIprendeIlTempoInDichiarazioneDichiaraIlVero() {
		long[] adesso = { 0 };
		TavoloService aTempo = aTempo(adesso, 30);
		String peppa = sessione("Peppa", true);
		String anna = sessione("Anna", false);
		aTempo.crea(CODICE, conBot(peppa, anna));

		// Si gioca la mano finche' la parola non tocca a un umano: li' si ferma e si
		// lascia scadere il tempo.
		int guardia = 0;
		StatoTavolo prima = aTempo.stato(CODICE, peppa);
		while (!attendeLaParola(aTempo, peppa, anna) && guardia++ < 600) {
			if (prima.mano().chiusa()) {
				prima = aTempo.prossimaMano(CODICE, peppa);
				continue;
			}
			giocaUnaMossa(aTempo, peppa, anna);
			prima = aTempo.stato(CODICE, peppa);
		}
		assertTrue(prima.mano().inDichiarazione(), "la dichiarazione non si e' aperta: " + prima.eventi());
		// La parola puo' toccare ad Anna, alla sinistra del cartaro: rileggo dalla sua vista.
		StatoTavolo vista = aTempo.stato(CODICE, anna);
		assertTrue(vista.puoiDichiarare() || vista.puoiRispondere() || prima.puoiDichiarare() || prima.puoiRispondere(),
				"la parola deve essere di un umano: peppa=" + prima.puoiDichiarare() + "/" + prima.puoiRispondere()
						+ " anna=" + vista.puoiDichiarare() + "/" + vista.puoiRispondere());

		adesso[0] = 30_001;
		aTempo.controllaTempi();

		StatoTavolo dopo = aTempo.stato(CODICE, peppa);
		assertEquals(1, volteScaduto(dopo), dopo.eventi().toString());
		assertFalse(dopo.puoiDichiarare(), "la dichiarazione scaduta non aspetta piu' Peppa");
	}

	/** Vero se la dichiarazione e' aperta e la parola tocca a uno dei due umani. */
	private boolean attendeLaParola(TavoloService servizio, String... sessioni) {
		for (String sessione : sessioni) {
			StatoTavolo stato = servizio.stato(CODICE, sessione);
			if (stato.mano().inDichiarazione() && (stato.puoiDichiarare() || stato.puoiRispondere())) {
				return true;
			}
		}
		return false;
	}

	@Test
	void ilTempoRiparteAlSecondoTurnoDelloStessoGiocatore() {
		long[] adesso = { 0 };
		TavoloService aTempo = aTempo(adesso, 30);
		String tu = sessione("Tu", true);
		String anna = sessione("Anna", false);
		String marta = sessione("Marta", false);
		String luca = sessione("Luca", false);
		List<PostoTavolo> posti = List.of(new PostoTavolo(tu, "Tu"), new PostoTavolo(anna, "Anna"),
				new PostoTavolo(marta, "Marta"), new PostoTavolo(luca, "Luca"));
		aTempo.crea(CODICE, posti);

		// Giro Anna, Marta, Luca, Tu (il cartaro e' ultimo): Anna punta 2, Marta e Luca
		// vedono, Tu rilancia a 3. Il turno torna ad Anna, che deve vedere o rilanciare.
		aTempo.punta(CODICE, anna, 2);
		adesso[0] = 10_000;
		aTempo.vedo(CODICE, marta);
		adesso[0] = 20_000;
		aTempo.vedo(CODICE, luca);
		adesso[0] = 25_000;
		aTempo.punta(CODICE, tu, 3);

		StatoTavolo secondoTurno = aTempo.stato(CODICE, anna);
		assertTrue(secondoTurno.toccaATe(), "il turno deve tornare ad Anna");
		assertEquals(3, secondoTurno.mano().puntataMassima());

		adesso[0] = 30_001;
		aTempo.controllaTempi();
		StatoTavolo primaDellaScadenza = aTempo.stato(CODICE, anna);
		assertEquals(0, volteScaduto(primaDellaScadenza),
				"il secondo turno non eredita la scadenza del primo");
		assertTrue(primaDellaScadenza.toccaATe(), "il secondo turno resta di Anna");

		adesso[0] = 55_001;
		aTempo.controllaTempi();
		StatoTavolo dopo = aTempo.stato(CODICE, anna);
		assertTrue(dopo.eventi().stream().anyMatch(evento -> evento.equals("Anna passa \u00b7 tempo scaduto")),
				dopo.eventi().toString());
	}

	@Test
	void ilRiepilogoESoloDiChiCreaLaLobby() {
		String peppa = sessione("Peppa", true);
		String anna = sessione("Anna", false);
		tavolo.crea(CODICE, conBot(peppa, anna));

		assertThrows(IllegalStateException.class, () -> tavolo.riepilogo(CODICE, anna));
		assertEquals(4, tavolo.riepilogo(CODICE, peppa).piatto());
		assertEquals(9, tavolo.riepilogo(CODICE, peppa).giocatori().getFirst().fiches());
	}

	/** Gioca la partita con un solo umano: i bot fanno il resto. */
	private StatoTavolo giocaFinoAllaFine(String sessione) {
		StatoTavolo stato = tavolo.stato(CODICE, sessione);
		int guardia = 0;
		while (!stato.finita() && guardia++ < 400) {
			stato = stato.mano().chiusa() ? tavolo.prossimaMano(CODICE, sessione) : giocaUnaMossa(sessione);
		}
		return stato;
	}

	/** Chiude la mano in corso muovendo solo gli umani passati. */
	private void chiudiMano(String... sessioni) {
		int guardia = 0;
		while (!tavolo.stato(CODICE, sessioni[0]).mano().chiusa() && guardia++ < 400) {
			giocaUnaMossa(sessioni);
		}
		assertTrue(tavolo.stato(CODICE, sessioni[0]).mano().chiusa(), "la mano non si e' chiusa");
	}

	/** La prima mossa possibile di un umano, con il controllo del punto da contestare. */
	private StatoTavolo giocaUnaMossa(String... sessioni) {
		return giocaUnaMossa(tavolo, sessioni);
	}

	private StatoTavolo giocaUnaMossa(TavoloService servizio, String... sessioni) {
		for (String sessione : sessioni) {
			StatoTavolo stato = servizio.stato(CODICE, sessione);
			if (stato.mano().inDichiarazione()) {
				int punti = puntoInMano(stato);
				boolean puntino = stato.mano().puntino() > 0;
				if (!puntino && stato.puoiRispondere()) {
					assertEquals(punti >= stato.mano().dichiarazione(), stato.puoiContestare(),
							"punti " + punti + " contro i " + stato.mano().dichiarazione() + " dichiarati");
				}
				if (stato.puoiDichiarare()) {
					return servizio.dichiara(CODICE, sessione, punti);
				}
				if (stato.puoiRispondere()) {
					return puntino || !stato.puoiContestare() ? servizio.accetta(CODICE, sessione)
							: servizio.contesta(CODICE, sessione);
				}
			} else if (stato.toccaATe()) {
				return stato.mano().puntataMassima() == 0 ? servizio.punta(CODICE, sessione, 1)
						: servizio.vedo(CODICE, sessione);
			}
		}
		throw new IllegalStateException("nessun umano puo' muovere");
	}

	/** Il punto della mano del giocatore che guarda lo stato. */
	private static int puntoInMano(StatoTavolo stato) {
		return Punteggio.calcola(stato.giocatori().get(stato.tuoIndice()).carte().stream()
				.map(carta -> new Carta(Seme.valueOf(carta.seme()), Valore.valueOf(carta.valore())))
				.toList());
	}

}
