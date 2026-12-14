package it.stoppa.backend.tavolo;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import it.stoppa.backend.game.Carta;
import it.stoppa.backend.game.Giocatore;
import it.stoppa.backend.game.Mano;
import it.stoppa.backend.game.Partita;
import it.stoppa.backend.game.Punteggio;
import it.stoppa.backend.game.RiepilogoPartita;
import it.stoppa.backend.game.Stoppone;
import it.stoppa.backend.game.Valore;
import it.stoppa.backend.lobby.Sessione;
import it.stoppa.backend.lobby.SessioniService;
import it.stoppa.backend.salvataggio.TavoloSalvato;

/**
 * I tavoli delle stanze: una partita per codice stanza, in memoria.
 *
 * Il posto non arriva mai dal client: si cerca l'id della sessione tra i posti
 * del tavolo, quindi le carte si mostrano solo a chi quel posto lo occupa
 * davvero. Gli altri vedono solo quante carte ha ognuno.
 *
 * Dopo ogni mossa i bot giocano fino al turno di un giocatore umano, cosi' chi
 * chiama riceve sempre uno stato pronto da mostrare.
 *
 * Un umano che non muove entro il tempo del turno non blocca la partita: il
 * server passa per lui, oppure dichiara il vero o accetta, e lo scrive nel
 * registro con "tempo scaduto".
 */
@Service
public class TavoloService {

	/** Oltre questo limite il turno non si allunga, anche se la proprieta' lo chiede. */
	public static final int MASSIMO_SECONDI_TURNO = 60;

	private final Map<String, PartitaTavolo> tavoli = new ConcurrentHashMap<>();

	/** Quando scade il turno di ogni tavolo: si rinnova solo quando cambia il turno. */
	private final Map<String, Attesa> attese = new ConcurrentHashMap<>();

	private final int secondiTurno;

	/** I millisecondi dell'orologio: i test lo spostano a mano. */
	private final LongSupplier orologio;

	private final SessioniService sessioni;

	private final ApplicationEventPublisher eventi;

	@Autowired
	public TavoloService(SessioniService sessioni, ApplicationEventPublisher eventi,
			@Value("${stoppa.turno.secondi:45}") int secondiTurno) {
		this(sessioni, eventi, secondiTurno, System::currentTimeMillis);
	}

	TavoloService(SessioniService sessioni, ApplicationEventPublisher eventi, int secondiTurno,
			LongSupplier orologio) {
		this.sessioni = sessioni;
		this.eventi = eventi;
		this.secondiTurno = Math.clamp(secondiTurno, 1, MASSIMO_SECONDI_TURNO);
		this.orologio = orologio;
	}

	public synchronized void crea(String codice, List<PostoTavolo> posti) {
		crea(codice, posti, false);
	}

	public synchronized void crea(String codice, List<PostoTavolo> posti, boolean stoppone) {
		String stanza = chiave(codice);
		if (tavoli.containsKey(stanza)) {
			throw new IllegalStateException("la stanza " + stanza + " ha gia' una partita");
		}
		PartitaTavolo tavolo = new PartitaTavolo(stanza, posti, stoppone);
		tavoli.put(stanza, tavolo);
		aggiungiEvento(tavolo, "Carte distribuite · " + tavolo.partita.maniTotali() + " mani");
		giocaBot(tavolo);
		if (tavolo.partita.mano().chiusa()) {
			aggiungiEvento(tavolo, esitoMano(tavolo));
		}
		aggiornaAttesa(tavolo, orologio.getAsLong());
	}

	/** I dati di tutti i tavoli, per il salvataggio su file. */
	public synchronized List<TavoloSalvato> salva() {
		List<TavoloSalvato> salvati = new ArrayList<>(tavoli.size());
		for (PartitaTavolo tavolo : tavoli.values()) {
			salvati.add(tavolo.salva());
		}
		return List.copyOf(salvati);
	}

	/** Rimette a tavola le partite salvate: chi rientra trova la sua mano. */
	public synchronized void carica(List<TavoloSalvato> salvati) {
		for (TavoloSalvato salvato : salvati) {
			PartitaTavolo tavolo = new PartitaTavolo(salvato);
			tavoli.put(salvato.codice(), tavolo);
			// Dopo un riavvio il tempo del turno riparte da capo.
			aggiornaAttesa(tavolo, orologio.getAsLong());
		}
	}

	/** Svuota i tavoli: serve quando un salvataggio non si riesce ad applicare. */
	public synchronized void svuota() {
		tavoli.clear();
		attese.clear();
	}

	/**
	 * Il controllo del tempo dei turni: chi non muove entro il limite si vede
	 * giocare la mossa dal server, cosi' la partita va avanti anche se ha chiuso
	 * la scheda.
	 */
		@Scheduled(fixedDelay = 1000)
		public synchronized void controllaTempi() {
			long adesso = orologio.getAsLong();
			for (PartitaTavolo tavolo : List.copyOf(tavoli.values())) {
				Attesa attesa = attese.get(tavolo.codice);
				if (attesa == null || adesso < attesa.scadenza()) {
					continue;
				}
				Turno corrente = turnoDi(tavolo);
				if (corrente == null || !corrente.firma().equals(attesa.firma())) {
					aggiornaAttesa(tavolo, adesso);
					continue;
				}
				mossaScaduta(tavolo, attesa.indice());
			}
		}

