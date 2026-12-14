package it.stoppa.backend.game;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Random;

/**
 * Una partita di stoppa: distribuisce le mani, gestisce i turni di puntata,
 * il piatto del tavolo e i cambi di gettoni.
 *
 * Il piatto si riempie una sola volta, un gettone a testa a inizio partita.
 * Ogni mano il vincitore prende le puntate e un gettone dal piatto; se nessuno
 * punta il gettone va al cartaro. A fine partita quello che resta nel piatto
 * va a chi ha il punto piu' alto.
 */
public final class Partita {

	public enum Fase {
		IN_CORSO, FINITA
	}

	private final List<Giocatore> giocatori;

	private final Distribuzione distribuzione;

	private final int piattoIniziale;

	private int piatto;

	private int cartaro;

	private int numeroMano = 1;

	private Mano mano;

	/** Lo Stoppone scelto in lobby: si gioca dopo l'ultima mano. */
	private final boolean stopponePrevisto;

	private Stoppone stoppone;

	/** Il giro e' piantato: si chiude la mano in corso e la partita finisce. */
	private boolean giroPiantato;

	private Fase fase = Fase.IN_CORSO;

	public Partita(List<String> nomi, Random random) {
		this(nomi, random, false);
	}

	public Partita(List<String> nomi, Random random, boolean stopponePrevisto) {
		Objects.requireNonNull(nomi, "nomi");
		Mazziere.validaGiocatori(nomi.size());
		if (stopponePrevisto && nomi.size() != Stoppone.GIOCATORI) {
			throw new IllegalArgumentException("lo stoppone si gioca in " + Stoppone.GIOCATORI);
		}
		this.stopponePrevisto = stopponePrevisto;
		this.giocatori = nomi.stream().map(Giocatore::new).toList();
		this.distribuzione = new Mazziere(random).distribuisci(nomi.size());
		this.piatto = 0;
		this.giocatori.forEach(this::pagaPiattoIniziale);
		this.piattoIniziale = piatto;
		this.mano = nuovaMano();
	}

	/** Ricostruisce la partita dallo stato salvato, senza distribuire di nuovo. */
	private Partita(Stato stato) {
		this.stopponePrevisto = stato.stopponePrevisto();
		this.giocatori = stato.giocatori().stream().map(Giocatore::da).toList();
		this.distribuzione = new Distribuzione(stato.distribuzione().mani(), stato.distribuzione().scartate());
		this.piattoIniziale = stato.piattoIniziale();
		this.piatto = stato.piatto();
		this.cartaro = stato.cartaro();
		this.numeroMano = stato.numeroMano();
		this.mano = Mano.da(stato.mano(), this.giocatori);
		this.stoppone = stato.stoppone() == null ? null : Stoppone.da(stato.stoppone(), this.giocatori);
		this.giroPiantato = stato.giroPiantato();
		this.fase = stato.fase();
	}

	/** I dati di una partita, per il salvataggio su file. */
	public record Stato(List<Giocatore.Stato> giocatori, Distribuzione distribuzione, int piattoIniziale, int piatto,
			int cartaro, int numeroMano, Mano.Stato mano, boolean stopponePrevisto, Stoppone.Stato stoppone,
			boolean giroPiantato, Fase fase) {
	}

	public Stato salva() {
		return new Stato(giocatori.stream().map(Giocatore::salva).toList(), distribuzione, piattoIniziale, piatto,
				cartaro, numeroMano, mano.salva(), stopponePrevisto, stoppone == null ? null : stoppone.salva(),
				giroPiantato, fase);
	}

	public static Partita da(Stato stato) {
		return new Partita(stato);
	}

	public List<Giocatore> giocatori() {
		return giocatori;
	}

	public Mano mano() {
		return mano;
	}

	public boolean stopponePrevisto() {
		return stopponePrevisto;
	}

	public boolean giroPiantato() {
		return giroPiantato;
	}

	/** Lo Stoppone in corso o concluso: null finche' non parte. */
	public Stoppone stoppone() {
		return stoppone;
	}

	public Distribuzione distribuzione() {
		return distribuzione;
	}

	public int piatto() {
		return piatto;
	}

	public int piattoIniziale() {
		return piattoIniziale;
	}

	public int cartaro() {
		return cartaro;
	}

	public int numeroMano() {
		return numeroMano;
	}

	public int maniTotali() {
		return distribuzione.numeroMani();
	}

	public Fase fase() {
		return fase;
	}

	public boolean finita() {
		return fase == Fase.FINITA;
	}

	/** Gioca la scala che parte dalla carta scelta nello Stoppone. */
	public void giocaStoppone(int giocatore, int indice) {
		stoppone.gioca(giocatore, indice);
		dopoAzione();
	}

	public void passaStoppone(int giocatore) {
		stoppone.passa(giocatore);
		dopoAzione();
	}

