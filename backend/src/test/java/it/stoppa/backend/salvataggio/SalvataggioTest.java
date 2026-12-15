package it.stoppa.backend.salvataggio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import it.stoppa.backend.lobby.IngressoLobby;
import it.stoppa.backend.lobby.LobbyService;
import it.stoppa.backend.lobby.SessioniService;
import it.stoppa.backend.tavolo.StatoTavolo;
import it.stoppa.backend.tavolo.StopponeTavolo;
import it.stoppa.backend.tavolo.TavoloService;

/**
 * Il salvataggio su file: una partita ripresa dopo il riavvio deve essere la
 * stessa, con le stesse carte, gli stessi gettoni e lo stesso registro.
 */
class SalvataggioTest {

	/** Tetto alle mosse di una partita guidata: se lo si supera, il test fallisce. */
	private static final int MAX_MOSSE = 600;

	private Path cartella;

	private Path file;

	@BeforeEach
	void prepara() throws IOException {
		cartella = Files.createTempDirectory("stoppa-salvataggio");
		file = cartella.resolve("stato.json");
	}

	@AfterEach
	void pulisci() throws IOException {
		if (!Files.exists(cartella)) {
			return;
		}
		try (var percorso = Files.walk(cartella)) {
			percorso.sorted(Comparator.reverseOrder()).forEach(scarto -> scarto.toFile().delete());
		}
	}

	/** Un backend nuovo di zecca, con i suoi servizi e il suo salvataggio. */
	private record Impianto(SessioniService sessioni, LobbyService lobby, TavoloService tavolo,
			Salvataggio salvataggio) {
	}

	private Impianto impianto(boolean attivo) {
		SessioniService sessioni = new SessioniService();
		TavoloService tavolo = new TavoloService(sessioni, evento -> {
		}, 45);
		LobbyService lobby = new LobbyService(sessioni, tavolo, evento -> {
		});
		return new Impianto(sessioni, lobby, tavolo, new Salvataggio(file.toString(), attivo, sessioni, lobby, tavolo));
	}

	@Test
	void laPartitaContinuaDopoUnRiavvio() {
		Impianto prima = impianto(true);
		IngressoLobby ingresso = prima.lobby().crea("Peppa");
		String codice = ingresso.stanza().codice();
		String sessione = ingresso.sessione();
		prima.lobby().impostaPosti(codice, 4, sessione);
		StatoTavolo avviata = prima.lobby().avvia(codice, sessione);
		assertTrue(prima.salvataggio().salva());
		assertTrue(Files.exists(file), "il file del salvataggio deve esistere");

		// Riavvio: servizi nuovi, stesso file.
		Impianto dopo = impianto(true);
		dopo.salvataggio().carica();

		assertEquals(prima.lobby().stanza(codice, sessione), dopo.lobby().stanza(codice, sessione),
				"la stanza deve essere la stessa");
		StatoTavolo ripresa = dopo.tavolo().stato(codice, sessione);
		assertEquals(avviata, ripresa, "la partita ripresa deve essere identica");
		assertTrue(ripresa.toccaATe(), "dopo l'avvio tocca a chi ha creato la stanza");
		assertFalse(ripresa.sceltaOrdine(), "con quattro giocatori non c'e' scelta: mani 3+3+3+1");

				StatoTavolo mossa = dopo.tavolo().passa(codice, sessione);
				assertTrue(mossa.eventi().contains("Peppa passa"), mossa.eventi().toString());
				assertEquals(ripresa.mano().numero(), mossa.mano().numero(), "passare non cambia la mano");
	}