	public synchronized StatoTavolo stato(String codice, String sessioneId) {
		Accesso accesso = accedi(codice, sessioneId);
		return statoPer(accesso);
	}

	/**
	 * Fotografia per chi crea la lobby: gettoni, debiti, piatto e punto di ogni
	 * giocatore.
	 */
	public synchronized RiepilogoPartita riepilogo(String codice, String sessioneId) {
		Accesso accesso = accedi(codice, sessioneId);
		if (!accesso.sessione().creatore()) {
			throw new IllegalStateException("il riepilogo e' solo di chi crea la lobby");
		}
		return accesso.tavolo.partita.riepilogo();
	}

	/**
	 * Il verbale della partita: un documento HTML autonomo, da scaricare o
	 * stampare, con le fiches giocate e rimaste a ogni giocatore.
	 */
	public synchronized String verbale(String codice, String sessioneId) {
		Accesso accesso = accedi(codice, sessioneId);
		RiepilogoPartita riepilogo = accesso.tavolo.partita.riepilogo();
		StringBuilder html = new StringBuilder(2048);
		html.append("""
				<!doctype html>
				<html lang="it">
				<head>
				<meta charset="utf-8">
				<meta name="viewport" content="width=device-width, initial-scale=1">
				<title>Stoppa - stanza """);
		html.append(" ").append(escape(accesso.tavolo.codice)).append("""
				</title>
				<style>
				* { box-sizing: border-box; }
				body { font-family: Georgia, 'Times New Roman', serif; margin: 2.5rem auto; max-width: 46rem; padding: 0 1.2rem; color: #1c2a22; background: #fbf8f0; }
				h1 { margin: 0 0 .2rem; letter-spacing: .16em; text-transform: uppercase; font-size: 1.5rem; }
				.nota { color: #5b6a60; font-size: .88rem; margin: .25rem 0; }
				table { border-collapse: collapse; width: 100%; margin: 1.4rem 0; }
				th, td { border-bottom: 1px solid #cfc8b8; padding: .5rem .55rem; text-align: right; font-variant-numeric: tabular-nums; }
				th:first-child, td:first-child { text-align: left; }
				th { font-size: .68rem; letter-spacing: .12em; text-transform: uppercase; color: #5b6a60; font-weight: 600; }
				footer { margin-top: 2rem; }
				</style>
				</head>
				<body>
				<h1>Riepilogo Stoppata</h1>
				""");
		// Con il giro piantato le mani giocate non sono quelle del mazzo.
		int mani = riepilogo.finita() ? riepilogo.numeroMano() : riepilogo.maniTotali();
		String quanteMani = riepilogo.finita()
				? mani + (mani == 1 ? " mano giocata" : " mani giocate")
				: "mano " + riepilogo.numeroMano() + " di " + riepilogo.maniTotali();
		html.append("<p class=\"nota\">Stanza <strong>").append(escape(accesso.tavolo.codice))
				.append("</strong> - ").append(quanteMani).append(" - ")
				.append(riepilogo.finita() ? "partita conclusa" : "partita in corso").append("</p>");
		html.append("<p class=\"nota\">Ognuno parte con ").append(Giocatore.FICHES_INIZIALI)
				.append(" gettoni; il gettone del piatto e' compreso tra le fiches giocate e ogni cambio automatico ne aggiunge altri ")
				.append(Giocatore.FICHES_INIZIALI).append(".</p>");
		html.append("""
				<table>
				<thead><tr><th>Giocatore</th><th>Iniziali</th><th>Finali</th><th>Cambi</th><th>Dai cambi</th><th>Giocate</th><th>Vinte</th><th>Debito</th><th>Punto</th></tr></thead>
				<tbody>
				""");
		for (RiepilogoPartita.RigaGiocatore riga : riepilogo.giocatori()) {
			html.append("<tr><td>").append(escape(riga.nome())).append("</td><td>").append(Giocatore.FICHES_INIZIALI)
					.append("</td><td>").append(riga.fiches()).append("</td><td>").append(riga.cambi())
					.append("</td><td>").append(riga.cambi() * Giocatore.FICHES_INIZIALI)
					.append("</td><td>").append(riga.giocati()).append("</td><td>").append(riga.incassati())
					.append("</td><td>").append(riga.debito()).append("</td><td>").append(riga.punteggio())
					.append("</td></tr>");
		}
		html.append("</tbody></table>");
		html.append("<p class=\"nota\">Cambi: quante volte il giocatore e' rimasto senza gettoni e ha ricevuto ")
				.append("un nuovo pacco da ").append(Giocatore.FICHES_INIZIALI).append(".</p>");
		html.append("<footer><p class=\"nota\">Piatto rimasto: ").append(riepilogo.piatto())
				.append(" - fiches virtuali, nessun denaro reale - ").append(LocalDate.now()).append("</p></footer>");
		html.append("</body></html>");
		return html.toString();
	}

	public synchronized StatoTavolo passa(String codice, String sessioneId) {
		Accesso accesso = accessoDiTurno(codice, sessioneId);
		accesso.tavolo.partita.passa();
		aggiungiEvento(accesso.tavolo, chiHaMosso(accesso) + " passa");
		dopoLaMossa(accesso.tavolo);
		return annuncia(accesso);
	}

