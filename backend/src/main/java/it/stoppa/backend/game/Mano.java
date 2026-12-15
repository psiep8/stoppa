package it.stoppa.backend.game;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Una mano di gioco: le carte di ognuno (al massimo tre) e il giro di puntate.
 *
 * Regole del giro: il cartaro e' l'ultimo del giro, come riceve per ultimo,
 * e si gira in senso orario dal giocatore alla sua sinistra. Si puo' passare
 * (si esce dalla mano perdendo quello che si e' gia' messo), vedere (pareggiare
 * la puntata piu' alta) o puntare di piu'. Le puntate si chiudono quando tutti
 * quelli rimasti in gioco hanno messo lo stesso numero di fiches, oppure
 * quando ne resta uno solo. Il massimo per puntata e' di dieci fiches.
 *
 * Quando tutti hanno due carte, ognuno paga subito una fiche nel puntino, un
 * piatto a parte che alla chiusura va a chi ha il punto piu' alto.
 *
 * La stoppa finale e' una mano speciale ({@code finale}): si gioca con tutte
 * le carte raccolte, si punta e si dichiara come nelle altre mani, ma chi
 * vince prende tutte le fiches puntate e tutto il piatto rimasto.
 */
public final class Mano {

	public static final int TETTO_PUNTATA = 10;

	/** Il massimo che si puo' dichiarare a voce: il punto piu' alto possibile. */
	public static final int TETTO_DICHIARAZIONE = Punteggio.MASSIMO;

	/** Quante volte si puo' bluffare e farsi accettare: poi si dice la verita'. */
	public static final int TETTO_BLUFF = 3;

	public enum Fase {
		PUNTATE, DICHIARAZIONE, CHIUSA
	}

	private final int numero;

	private final int cartaro;

	private final List<Giocatore> giocatori;

	private final List<List<Carta>> carte;

	private final List<Integer> ordine;

	private final Set<Integer> attivi = new LinkedHashSet<>();

	private final Map<Integer, Integer> puntate = new LinkedHashMap<>();

	private final List<Integer> ordinePuntate = new ArrayList<>();

	private int indiceTurno;

	private int puntataMassima;

	private Fase fase = Fase.PUNTATE;

	/** Chi apre le dichiarazioni: l'ultimo rilancio rimasto in gioco. */
	private int dichiarante = -1;

	/** Quanto ha dichiarato: zero finche' non parla. */
	private int dichiarazione;

	/** Chi ha accettato la dichiarazione senza contestarla. */
	private final Set<Integer> accettato = new LinkedHashSet<>();

	/** Risposte date alla dichiarazione, in ordine: chi accetta dice "sei buono". */
	private List<VocePuntino> risposte = List.of();

	/** Bluff accettati da tutti in questa mano: oltre il tetto si dice il vero. */
	private int bluff;

	/** Come e' finita la dichiarazione: accettata, buono, buono-di-mano, non-sei-buono. */
	private String esito = "";

	private boolean senzaPuntate;

	private List<Integer> vincitori = List.of();

	private List<Carta> carteVincenti = List.of();

	/** Quante mosse sono state giocate in questa mano: distingue un turno dall'altro. */
	private int mosse;

	/** Il puntino delle mani a due carte: una fiche a testa in un piatto a parte. */
	private final int puntino;

	private int vincitorePuntino = -1;

	private int puntiPuntino;

	private List<VocePuntino> vociPuntino = List.of();

	/** Vera per la stoppa finale: tutte le carte raccolte, tutto il piatto al vincitore. */
	private final boolean finale;

	public Mano(int numero, int cartaro, List<Giocatore> giocatori, List<List<Carta>> carte) {
		this(numero, cartaro, giocatori, carte, false);
	}

	public Mano(int numero, int cartaro, List<Giocatore> giocatori, List<List<Carta>> carte, boolean finale) {
		if (giocatori.size() < 2) {
			throw new IllegalArgumentException("servono almeno due giocatori");
		}
		if (giocatori.size() != carte.size()) {
			throw new IllegalArgumentException("carte non allineate ai giocatori");
		}
		this.numero = numero;
		this.giocatori = List.copyOf(giocatori);
		this.cartaro = Math.floorMod(cartaro, giocatori.size());
		this.carte = carte.stream().map(List::copyOf).toList();
		this.ordine = new ArrayList<>(giocatori.size());
		// Il cartaro e' l'ultimo a parlare, come riceve le carte per ultimo:
		// il giro parte dal giocatore alla sua sinistra e torna da lui.
		for (int i = 0; i < giocatori.size(); i++) {
			this.ordine.add((this.cartaro + 1 + i) % giocatori.size());
		}
		this.attivi.addAll(ordine);
		boolean dueCarteATesta = !finale && !this.carte.isEmpty() && this.carte.stream().allMatch(riga -> riga.size() == 2);
		this.puntino = dueCarteATesta ? giocatori.size() : 0;
		this.finale = finale;
		if (this.puntino > 0) {
			this.giocatori.forEach(giocatore -> giocatore.scalaFiches(1));
			// Il puntino non e' una mano a puntate: si passa subito alle
			// dichiarazioni vere, in ordine, senza bluff e senza contestazioni.
			this.fase = Fase.DICHIARAZIONE;
			this.dichiarante = ordine.getFirst();
		}
	}

	/**
	 * Ricostruisce una mano da uno stato salvato: qui non si paga niente, perche'
	 * il puntino della mano e' gia' stato pagato prima del salvataggio.
	 */
	private Mano(Stato stato, List<Giocatore> giocatori) {
		this.numero = stato.numero();
		this.cartaro = stato.cartaro();
		this.giocatori = List.copyOf(giocatori);
		this.carte = stato.carte().stream().map(List::copyOf).toList();
		this.ordine = List.copyOf(stato.ordine());
		this.attivi.addAll(stato.attivi());
		this.puntate.putAll(stato.puntate());
		this.ordinePuntate.addAll(stato.ordinePuntate());
		this.indiceTurno = stato.indiceTurno();
		this.puntataMassima = stato.puntataMassima();
		this.fase = stato.fase();
		this.dichiarante = stato.dichiarante();
		this.dichiarazione = stato.dichiarazione();
		this.accettato.addAll(stato.accettato());
		this.risposte = List.copyOf(stato.risposte());
		this.bluff = stato.bluff();
		this.mosse = stato.mosse();
		this.esito = stato.esito();
		this.senzaPuntate = stato.senzaPuntate();
		this.vincitori = List.copyOf(stato.vincitori());
		this.carteVincenti = List.copyOf(stato.carteVincenti());
		this.puntino = stato.puntino();
		this.vincitorePuntino = stato.vincitorePuntino();
		this.puntiPuntino = stato.puntiPuntino();
		this.vociPuntino = List.copyOf(stato.vociPuntino());
		this.finale = stato.finale() != null && stato.finale();
		// Un salvataggio del vecchio puntino a puntate riprende come dichiarazioni.
		if (this.puntino > 0 && this.fase == Fase.PUNTATE) {
			this.fase = Fase.DICHIARAZIONE;
			this.dichiarante = ordine.getFirst();
		}
	}

	/** I dati di una mano, per il salvataggio su file. */
	public record Stato(int numero, int cartaro, List<List<Carta>> carte, List<Integer> ordine,
			List<Integer> attivi, Map<Integer, Integer> puntate, List<Integer> ordinePuntate, int indiceTurno,
			int puntataMassima, Fase fase, int dichiarante, int dichiarazione, List<Integer> accettato, int bluff,
			String esito, Integer mosse, boolean senzaPuntate, List<Integer> vincitori, List<Carta> carteVincenti, int puntino,
			int vincitorePuntino, int puntiPuntino, List<VocePuntino> vociPuntino, List<VocePuntino> risposte, Boolean finale) {

		/**
		 * Nei salvataggi fatti prima del turno a tempo il campo {@code mosse} non
		 * esiste: parte da zero, cosi' la vecchia partita si carica ancora. Stesso
		 * discorso per le risposte alla dichiarazione e per la stoppa finale.
		 */
		public Stato {
			mosse = mosse == null ? 0 : mosse;
			risposte = risposte == null ? List.of() : risposte;
			finale = finale != null && finale;
		}
	}

	public Stato salva() {
		return new Stato(numero, cartaro, carte, ordine, List.copyOf(attivi), puntate, ordinePuntate, indiceTurno,
				puntataMassima, fase, dichiarante, dichiarazione, List.copyOf(accettato), bluff, esito, mosse, senzaPuntate,
				vincitori, carteVincenti, puntino, vincitorePuntino, puntiPuntino, vociPuntino, risposte, finale);
	}

	public static Mano da(Stato stato, List<Giocatore> giocatori) {
		return new Mano(stato, giocatori);
	}

	public int numero() {
		return numero;
	}

	public int cartaro() {
		return cartaro;
	}

	public Fase fase() {
		return fase;
	}

	public boolean chiusa() {
		return fase == Fase.CHIUSA;
	}

	public boolean senzaPuntate() {
		return senzaPuntate;
	}

	public List<Integer> vincitori() {
		return vincitori;
	}

	public List<Carta> carteVincenti() {
		return carteVincenti;
	}

	public int puntino() {
		return puntino;
	}

	public int vincitorePuntino() {
		return vincitorePuntino;
	}

	public int puntiPuntino() {
		return puntiPuntino;
	}

	public List<VocePuntino> vociPuntino() {
		return vociPuntino;
	}

	/** Vera per la mano di stoppa finale, giocata con le carte raccolte. */
	public boolean finale() {
		return finale;
	}

	public List<Carta> carteDi(int giocatore) {
		return carte.get(giocatore);
	}

	public Map<Integer, Integer> puntate() {
		return Map.copyOf(puntate);
	}

	public int totalePuntate() {
		return puntate.values().stream().mapToInt(Integer::intValue).sum();
	}

	public int puntataMassima() {
		return puntataMassima;
	}

	/** Chi ha puntato, in ordine: serve a sapere chi parla per primo a fine mano. */
	public List<Integer> ordinePuntate() {
		return List.copyOf(ordinePuntate);
	}

	public Set<Integer> attivi() {
		return Set.copyOf(attivi);
	}

	public int giocatoreDiTurno() {
		return ordine.get(indiceTurno);
	}

	public boolean inDichiarazione() {
		return fase == Fase.DICHIARAZIONE;
	}

	public int dichiarante() {
		return dichiarante;
	}

	public int dichiarazione() {
		return dichiarazione;
	}

	public String esitoDichiarazione() {
		return esito;
	}

	public Set<Integer> accettato() {
		return Set.copyOf(accettato);
	}

	/** Le risposte alla dichiarazione gia' date, in ordine: «sei buono» per chi accetta. */
	public List<VocePuntino> risposte() {
		return risposte;
	}

	public int bluffFatti() {
		return bluff;
	}

	/** Quante mosse sono state giocate: col numero della mano dice se inizia un turno nuovo. */
	public int mosse() {
		return mosse;
	}

	public int bluffRimasti() {
		return TETTO_BLUFF - bluff;
	}

	/**
	 * Le puntate sono chiuse: si passa alle dichiarazioni. Parla l'ultimo che ha
	 * rialzato ed e' ancora in mano, altrimenti chi ha chiamato per primo.
	 */
	private void apriDichiarazione() {
		fase = Fase.DICHIARAZIONE;
		dichiarazione = 0;
		accettato.clear();
		risposte = List.of();
		bluff = 0;
		esito = "";
		dichiarante = -1;
		for (int i = ordinePuntate.size() - 1; i >= 0; i--) {
			if (attivi.contains(ordinePuntate.get(i))) {
				dichiarante = ordinePuntate.get(i);
				break;
			}
		}
		if (dichiarante < 0) {
			for (int giocatore : attivi) {
				dichiarante = giocatore;
				break;
			}
		}
	}

	/** Chi apre dice il suo punteggio: puo' essere vero o un bluff. Nel puntino: solo vero, solo chi supera. */
	public void dichiara(int giocatore, int punti) {
		if (fase != Fase.DICHIARAZIONE) {
			throw new IllegalStateException("non c'e' una dichiarazione aperta");
		}
		if (puntino > 0) {
			dichiaraPuntino(giocatore, punti);
			return;
		}
		if (giocatore != dichiarante) {
			throw new IllegalStateException("parla solo chi ha aperto la mano");
		}
		if (dichiarazione > 0) {
			throw new IllegalStateException("la dichiarazione e' gia' stata fatta");
		}
		if (punti < 1 || punti > TETTO_DICHIARAZIONE) {
			throw new IllegalArgumentException("si dichiara da 1 a " + TETTO_DICHIARAZIONE + " punti");
		}
		if (bluff >= TETTO_BLUFF && punti != Punteggio.calcola(carte.get(giocatore))) {
			throw new IllegalStateException("hai gia' bluffato " + TETTO_BLUFF + " volte: ora devi dire la verita'");
		}
		this.dichiarazione = punti;
		this.mosse++;
	}

	/**
	 * Voce vera del puntino: parla solo chi tocca nell'ordine e dice il suo vero
	 * punteggio; chi non supera il migliore gia' detto deve dire «sei buono».
	 * A parita' si e' «buono di mano»: il punto resta a chi ha parlato prima.
	 */
	private void dichiaraPuntino(int giocatore, int punti) {
		if (giocatore != parlantePuntino()) {
			throw new IllegalStateException("parla solo chi tocca adesso");
		}
		int suoi = Punteggio.calcola(carte.get(giocatore));
		if (punti != suoi) {
			throw new IllegalStateException("nel puntino si dice il proprio punteggio vero: " + suoi);
		}
		int migliore = migliorePuntino();
		if (!vociPuntino.isEmpty() && suoi <= migliore) {
			throw new IllegalStateException("non superi " + migliore + ": di' sei buono");
		}
		List<VocePuntino> voci = new ArrayList<>(vociPuntino);
		voci.add(new VocePuntino(giocatore, suoi, false));
		vociPuntino = List.copyOf(voci);
		puntiPuntino = suoi;
		vincitorePuntino = giocatore;
		this.mosse++;
		avanzaPuntino();
	}

	/** Chi deve parlare adesso nel puntino, o -1 a giro finito. */
	public int parlantePuntino() {
		if (puntino == 0 || fase != Fase.DICHIARAZIONE) {
			return -1;
		}
		return vociPuntino.size() < ordine.size() ? ordine.get(vociPuntino.size()) : -1;
	}

	/** Il punteggio migliore gia' detto nel puntino, o -1 prima della prima voce. */
	public int migliorePuntino() {
		int migliore = -1;
		for (VocePuntino voce : vociPuntino) {
			if (!voce.buono()) {
				migliore = Math.max(migliore, voce.punti());
			}
		}
		return migliore;
	}

	/** «Sei buono» (a parita': «sei buono di mano») nel puntino: chiude il giro. */
	public void diciSeiBuono(int giocatore) {
		if (puntino == 0 || fase != Fase.DICHIARAZIONE) {
			throw new IllegalStateException("non c'e' un puntino in corso");
		}
		if (giocatore != parlantePuntino()) {
			throw new IllegalStateException("parla solo chi tocca adesso");
		}
		if (vociPuntino.isEmpty()) {
			throw new IllegalStateException("il primo deve dire il suo punteggio");
		}
		int suoi = Punteggio.calcola(carte.get(giocatore));
		int migliore = migliorePuntino();
		if (suoi > migliore) {
			throw new IllegalStateException("supero il migliore: dichiara il tuo punteggio");
		}
		List<VocePuntino> voci = new ArrayList<>(vociPuntino);
		voci.add(new VocePuntino(giocatore, suoi == migliore ? suoi : 0, true));
		vociPuntino = List.copyOf(voci);
		this.mosse++;
		avanzaPuntino();
	}

	/** Dopo una voce: prossimo parlante, oppure si paga il puntino e si mostrano le carte. */
	private void avanzaPuntino() {
		if (vociPuntino.size() < ordine.size()) {
			this.dichiarante = ordine.get(vociPuntino.size());
			return;
		}
		giocatori.get(vincitorePuntino).aggiungiFiches(puntino);
		vincitori = List.of(vincitorePuntino);
		carteVincenti = Punteggio.carteDelPunto(carte.get(vincitorePuntino));
		senzaPuntate = true;
		fase = Fase.CHIUSA;
	}

	/**
	 * Un altro giocatore contesta: si girano le carte e vince il punto piu' alto.
	 * Non si contesta per finta: chi ha meno del punto dichiarato non puo' farlo.
	 */
	public void contesta(int giocatore) {
		if (puntino > 0) {
			throw new IllegalStateException("nel puntino non si contesta: si dice il proprio punteggio vero");
		}
		verificaRisposta(giocatore);
		verificaRisposta(giocatore);
		int suoi = Punteggio.calcola(carte.get(giocatore));
		if (suoi < dichiarazione) {
			throw new IllegalStateException(
					"non puoi contestare: hai " + suoi + " punti contro i " + dichiarazione + " dichiarati");
		}
		int migliore = -1;
		for (int g : attivi) {
			migliore = Math.max(migliore, Punteggio.calcola(carte.get(g)));
		}
		List<Integer> pari = new ArrayList<>();
		for (int g : attivi) {
			if (Punteggio.calcola(carte.get(g)) == migliore) {
				pari.add(g);
			}
		}
		int vincitore = pari.getFirst();
		if (pari.size() > 1) {
			for (int g : ordinePuntate) {
				if (pari.contains(g)) {
					vincitore = g;
					break;
				}
			}
		}
		int puntiVincitore = Punteggio.calcola(carte.get(vincitore));
		boolean dichiaranteAllaPari = Punteggio.calcola(carte.get(dichiarante)) == dichiarazione;
		if (vincitore == dichiarante && puntiVincitore >= dichiarazione) {
			esito = "buono";
		} else if (puntiVincitore == dichiarazione && dichiaranteAllaPari) {
			// stesso punto detto, ma il vincitore viene prima in ordine: "di mano"
			esito = "buono-di-mano";
		} else {
			esito = "non-sei-buono";
		}
		this.mosse++;
		List<VocePuntino> nuove = new ArrayList<>(risposte);
		nuove.add(new VocePuntino(giocatore, puntiVincitore, false));
		risposte = List.copyOf(nuove);
		vince(vincitore);
	}

	/**
	 * Un altro giocatore accetta senza contestare. Se accettano tutti: se la
	 * dichiarazione era vera vince chi ha parlato, se era un bluff si torna a
	 * parlare con lui (fino al tetto dei bluff), poi serve la verita'.
	 */
	public void accetta(int giocatore) {
		if (puntino > 0) {
			diciSeiBuono(giocatore);
			return;
		}
		verificaRisposta(giocatore);
		accettato.add(giocatore);
		List<VocePuntino> nuove = new ArrayList<>(risposte);
		nuove.add(new VocePuntino(giocatore, 0, true));
		risposte = List.copyOf(nuove);
		this.mosse++;
		for (int g : attivi) {
			if (g != dichiarante && !accettato.contains(g)) {
				return;
			}
		}
		if (dichiarazione == Punteggio.calcola(carte.get(dichiarante))) {
			esito = "buono";
			vince(dichiarante);
			return;
		}
		if (bluff < TETTO_BLUFF) {
			bluff++;
			dichiarazione = 0;
			accettato.clear();
			risposte = List.of();
			return;
		}
		esito = "accettata";
		vince(dichiarante);
	}

	private void verificaRisposta(int giocatore) {
		if (fase != Fase.DICHIARAZIONE) {
			throw new IllegalStateException("non c'e' una dichiarazione aperta");
		}
		if (dichiarazione == 0) {
			throw new IllegalStateException("prima parla chi ha aperto la mano");
		}
		if (!attivi.contains(giocatore)) {
			throw new IllegalStateException("non sei piu' in questa mano");
		}
		if (accettato.contains(giocatore)) {
			throw new IllegalStateException("hai gia' accettato: la risposta e' definitiva");
		}
		if (giocatore == dichiarante) {
			throw new IllegalStateException("non puoi rispondere a te stesso");
		}
	}

	public void passa() {
		if (puntino > 0) {
			throw new IllegalStateException("nel puntino non si passa: dichiara il tuo punteggio, o sei buono");
		}
		verificaAperta();
		int giocatore = giocatoreDiTurno();
		this.mosse++;
		attivi.remove(giocatore);
		if (attivi.isEmpty()) {
			chiudiSenzaPuntate();
			return;
		}
		avanza();
	}

	public void vedo() {
		if (puntino > 0) {
			throw new IllegalStateException("nel puntino non ci sono puntate");
		}
		verificaAperta();
		if (puntataMassima == 0) {
			throw new IllegalStateException("non c'e' ancora niente da vedere: punta almeno una fiche o passa");
		}
		int giocatore = giocatoreDiTurno();
		int dovuto = puntataMassima - puntate.getOrDefault(giocatore, 0);
		paga(giocatore, dovuto);
		this.mosse++;
		avanza();
	}

	public void punta(int gettoni) {
		if (puntino > 0) {
			throw new IllegalStateException("nel puntino non si punta");
		}
		verificaAperta();
		if (gettoni < 1 || gettoni > TETTO_PUNTATA) {
			throw new IllegalArgumentException("si punta da 1 a " + TETTO_PUNTATA + " fiches, non " + gettoni);
		}
		int giocatore = giocatoreDiTurno();
		int gia = puntate.getOrDefault(giocatore, 0);
		if (gettoni <= gia) {
			throw new IllegalArgumentException("hai gia' messo " + gia + (gia == 1 ? " fiche" : " fiches")
					+ ": per restare si usa vedo");
		}
		if (gettoni <= puntataMassima) {
			throw new IllegalArgumentException("per pareggiare la puntata di " + puntataMassima + " si usa vedo");
		}
		paga(giocatore, gettoni - gia);
		puntataMassima = gettoni;
		ordinePuntate.add(giocatore);
		this.mosse++;
		avanza();
	}

	private void verificaAperta() {
		if (fase != Fase.PUNTATE) {
			throw new IllegalStateException("la mano " + numero + " e' gia' chiusa");
		}
	}

	private void paga(int giocatore, int gettoni) {
		if (gettoni <= 0) {
			return;
		}
		giocatori.get(giocatore).scalaFiches(gettoni);
		puntate.merge(giocatore, gettoni, Integer::sum);
	}

	private void avanza() {
		if (puntataMassima == 0) {
			if (attivi.isEmpty()) {
				chiudiSenzaPuntate();
				return;
			}
		}
		else if (attivi.size() == 1) {
			vince(attivi.iterator().next());
			return;
		}
		else if (tuttiPareggiati()) {
			apriDichiarazione();
			return;
		}

		int prossimo = prossimoTurno();
				if (prossimo < 0) {
			if (puntataMassima > 0) {
				apriDichiarazione();
			} else {
				chiudiSenzaPuntate();
			}
			return;
		}
		indiceTurno = prossimo;
	}

	private int prossimoTurno() {
		for (int salto = 1; salto <= ordine.size(); salto++) {
			int indice = (indiceTurno + salto) % ordine.size();
			if (attivi.contains(ordine.get(indice))) {
				return indice;
			}
		}
		return -1;
	}

	private boolean tuttiPareggiati() {
		if (puntataMassima == 0) {
			return false;
		}
		for (int giocatore : attivi) {
			if (puntate.getOrDefault(giocatore, 0) != puntataMassima) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Alla chiusura il puntino va a chi ha il punto piu' alto. Le voci sono
	 * l'annuncio automatico: chi supera il punto gia' detto lo dice, gli altri
	 * rispondono "sei buono". A parita' vince chi parla prima nell'ordine.
	 */
	private void chiudiPuntino() {
		if (puntino == 0 || vincitorePuntino >= 0) {
			return;
		}
		int migliore = -1;
		List<VocePuntino> voci = new ArrayList<>(ordine.size());
		for (int giocatore : ordine) {
			int suoi = Punteggio.calcola(carte.get(giocatore));
			if (suoi > migliore) {
				migliore = suoi;
				vincitorePuntino = giocatore;
				voci.add(new VocePuntino(giocatore, suoi, false));
			} else {
				voci.add(new VocePuntino(giocatore, 0, true));
			}
		}
		puntiPuntino = migliore;
		vociPuntino = List.copyOf(voci);
		giocatori.get(vincitorePuntino).aggiungiFiches(puntino);
	}

	private void vince(int giocatore) {
		chiudiPuntino();
		vincitori = List.of(giocatore);
		// si mostrano solo le carte che fanno il punto, non tutta la mano
		carteVincenti = Punteggio.carteDelPunto(carte.get(giocatore));
		fase = Fase.CHIUSA;
	}

	private void chiudiSenzaPuntate() {
		chiudiPuntino();
		senzaPuntate = true;
		vincitori = List.of();
		carteVincenti = List.of();
		fase = Fase.CHIUSA;
	}

}