	/**
	 * Piantare il giro: la partita non finisce subito. Si chiude la mano in corso,
	 * con tutti i turni nell'ordine, e solo dopo arriva la fine.
	 */
	public void piantaGiro() {
		if (fase == Fase.FINITA) {
			throw new IllegalStateException("la partita e' finita");
		}
		if (stopponePrevisto) {
			throw new IllegalStateException("con lo stoppone la partita finisce dopo lo stoppone");
		}
		giroPiantato = true;
	}

	public void passa() {
		mano.passa();
		dopoAzione();
	}

	public void vedo() {
		mano.vedo();
		dopoAzione();
	}

	public void punta(int gettoni) {
		mano.punta(gettoni);
		dopoAzione();
	}

	public void dichiara(int giocatore, int punti) {
		mano.dichiara(giocatore, punti);
		dopoAzione();
	}

	public void contesta(int giocatore) {
		mano.contesta(giocatore);
		dopoAzione();
	}

	public void accetta(int giocatore) {
		mano.accetta(giocatore);
		dopoAzione();
	}

	public void prossimaMano() {
		if (fase == Fase.FINITA) {
			throw new IllegalStateException("la partita e' finita");
		}
		if (!mano.chiusa()) {
			throw new IllegalStateException("la mano " + numeroMano + " e' ancora aperta");
		}
		// L'ultima mano e' quella piantata: il giro si chiude tutto, poi si smette.
		if (numeroMano >= maniTotali() || giroPiantato) {
			if (stopponePrevisto) {
				stoppone = new Stoppone(giocatori, cartaro);
			} else {
				finalizza();
			}
			return;
		}
		numeroMano++;
		cartaro = (cartaro + 1) % giocatori.size();
		mano = nuovaMano();
	}

	/** Classifica per punto finale: chi ha piu' punti, a parita' il primo in ordine di tavolo. */
	public List<Integer> classifica() {
		if (stoppone != null && stoppone.finito()) {
			return stoppone.classifica();
		}
		List<Integer> indici = new ArrayList<>();
		for (int i = 0; i < giocatori.size(); i++) {
			indici.add(i);
		}
		indici.sort(Comparator.comparingInt((Integer i) -> giocatori.get(i).punteggio()).reversed()
				.thenComparingInt(Integer::intValue));
		return List.copyOf(indici);
	}

	public RiepilogoPartita riepilogo() {
		List<RiepilogoPartita.RigaGiocatore> righe = new ArrayList<>();
		for (int i = 0; i < giocatori.size(); i++) {
			Giocatore giocatore = giocatori.get(i);
			righe.add(new RiepilogoPartita.RigaGiocatore(i, giocatore.nome(), giocatore.fiches(), giocatore.debito(),
					giocatore.punteggio(), mano.attivi().contains(i), mano.puntate().getOrDefault(i, 0),
					giocatore.giocati(), giocatore.incassati(), giocatore.cambi()));
		}
		return new RiepilogoPartita(piatto, piattoIniziale, numeroMano, maniTotali(), giocatori.get(cartaro).nome(),
				finita(), righe);
	}

	private void dopoAzione() {
		if (stoppone == null && mano.chiusa()) {
			chiudi();
			// Con il giro piantato la partita finisce da sola a fine mano; lo
			// Stoppone, se previsto, parte con la sua chiamata.
			if (giroPiantato && !stopponePrevisto) {
				finalizza();
			}
		}
		if (stoppone != null && stoppone.finito() && fase == Fase.IN_CORSO) {
			fase = Fase.FINITA;
			if (piatto > 0) {
				giocatori.get(stoppone.vincitore()).aggiungiFiches(piatto);
				piatto = 0;
			}
		}
	}

	private void chiudi() {
		for (int giocatore = 0; giocatore < giocatori.size(); giocatore++) {
			giocatori.get(giocatore).raccogli(mano.carteDi(giocatore));
		}
		if (mano.senzaPuntate()) {
			pagaDalPiatto(cartaro);
		}
		else {
			int vincitore = mano.vincitori().getFirst();
			giocatori.get(vincitore).aggiungiFiches(mano.totalePuntate());
			pagaDalPiatto(vincitore);
		}
		giocatori.forEach(Giocatore::cambio);
	}

	/** All'inizio della partita ogni giocatore mette un gettone nel piatto del tavolo. */
	private void pagaPiattoIniziale(Giocatore giocatore) {
		giocatore.scalaFiches(1);
		piatto++;
	}

	private void pagaDalPiatto(int giocatore) {
		if (piatto <= 0) {
			return;
		}
		piatto--;
		giocatori.get(giocatore).aggiungiFiches(1);
	}

	private Mano nuovaMano() {
		ManoDistribuita distribuita = distribuzione.mano(numeroMano - 1);
		List<List<Carta>> carte = new ArrayList<>(giocatori.size());
		for (int i = 0; i < giocatori.size(); i++) {
			carte.add(distribuita.di(i));
		}
		return new Mano(numeroMano, cartaro, giocatori, carte);
	}

	private void finalizza() {
		fase = Fase.FINITA;
		if (piatto > 0) {
			int vincitore = classifica().getFirst();
			giocatori.get(vincitore).aggiungiFiches(piatto);
			piatto = 0;
		}
	}

}