	public synchronized StatoTavolo vedo(String codice, String sessioneId) {
		Accesso accesso = accessoDiTurno(codice, sessioneId);
		accesso.tavolo.partita.vedo();
		aggiungiEvento(accesso.tavolo, chiHaMosso(accesso) + " vede");
		dopoLaMossa(accesso.tavolo);
		return annuncia(accesso);
	}

	public synchronized StatoTavolo punta(String codice, String sessioneId, int gettoni) {
		Accesso accesso = accessoDiTurno(codice, sessioneId);
		accesso.tavolo.partita.punta(gettoni);
		aggiungiEvento(accesso.tavolo, chiHaMosso(accesso) + " punta " + gettoni);
		dopoLaMossa(accesso.tavolo);
		return annuncia(accesso);
	}

	/**
	 * Mostrare o coprire le proprie fiches: e' una scelta personale, gli altri
	 * vedono una pila coperta e nessun numero.
	 */
	public synchronized StatoTavolo mostraFiches(String codice, String sessioneId, boolean mostra) {
		Accesso accesso = accedi(codice, sessioneId);
		if (mostra) {
			accesso.tavolo.fichesInVista.add(sessioneId);
		} else {
			accesso.tavolo.fichesInVista.remove(sessioneId);
		}
		aggiungiEvento(accesso.tavolo, chiHaMosso(accesso) + (mostra ? " mostra" : " copre") + " le fiches");
		return annuncia(accesso);
	}

	/** Chi apre la mano dichiara il suo punteggio: vero o bluff che sia. */
	public synchronized StatoTavolo dichiara(String codice, String sessioneId, int punti) {
		Accesso accesso = accessoInDichiarazione(codice, sessioneId);
		accesso.tavolo.partita.dichiara(accesso.indice(), punti);
		aggiungiEvento(accesso.tavolo, chiHaMosso(accesso) + " dichiara " + punti);
		dopoLaMossa(accesso.tavolo);
		return annuncia(accesso);
	}

	/** Contesta la dichiarazione: il server gira le carte e dice chi ha ragione. */
	public synchronized StatoTavolo contesta(String codice, String sessioneId) {
		Accesso accesso = accessoInDichiarazione(codice, sessioneId);
		accesso.tavolo.partita.contesta(accesso.indice());
		aggiungiEvento(accesso.tavolo, chiHaMosso(accesso) + " contesta");
		dopoLaMossa(accesso.tavolo);
		return annuncia(accesso);
	}

	/** Accetta la dichiarazione senza contestarla. */
	public synchronized StatoTavolo accetta(String codice, String sessioneId) {
		Accesso accesso = accessoInDichiarazione(codice, sessioneId);
		accesso.tavolo.partita.accetta(accesso.indice());
		aggiungiEvento(accesso.tavolo, chiHaMosso(accesso) + " accetta");
		Mano mano = accesso.tavolo.partita.mano();
		if (mano.inDichiarazione() && mano.dichiarazione() == 0) {
			String chi = accesso.tavolo.partita.giocatori().get(mano.dichiarante()).nome();
			aggiungiEvento(accesso.tavolo, "Tocca di nuovo a " + chi);
		}
		dopoLaMossa(accesso.tavolo);
		return annuncia(accesso);
	}

	/** Nel proprio turno si butta una scala che parte dalla carta scelta. */
	public synchronized StatoTavolo giocaStoppone(String codice, String sessioneId, int indice) {
		Accesso accesso = accessoStoppone(codice, sessioneId);
		Partita partita = accesso.tavolo.partita;
		String nome = partita.giocatori().get(accesso.indice()).nome();
		int quante = partita.stoppone().carteDi(accesso.indice()).size();
		partita.giocaStoppone(accesso.indice(), indice);
		int rimaste = partita.stoppone().carteDi(accesso.indice()).size();
		aggiungiEvento(accesso.tavolo,
				"Lo Stoppone · " + nome + " butta " + (quante - rimaste) + " carte");
		dopoLaMossa(accesso.tavolo);
		return annuncia(accesso);
	}

	public synchronized StatoTavolo passaStoppone(String codice, String sessioneId) {
		Accesso accesso = accessoStoppone(codice, sessioneId);
		Partita partita = accesso.tavolo.partita;
		partita.passaStoppone(accesso.indice());
		aggiungiEvento(accesso.tavolo, "Lo Stoppone · " + partita.giocatori().get(accesso.indice()).nome() + " passa");
		dopoLaMossa(accesso.tavolo);
		return annuncia(accesso);
	}

	/**
	 * Piantare il giro: chiunque puo' chiederlo. La mano in corso si chiude con
	 * tutti i suoi turni e solo dopo la partita finisce, cosi' nessuno resta
	 * senza l'ultima giocata.
	 */
	public synchronized StatoTavolo piantaGiro(String codice, String sessioneId) {
		Accesso accesso = accedi(codice, sessioneId);
		Partita partita = accesso.tavolo.partita;
		if (partita.finita()) {
			throw new IllegalStateException("la partita e' finita");
		}
		boolean eraChiusa = partita.mano().chiusa();
		if (!partita.giroPiantato()) {
			partita.piantaGiro();
			aggiungiEvento(accesso.tavolo, "Giro piantato · si chiude la mano " + partita.numeroMano()
					+ " e poi la partita finisce");
		}
		if (eraChiusa) {
			// La mano era gia' chiusa: si chiude subito la partita.
			partita.prossimaMano();
		} else {
			// Se il turno e' dei bot la mano va avanti lo stesso, senza aspettare
			// un'altra mossa di chi e' seduto.
			giocaBot(accesso.tavolo);
			if (partita.mano().chiusa()) {
				aggiungiEvento(accesso.tavolo, esitoMano(accesso.tavolo));
			}
		}
		if (partita.finita()) {
			aggiungiEsitoPartita(accesso.tavolo, partita);
		}
		return annuncia(accesso);
	}