	@Test
	void loStopponeRiprendeConLeStesseCarteEILoStessoTurno() {
		Impianto prima = impianto(true);
		IngressoLobby ingresso = prima.lobby().crea("Peppa");
		String codice = ingresso.stanza().codice();
		String sessione = ingresso.sessione();
		prima.lobby().impostaPosti(codice, 5, sessione);
		prima.lobby().impostaStoppone(codice, true, sessione);
		prima.lobby().avvia(codice, sessione);
		prima.tavolo().scegliOrdine(codice, sessione, "PUNTINO_ULTIMO");

		StatoTavolo stato = finoAlloStoppone(prima, codice, sessione);
		assertNotNull(stato.stoppone(), "lo stoppone deve essere partito");
		// Lo Stoppone parte da Bot 1; si gioca fino al turno di Peppa.
		int passi = 0;
		while (!stato.toccaATe() && passi++ < MAX_MOSSE) {
			stato = giocaStoppone(prima, codice, sessione, stato);
		}
		assertTrue(stato.toccaATe(), "deve toccare a Peppa, ultima del giro");
		stato = giocaStoppone(prima, codice, sessione, stato);
		assertFalse(stato.stoppone().finito(), "lo stoppone deve essere ancora aperto");
		StopponeTavolo sospeso = stato.stoppone();

		assertTrue(prima.salvataggio().salva());

		Impianto dopo = impianto(true);
		dopo.salvataggio().carica();
		StatoTavolo ripreso = dopo.tavolo().stato(codice, sessione);
		StopponeTavolo ripresoStoppone = ripreso.stoppone();
		assertEquals(sospeso, ripresoStoppone, "lo stoppone ripreso deve essere identico");
		assertEquals(sospeso.tueCarte(), ripresoStoppone.tueCarte(), "stesse carte in mano");
		assertEquals(sospeso.turno(), ripresoStoppone.turno(), "stesso turno");
		assertEquals(sospeso.pagamenti(), ripresoStoppone.pagamenti(), "stessi pagamenti");

		// La partita ripresa va avanti fino in fondo, e i pagamenti tornano.
		for (int passo = 0; passo < MAX_MOSSE && !ripreso.stoppone().finito(); passo++) {
			assertTrue(ripreso.toccaATe(), "dopo ogni mossa tocca a me o lo stoppone e' finito");
			ripreso = giocaStoppone(dopo, codice, sessione, ripreso);
		}
		assertTrue(ripreso.stoppone().finito(), "lo stoppone deve finire");
		assertFalse(ripreso.stoppone().vincitore().isBlank(), "ci deve essere un vincitore");
		assertFalse(ripreso.stoppone().pagamenti().isEmpty(), "chi resta con le carte paga");
		for (StopponeTavolo.VoceStoppone voce : ripreso.stoppone().pagamenti()) {
			int rimaste = ripreso.stoppone().giocatori().get(voce.indice()).rimaste();
			assertEquals(rimaste / 2, voce.gettoni(), "un gettone ogni due carte rimaste a " + voce.nome());
		}
	}

	/** Gioca le mani di puntata finche' non parte lo Stoppone. */
	private StatoTavolo finoAlloStoppone(Impianto impianto, String codice, String sessione) {
		StatoTavolo stato = impianto.tavolo().stato(codice, sessione);
		for (int passo = 0; passo < MAX_MOSSE; passo++) {
			if (stato.stoppone() != null) {
				return stato;
			}
			if (stato.puoiDichiarare()) {
				stato = impianto.tavolo().dichiara(codice, sessione, stato.tuoiPunti());
			}
			else if (stato.puoiRispondere()) {
				// nel puntino non si contesta: si dice sei buono
				stato = stato.mano().puntino() > 0 || !stato.puoiContestare()
						? impianto.tavolo().accetta(codice, sessione)
						: impianto.tavolo().contesta(codice, sessione);
			}
			else if (stato.mano().chiusa()) {
				assertTrue(stato.puoiProssimaMano(), "la mano chiusa la manda avanti il cartaro");
				stato = impianto.tavolo().prossimaMano(codice, sessione);
			}
			else if (stato.toccaATe()) {
				stato = stato.mano().puntataMassima() == 0 ? impianto.tavolo().punta(codice, sessione, 1)
						: impianto.tavolo().vedo(codice, sessione);
			}
			else {
				fail("nessuna mossa possibile: " + stato);
			}
		}
		fail("lo stoppone non e' mai partito");
		return null;
	}

	/** Una mossa dello Stoppone: si butta la prima carta ammessa, altrimenti si passa. */
	private StatoTavolo giocaStoppone(Impianto impianto, String codice, String sessione, StatoTavolo stato) {
		assertTrue(stato.toccaATe(), "tocca a me: " + stato.stoppone());
		int indice = stato.stoppone().ammesse().indexOf(true);
		return indice >= 0 ? impianto.tavolo().giocaStoppone(codice, sessione, indice)
				: impianto.tavolo().passaStoppone(codice, sessione);
	}

	/** Una mossa di bot nello Stoppone: gioca senza controlli, il turno resta suo finche' passa. */
	private StatoTavolo giocaUnaMossaStoppone(Impianto impianto, String codice, String sessione, StatoTavolo stato) {
		int indice = stato.stoppone().ammesse().indexOf(true);
		return indice >= 0 ? impianto.tavolo().giocaStoppone(codice, sessione, indice)
				: impianto.tavolo().passaStoppone(codice, sessione);
	}