	public synchronized StatoTavolo prossimaMano(String codice, String sessioneId) {
		Accesso accesso = accedi(codice, sessioneId);
		Partita partita = accesso.tavolo.partita;
		if (!accesso.sessione().creatore() && partita.cartaro() != accesso.indice()) {
			throw new IllegalStateException("la prossima mano la chiama il cartaro o chi crea la lobby");
		}
		if (partita.finita()) {
			return statoPer(accesso);
		}
		if (!partita.mano().chiusa()) {
			throw new IllegalStateException("la mano " + partita.numeroMano() + " e' ancora aperta");
		}
		partita.prossimaMano();
		if (partita.stoppone() != null) {
			Stoppone stoppone = partita.stoppone();
			aggiungiEvento(accesso.tavolo,
					"Lo Stoppone · apre " + partita.giocatori().get(stoppone.turno()).nome());
			for (int eliminato : stoppone.eliminati()) {
				aggiungiEvento(accesso.tavolo, "Lo Stoppone · " + partita.giocatori().get(eliminato).nome()
						+ " eliminato: tre 2");
			}
			giocaBot(accesso.tavolo);
			if (partita.stoppone().finito()) {
				aggiungiEvento(accesso.tavolo, esitoStoppone(accesso.tavolo));
			}
			return annuncia(accesso);
		}
		if (partita.finita()) {
			aggiungiEsitoPartita(accesso.tavolo, partita);
			return annuncia(accesso);
		}
		aggiungiEvento(accesso.tavolo,
				"Mano " + partita.numeroMano() + " · cartaro " + partita.giocatori().get(partita.cartaro()).nome());
		annunciaPuntino(accesso.tavolo);
		giocaBot(accesso.tavolo);
		if (partita.mano().chiusa()) {
			aggiungiEvento(accesso.tavolo, esitoMano(accesso.tavolo));
		}
		return annuncia(accesso);
	}

	public synchronized StatoTavolo nuovaPartita(String codice, String sessioneId) {
		Accesso accesso = accedi(codice, sessioneId);
		if (!accesso.sessione().creatore()) {
			throw new IllegalStateException("solo chi crea la lobby puo' ricominciare");
		}
		if (!accesso.tavolo.partita.finita()) {
			throw new IllegalStateException("la partita non e' finita: non si puo' ricominciare");
		}
		PartitaTavolo tavolo = accesso.tavolo;
		tavolo.partita = tavolo.nuovaPartita();
		tavolo.eventi.clear();
		tavolo.fichesInVista.clear();
		aggiungiEvento(tavolo, "Carte distribuite · " + tavolo.partita.maniTotali() + " mani");
		giocaBot(tavolo);
		if (tavolo.partita.mano().chiusa()) {
			aggiungiEvento(tavolo, esitoMano(tavolo));
		}
		return annuncia(accesso);
	}

	/**
	 * Lo stato per chi ha mosso, annunciato alla stanza: REST e socket passano
	 * entrambi di qui, quindi ogni mossa riuscita arriva a tutti i presenti.
	 */
	private StatoTavolo annuncia(Accesso accesso) {
		annunciaEvento(accesso.tavolo);
		return statoPer(accesso);
	}

	private void annunciaEvento(PartitaTavolo tavolo) {
		aggiornaAttesa(tavolo, orologio.getAsLong());
		eventi.publishEvent(new StatoTavoloCambiato(tavolo.codice));
	}

	/** Il nome di chi ha mosso: il registro condiviso lo dice per tutti. */
	private static String chiHaMosso(Accesso accesso) {
		return accesso.tavolo.partita.giocatori().get(accesso.indice()).nome();
	}

	private void dopoLaMossa(PartitaTavolo tavolo) {
		Partita partita = tavolo.partita;
		if (partita.stoppone() != null) {
			if (!partita.stoppone().finito()) {
				giocaBot(tavolo);
			}
			if (partita.stoppone().finito()) {
				aggiungiEvento(tavolo, esitoStoppone(tavolo));
			}
			return;
		}
		if (!partita.mano().chiusa()) {
			giocaBot(tavolo);
		}
		if (partita.mano().chiusa()) {
			aggiungiEvento(tavolo, esitoMano(tavolo));
		}
		// Con il giro piantato la partita finisce qui, senza un'altra chiamata.
		if (partita.finita()) {
			aggiungiEsitoPartita(tavolo, partita);
		}
	}

	/** Il turno e' scaduto: il server gioca al posto di chi non c'e'. */
	private void mossaScaduta(PartitaTavolo tavolo, int indice) {
		Partita partita = tavolo.partita;
		String nome = partita.giocatori().get(indice).nome();
		if (partita.stoppone() != null) {
			partita.passaStoppone(indice);
			aggiungiEvento(tavolo, "Lo Stoppone · " + nome + " passa · tempo scaduto");
		} else {
			Mano mano = partita.mano();
			if (mano.inDichiarazione() && mano.dichiarazione() == 0) {
				// Chi non parla dice il vero: e' la mossa che non puo' mai essere un bluff.
				int punti = Punteggio.calcola(mano.carteDi(indice));
				partita.dichiara(indice, punti);
				aggiungiEvento(tavolo, nome + " dichiara " + punti + " · tempo scaduto");
			} else if (mano.inDichiarazione()) {
				partita.accetta(indice);
				aggiungiEvento(tavolo, nome + " accetta · tempo scaduto");
			} else {
				partita.passa();
				aggiungiEvento(tavolo, nome + " passa · tempo scaduto");
			}
		}
		dopoLaMossa(tavolo);
		annunciaEvento(tavolo);
	}