	@Test
	void unSalvataggioDellaVersionePrecedenteSiCaricaAncora() throws IOException {
		Impianto prima = impianto(true);
		IngressoLobby ingresso = prima.lobby().crea("Peppa");
		String codice = ingresso.stanza().codice();
		String sessione = ingresso.sessione();
		prima.lobby().impostaPosti(codice, 5, sessione);
		prima.lobby().impostaStoppone(codice, true, sessione);
		prima.lobby().avvia(codice, sessione);
		prima.tavolo().scegliOrdine(codice, sessione, "PUNTINO_ULTIMO");

		StatoTavolo stato = finoAlloStoppone(prima, codice, sessione);
		int passi = 0;
		while (!stato.toccaATe() && passi++ < MAX_MOSSE) {
			stato = giocaStoppone(prima, codice, sessione, stato);
		}
		assertTrue(stato.toccaATe(), "deve toccare a Peppa, ultima del giro");
		stato = giocaStoppone(prima, codice, sessione, stato);
		assertTrue(prima.salvataggio().salva());

		// Versione precedente: nel file manca il campo delle mosse, in Mano e
		// nello Stoppone. Al riavvio la partita deve ripartire da li', non da zero.
		String vecchio = Files.readString(file)
				.replaceAll(",\"mosse\":\\d+", "")
				.replaceAll("\"mosse\":\\d+,", "");
		assertFalse(vecchio.contains("mosse"), "il vecchio formato non ha il campo mosse");
		Files.writeString(file, vecchio);

		Impianto dopo = impianto(true);
		dopo.salvataggio().carica();

		assertFalse(Files.exists(cartella.resolve("stato.json.rotto")),
				"il vecchio salvataggio non deve essere messo da parte");
		StatoTavolo ripreso = dopo.tavolo().stato(codice, sessione);
		assertEquals(stato.stoppone(), ripreso.stoppone(), "lo stoppone ripreso deve essere identico");
		assertEquals(stato.toccaATe(), ripreso.toccaATe(), "stesso turno al riavvio");
		// Si gioca fino al turno di Peppa o alla fine dello Stoppone.
		int passiDopo = 0;
		while (!ripreso.stoppone().finito() && !ripreso.toccaATe() && passiDopo++ < MAX_MOSSE) {
			ripreso = giocaUnaMossaStoppone(dopo, codice, sessione, ripreso);
		}
		if (ripreso.toccaATe()) {
			ripreso = giocaStoppone(dopo, codice, sessione, ripreso);
		}
		assertNotNull(ripreso.stoppone(), "la partita ripresa va avanti");
	}

	@Test
	void unSalvataggioSenzaOrdineDelleManiSiCaricaAncora() throws IOException {
		Impianto prima = impianto(true);
		IngressoLobby ingresso = prima.lobby().crea("Peppa");
		String codice = ingresso.stanza().codice();
		String sessione = ingresso.sessione();
		StatoTavolo avviata = prima.lobby().avvia(codice, sessione);
		assertTrue(prima.salvataggio().salva());
		String vecchio = Files.readString(file).replaceAll(",\"ordineMani\":\"[^\"]*\"", "")
				.replaceAll("\"ordineMani\":\"[^\"]*\",", "")
				.replaceAll(",\"ordineScelto\":(true|false)", "")
				.replaceAll("\"ordineScelto\":(true|false),", "");
		assertFalse(vecchio.contains("ordineMani"));
		assertFalse(vecchio.contains("ordineScelto"));
		Files.writeString(file, vecchio);
		Impianto dopo = impianto(true);
		dopo.salvataggio().carica();
		assertFalse(Files.exists(cartella.resolve("stato.json.rotto")));
		assertEquals("PUNTINO_ULTIMO", dopo.tavolo().stato(codice, sessione).ordineMani());
	}

	@Test
	void ilFileRottoNonFermaLAvvio() throws IOException {
		Files.writeString(file, "{ non e' json");

		Impianto impianto = impianto(true);
		impianto.salvataggio().carica();

		assertTrue(Files.exists(cartella.resolve("stato.json.rotto")), "il file rotto si mette da parte");
		assertTrue(impianto.lobby().salva().isEmpty(), "si riparte da vuoto");
	}

	@Test
	void conIlSalvataggioSpentoNonSiScriveNiente() {
		Impianto impianto = impianto(false);
		impianto.lobby().crea("Peppa");

		assertFalse(impianto.salvataggio().salva());
		assertFalse(Files.exists(file), "spento non deve scrivere");
	}

}