	/**
	 * Chi deve muovere adesso, se e' un umano, con la sua firma. La firma dice la
	 * mano, il giocatore e quante mosse sono gia' state giocate: cosi' un secondo
	 * turno dello stesso giocatore nella stessa mano parte sempre con il tempo
	 * pieno, mentre la sola lettura dello stato non rimanda mai la scadenza.
	 * Non dice quando scade: la scadenza nasce solo qui in {@link #aggiornaAttesa}.
	 */
	private Turno turnoDi(PartitaTavolo tavolo) {
		Partita partita = tavolo.partita;
		if (partita.finita()) {
			return null;
		}
		int indice;
		String firma;
		if (partita.stoppone() != null) {
			Stoppone stoppone = partita.stoppone();
			if (stoppone.finito()) {
				return null;
			}
			indice = stoppone.turno();
			firma = "stoppone:" + indice + ":" + stoppone.mosse();
		} else {
			Mano mano = partita.mano();
			if (mano.chiusa()) {
				return null;
			}
			if (mano.inDichiarazione() && mano.dichiarazione() == 0) {
				indice = mano.dichiarante();
				firma = "dichiara:" + mano.numero() + ":" + indice + ":" + mano.mosse();
			} else if (mano.inDichiarazione()) {
				indice = primoRisponditore(mano);
				firma = "risponde:" + mano.numero() + ":" + indice + ":" + mano.mosse();
			} else {
				indice = mano.giocatoreDiTurno();
				firma = "puntata:" + mano.numero() + ":" + indice + ":" + mano.mosse();
			}
		}
		if (indice < 0 || indice >= tavolo.posti.size() || tavolo.posti.get(indice).bot()) {
			return null;
		}
		return new Turno(indice, firma);
	}

	/** Il primo che deve rispondere alla dichiarazione, o -1 se hanno risposto tutti. */
	private static int primoRisponditore(Mano mano) {
		for (int giocatore : mano.attivi()) {
			if (giocatore != mano.dichiarante() && !mano.accettato().contains(giocatore)) {
				return giocatore;
			}
		}
		return -1;
	}

	private void aggiornaAttesa(PartitaTavolo tavolo, long adesso) {
		Turno turno = turnoDi(tavolo);
		if (turno == null) {
			attese.remove(tavolo.codice);
			return;
		}
		Attesa prima = attese.get(tavolo.codice);
		if (prima == null || !prima.firma().equals(turno.firma())) {
			attese.put(tavolo.codice,
					new Attesa(turno.indice(), turno.firma(), adesso + secondiTurno * 1000L));
		}
	}

	/**
	 * L'esito finale si annuncia una volta sola: chi chiede di nuovo la fine della
	 * partita non deve ritrovarselo due volte negli eventi.
	 */
	private void aggiungiEsitoPartita(PartitaTavolo tavolo, Partita partita) {
		if (!tavolo.eventi.isEmpty() && tavolo.eventi.getFirst().startsWith("Partita finita")) {
			return;
		}
		aggiungiEvento(tavolo, esitoPartita(partita));
	}

	private static String esitoPartita(Partita partita) {
		Giocatore primo = partita.giocatori().get(partita.classifica().getFirst());
		return "Partita finita · vince " + primo.nome() + " con " + primo.punteggio() + " "
				+ quantitaPunti(primo.punteggio());
	}

	private Accesso accedi(String codice, String sessioneId) {
		Sessione sessione = sessioni.richiesta(sessioneId);
		String stanza = chiave(codice);
		if (!sessione.codiceStanza().equals(stanza)) {
			throw new IllegalStateException("non sei seduto nella stanza " + stanza);
		}
		PartitaTavolo tavolo = tavoli.get(stanza);
		if (tavolo == null) {
			throw new IllegalStateException("la stanza " + stanza + " non ha una partita avviata");
		}
		return new Accesso(tavolo, sessione, tavolo.indiceDi(sessione.id()));
	}

	private static String chiave(String codice) {
		return codice == null ? "" : codice.toUpperCase(Locale.ROOT);
	}

	private Accesso accessoStoppone(String codice, String sessioneId) {
		Accesso accesso = accedi(codice, sessioneId);
		Partita partita = accesso.tavolo.partita;
		if (partita.stoppone() == null || partita.stoppone().finito() || partita.finita()) {
			throw new IllegalStateException("lo stoppone non e' aperto");
		}
		if (partita.stoppone().turno() != accesso.indice()) {
			throw new IllegalStateException("non e' il tuo turno");
		}
		return accesso;
	}

	private Accesso accessoInDichiarazione(String codice, String sessioneId) {
		Accesso accesso = accedi(codice, sessioneId);
		if (accesso.tavolo.partita.finita()) {
			throw new IllegalStateException("la partita e' finita: comincia una nuova partita");
		}
		if (!accesso.tavolo.partita.mano().inDichiarazione()) {
			throw new IllegalStateException("non c'e' una dichiarazione aperta");
		}
		return accesso;
	}

	private Accesso accessoDiTurno(String codice, String sessioneId) {
		Accesso accesso = accedi(codice, sessioneId);
		if (accesso.tavolo.partita.finita()) {
			throw new IllegalStateException("la partita e' finita: comincia una nuova partita");
		}
		if (accesso.tavolo.partita.mano().chiusa()) {
			throw new IllegalStateException("la mano e' chiusa: passa alla prossima");
		}
		if (accesso.tavolo.partita.mano().giocatoreDiTurno() != accesso.indice()) {
			throw new IllegalStateException("non e' il tuo turno");
		}
		return accesso;
	}

	private void giocaBot(PartitaTavolo tavolo) {
		int guardia = 0;
		while (!tavolo.partita.finita() && guardia++ < 300) {
			if (tavolo.partita.stoppone() != null) {
				if (!stopponeBot(tavolo)) {
					return;
				}
				continue;
			}
			Mano mano = tavolo.partita.mano();
			if (mano.chiusa()) {
				return;
			}
			if (mano.inDichiarazione()) {
				if (!dichiarazioneBot(tavolo, mano)) {
					return;
				}
				continue;
			}
			if (!tavolo.posti.get(mano.giocatoreDiTurno()).bot()) {
				return;
			}
			mossaBot(tavolo, mano.giocatoreDiTurno());
		}
	}

	/** I bot giocano lo Stoppone da soli: scelgono la scala piu' lunga. */
	private boolean stopponeBot(PartitaTavolo tavolo) {
		Stoppone stoppone = tavolo.partita.stoppone();
		if (stoppone == null || stoppone.finito()) {
			return false;
		}
		int giocatore = stoppone.turno();
		if (giocatore < 0 || !tavolo.posti.get(giocatore).bot()) {
			return false;
		}
		String nome = tavolo.partita.giocatori().get(giocatore).nome();
		int scelta = sceltaStoppone(stoppone, giocatore);
		if (scelta < 0) {
			tavolo.partita.passaStoppone(giocatore);
			aggiungiEvento(tavolo, "Lo Stoppone · " + nome + " passa");
		} else {
			int prima = stoppone.carteDi(giocatore).size();
			tavolo.partita.giocaStoppone(giocatore, scelta);
			int dopo = tavolo.partita.stoppone().carteDi(giocatore).size();
			aggiungiEvento(tavolo, "Lo Stoppone · " + nome + " butta " + (prima - dopo) + " carte");
		}
		return true;
	}

	private int sceltaStoppone(Stoppone stoppone, int giocatore) {
		List<Carta> mano = stoppone.carteDi(giocatore);
		int migliore = -1;
		int lunghezza = 0;
		for (int i = 0; i < mano.size(); i++) {
			if (!stoppone.ammessa(mano.get(i))) {
				continue;
			}
			int quanti = lunghezzaScala(mano, i);
			if (quanti > lunghezza) {
				lunghezza = quanti;
				migliore = i;
			}
		}
		return migliore;
	}

	private int lunghezzaScala(List<Carta> mano, int partenza) {
		int corrente = mano.get(partenza).valore().ordine();
		int quanti = 1;
		boolean[] usate = new boolean[mano.size()];
		usate[partenza] = true;
		while (corrente < Valore.RE.ordine()) {
			int trovato = -1;
			for (int i = 0; i < mano.size(); i++) {
				if (!usate[i] && mano.get(i).valore().ordine() == corrente + 1) {
					trovato = i;
					break;
				}
			}
			if (trovato < 0) {
				break;
			}
			usate[trovato] = true;
			corrente++;
			quanti++;
		}
		return quanti;
	}

	private String esitoStoppone(PartitaTavolo tavolo) {
		Stoppone stoppone = tavolo.partita.stoppone();
		Giocatore vincitore = tavolo.partita.giocatori().get(stoppone.vincitore());
		int gettoni = stoppone.pagamenti().values().stream().mapToInt(Integer::intValue).sum();
		return "Lo Stoppone · vince " + vincitore.nome() + " con " + gettoni
				+ (gettoni == 1 ? " gettone" : " gettoni");
	}

	/**
	 * I bot dichiarano e rispondono da soli; se tocca a un umano la partita si
	 * ferma e aspetta la sua mossa.
	 */
	private boolean dichiarazioneBot(PartitaTavolo tavolo, Mano mano) {
		if (mano.dichiarazione() == 0) {
			int chi = mano.dichiarante();
			if (chi < 0 || !tavolo.posti.get(chi).bot()) {
				return false;
			}
			int reali = Punteggio.calcola(mano.carteDi(chi));
			int detti = mano.bluffRimasti() == 0 ? reali
					: Math.max(1, Math.min(reali + tavolo.random.nextInt(3), Mano.TETTO_DICHIARAZIONE));
			tavolo.partita.dichiara(chi, detti);
			aggiungiEvento(tavolo, tavolo.partita.giocatori().get(chi).nome() + " dichiara " + detti);
			return true;
		}
		for (int giocatore : mano.attivi()) {
			if (giocatore == mano.dichiarante() || mano.accettato().contains(giocatore)
					|| !tavolo.posti.get(giocatore).bot()) {
				continue;
			}
			String nome = tavolo.partita.giocatori().get(giocatore).nome();
			int reali = Punteggio.calcola(mano.carteDi(giocatore));
			if (reali >= mano.dichiarazione()) {
				tavolo.partita.contesta(giocatore);
				aggiungiEvento(tavolo, nome + " contesta");
			} else {
				tavolo.partita.accetta(giocatore);
				aggiungiEvento(tavolo, nome + " accetta");
			}
			return true;
		}
		return false;
	}

	private void mossaBot(PartitaTavolo tavolo, int indice) {
		Mano mano = tavolo.partita.mano();
		String nome = tavolo.partita.giocatori().get(indice).nome();
		int massima = mano.puntataMassima();
		int gia = mano.puntate().getOrDefault(indice, 0);

		if (massima == 0) {
			if (tavolo.random.nextInt(100) < 20) {
				tavolo.partita.passa();
				aggiungiEvento(tavolo, nome + " passa");
				return;
			}
			int gettoni = 1 + tavolo.random.nextInt(3);
			tavolo.partita.punta(gettoni);
			aggiungiEvento(tavolo, nome + " punta " + gettoni);
			return;
		}

		int scelta = tavolo.random.nextInt(100);
		if (scelta < 20) {
			tavolo.partita.passa();
			aggiungiEvento(tavolo, nome + " passa");
			return;
		}
		if (scelta < 85 || massima >= Mano.TETTO_PUNTATA || gia >= massima) {
			tavolo.partita.vedo();
			aggiungiEvento(tavolo, nome + " vede");
			return;
		}
		int gettoni = Math.min(massima + 1 + tavolo.random.nextInt(2), Mano.TETTO_PUNTATA);
		tavolo.partita.punta(gettoni);
		aggiungiEvento(tavolo, nome + " rilancia a " + gettoni);
	}

	private static String quantitaPunti(int punti) {
		return punti == 1 ? "punto" : "punti";
	}

	private String esitoMano(PartitaTavolo tavolo) {
		Mano mano = tavolo.partita.mano();
		String esito;
		if (mano.senzaPuntate()) {
			esito = "Mano " + mano.numero() + ": nessuno ha puntato, 1 gettone al cartaro";
		} else {
			String vincitore = tavolo.partita.giocatori().get(mano.vincitori().getFirst()).nome();
			esito = "Mano " + mano.numero() + ": vince " + vincitore;
		}
		if (mano.puntino() > 0 && mano.vincitorePuntino() >= 0) {
			esito += " · puntino a " + tavolo.partita.giocatori().get(mano.vincitorePuntino()).nome()
					+ " con " + mano.puntiPuntino();
		}
		return esito;
	}

	private StatoTavolo statoPer(Accesso accesso) {
		PartitaTavolo tavolo = accesso.tavolo;
		int indice = accesso.indice();
		Partita partita = tavolo.partita;
		Mano mano = partita.mano();
		List<GiocatoreTavolo> giocatori = new ArrayList<>();
		for (int i = 0; i < partita.giocatori().size(); i++) {
			Giocatore giocatore = partita.giocatori().get(i);
			boolean sonoIo = i == indice;
			PostoTavolo posto = tavolo.posti.get(i);
			// "fichesInVista" e' la scelta del giocatore, non il fatto che io le veda:
			// le mie le vedo sempre, gli altri le vedono solo se le mostro.
			boolean fichesInVista = posto.bot()
					|| (posto.sessioneId() != null && tavolo.fichesInVista.contains(posto.sessioneId()));
			// I cambi seguono la stessa scelta delle fiches: chi le copre non li mostra.
			giocatori.add(new GiocatoreTavolo(i, giocatore.nome(),
					sonoIo || fichesInVista ? giocatore.fiches() : -1, giocatore.debito(),
					mano.puntate().getOrDefault(i, 0), mano.attivi().contains(i),
					!mano.chiusa() && mano.giocatoreDiTurno() == i, posto.bot(), mano.carteDi(i).size(),
					sonoIo ? carte(mano.carteDi(i)) : List.of(), fichesInVista,
					sonoIo || fichesInVista ? giocatore.cambi() : -1));
		}

		Stoppone stoppone = partita.stoppone();
		StopponeTavolo stopponeTavolo = null;
		if (stoppone != null) {
			List<StopponeTavolo.GiocatoreStoppone> righe = new ArrayList<>();
			for (int i = 0; i < partita.giocatori().size(); i++) {
				righe.add(new StopponeTavolo.GiocatoreStoppone(i, partita.giocatori().get(i).nome(),
						stoppone.rimaste(i), stoppone.eliminati().contains(i)));
			}
			List<StopponeTavolo.VoceStoppone> pagamenti = new ArrayList<>();
			for (int i = 0; i < partita.giocatori().size(); i++) {
				int gettoni = stoppone.pagamenti().getOrDefault(i, 0);
				if (gettoni > 0) {
					pagamenti.add(new StopponeTavolo.VoceStoppone(i, partita.giocatori().get(i).nome(), gettoni));
				}
			}
			stopponeTavolo = new StopponeTavolo(stoppone.finito(), stoppone.turno(),
					partita.giocatori().get(stoppone.turno()).nome(), stoppone.apertura(), stoppone.richiesto(),
					!stoppone.finito() && stoppone.turno() == indice, carte(stoppone.carteDi(indice)),
					carte(stoppone.ultimeGiocate()), List.copyOf(righe),
					stoppone.vincitore() >= 0 ? partita.giocatori().get(stoppone.vincitore()).nome() : "",
					List.copyOf(pagamenti));
		}

		int puntiVincenti = mano.chiusa() && !mano.senzaPuntate()
				? Punteggio.calcola(mano.carteVincenti())
				: 0;
		String dichiarante = mano.dichiarante() >= 0 ? partita.giocatori().get(mano.dichiarante()).nome() : "";
		String vincitorePuntino = mano.vincitorePuntino() >= 0
				? partita.giocatori().get(mano.vincitorePuntino()).nome()
				: "";
		ManoTavolo manoTavolo = new ManoTavolo(mano.numero(), partita.maniTotali(),
				partita.giocatori().get(mano.cartaro()).nome(), partita.piatto(), mano.puntataMassima(), mano.chiusa(),
				mano.senzaPuntate(),
				mano.vincitori().stream().map(i -> partita.giocatori().get(i).nome()).toList(),
				carte(mano.carteVincenti()), dichiarante, puntiVincenti, mano.inDichiarazione(), mano.dichiarazione(),
				mano.esitoDichiarazione(), mano.bluffRimasti(), mano.puntino(), mano.puntiPuntino(), vincitorePuntino,
				mano.vociPuntino());

		boolean toccaATe = stoppone != null
				? !stoppone.finito() && stoppone.turno() == indice
				: !partita.finita() && !mano.chiusa() && !mano.inDichiarazione()
						&& mano.giocatoreDiTurno() == indice;
		boolean puoiDichiarare = mano.inDichiarazione() && mano.dichiarazione() == 0 && mano.dichiarante() == indice;
		boolean puoiRispondere = mano.inDichiarazione() && mano.dichiarazione() > 0 && mano.dichiarante() != indice
				&& mano.attivi().contains(indice) && !mano.accettato().contains(indice);
		// non si contesta per finta: serve almeno il punto dichiarato in mano
		boolean puoiContestare = puoiRispondere
				&& Punteggio.calcola(mano.carteDi(indice)) >= mano.dichiarazione();

		// Il tetto e' dieci gettoni: con la puntata massima a dieci non esiste un
		// "undici", quindi la minima resta dieci e si puo' solo vedere o passare.
		int puntataMinima = Math.min(mano.puntataMassima() + 1, Mano.TETTO_PUNTATA);

		// La mano chiusa la manda avanti il cartaro; chi crea la lobby puo' sempre.
		boolean creatore = accesso.sessione().creatore();
		boolean puoiProssimaMano = creatore || partita.cartaro() == indice;

		return new StatoTavolo(indice, tavolo.posti.get(indice).nome(), giocatori, manoTavolo, toccaATe,
				partita.finita(), List.copyOf(tavolo.eventi), puntataMinima, Mano.TETTO_PUNTATA,
				puoiDichiarare, puoiRispondere, puoiContestare, Punteggio.calcola(mano.carteDi(indice)),
				classifica(partita), creatore, puoiProssimaMano, partita.stopponePrevisto(), stopponeTavolo,
				partita.giroPiantato());
	}

	/** Classifica di fine partita, nell'ordine ufficiale del motore. */
	private static List<ClassificaTavolo> classifica(Partita partita) {
		if (!partita.finita()) {
			return List.of();
		}
		List<Integer> ordine = partita.classifica();
		List<ClassificaTavolo> righe = new ArrayList<>(ordine.size());
		for (int posizione = 0; posizione < ordine.size(); posizione++) {
			int i = ordine.get(posizione);
			Giocatore giocatore = partita.giocatori().get(i);
			righe.add(new ClassificaTavolo(posizione + 1, i, giocatore.nome(), giocatore.punteggio(),
					giocatore.fiches(), giocatore.debito(), giocatore.cambi()));
		}
		return List.copyOf(righe);
	}

	private static List<CartaTavolo> carte(List<it.stoppa.backend.game.Carta> carte) {
		return carte.stream().map(CartaTavolo::da).toList();
	}

	private void annunciaPuntino(PartitaTavolo tavolo) {
		Mano mano = tavolo.partita.mano();
		if (mano.puntino() > 0) {
			aggiungiEvento(tavolo, "Puntino · " + mano.puntino() + " gettoni in palio");
		}
	}

	private void aggiungiEvento(PartitaTavolo tavolo, String testo) {
		tavolo.eventi.addFirst(testo);
		while (tavolo.eventi.size() > PartitaTavolo.MAX_EVENTI) {
			tavolo.eventi.removeLast();
		}
	}

	private static String escape(String testo) {
		StringBuilder pulito = new StringBuilder(testo.length());
		for (char carattere : testo.toCharArray()) {
			switch (carattere) {
				case '<' -> pulito.append("&lt;");
				case '>' -> pulito.append("&gt;");
				case '&' -> pulito.append("&amp;");
				case '"' -> pulito.append("&quot;");
				default -> pulito.append(carattere);
			}
		}
		return pulito.toString();
	}

	private record Accesso(PartitaTavolo tavolo, Sessione sessione, int indice) {
	}

	/** Chi aspetta di muovere e quando scade il suo turno. */
	private record Attesa(int indice, String firma, long scadenza) {
	}

	/** Chi deve muovere adesso e la sua firma: ancora senza scadenza. */
	private record Turno(int indice, String firma) {
	}

}
