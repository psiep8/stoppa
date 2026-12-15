package it.stoppa.backend.game;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Random;

/**
 * Una partita di stoppa: distribuisce le mani, gestisce i turni di puntata,
 * il piatto del tavolo e i cambi di fiches.
 *
 * Il piatto si riempie una sola volta, una fiche a testa a inizio partita.
 * Ogni mano il vincitore prende le puntate e una fiche dal piatto; se nessuno
 * punta la fiche va al cartaro. Dopo le mani normali c'e' la stoppa finale con
 * tutte le carte raccolte: chi vince prende le puntate e tutto il piatto.
 *
 * Il primo giocatore e' sempre lo stesso dall'inizio alla fine, Stoppone
 * compreso: il cartaro non ruota tra una mano e l'altra.
 */
public final class Partita {

	public enum Fase {
		IN_CORSO, FINITA
	}

	private final List<Giocatore> giocatori;

	/** Il mazzo si mescola una sola volta, quando il cartaro conferma l'ordine. */
	private final Random random;

	private Distribuzione distribuzione;

	private final int piattoIniziale;

	private int piatto;

	private int cartaro;

	private int numeroMano = 1;

	private Mano mano;

	/** Lo Stoppone scelto in lobby: si gioca dopo l'ultima mano. */
	private final boolean stopponePrevisto;

	/** L'ordine delle mani scelto dal cartaro mentre mischia: vale per tutta la partita. */
	private OrdineMani ordineDelleMani;

	/** Il cartaro ha gia' scelto l'ordine: le caselle non si mostrano piu'. */
	private boolean ordineScelto;

	/** Il punto finale e' gia' stato mostrato: prima c'e' il punto, poi lo Stoppone. */
	private boolean puntoFinaleMostrato;

	/** La stoppa finale e' gia' partita: si gioca una sola volta, prima del punto finale. */
	private boolean stoppaFinalePartita;

	private Stoppone stoppone;

	/** Il giro e' piantato: si chiude la mano in corso e la partita finisce. */
	private boolean giroPiantato;

	private Fase fase = Fase.IN_CORSO;

	public Partita(List<String> nomi, Random random) {
		this(nomi, random, false);
	}

	public Partita(List<String> nomi, Random random, boolean stopponePrevisto) {
		this(nomi, random, stopponePrevisto, OrdineMani.PUNTINO_ULTIMO);
	}

	public Partita(List<String> nomi, Random random, boolean stopponePrevisto, OrdineMani ordineDelleMani) {
		this(nomi, random, stopponePrevisto, ordineDelleMani, true);
	}

	/**
	 * {@code distribuzioneOra} falso vuole dire mazzo non ancora dato al tavolo:
	 * distribuzione e mano nascono solo con {@link #scegliOrdine} o
	 * {@link #confermaSenzaScelta}.
	 */
	public Partita(List<String> nomi, Random random, boolean stopponePrevisto, OrdineMani ordineDelleMani,
			boolean distribuzioneOra) {
		Objects.requireNonNull(nomi, "nomi");
		Mazziere.validaGiocatori(nomi.size());
		if (stopponePrevisto && nomi.size() != Stoppone.GIOCATORI) {
			throw new IllegalArgumentException("lo stoppone si gioca in " + Stoppone.GIOCATORI);
		}
		this.stopponePrevisto = stopponePrevisto;
		this.random = Objects.requireNonNull(random, "random");
		this.ordineDelleMani = ordineDelleMani == null ? OrdineMani.PUNTINO_ULTIMO : ordineDelleMani;
		this.giocatori = nomi.stream().map(Giocatore::new).toList();
		this.piatto = 0;
		this.giocatori.forEach(this::pagaPiattoIniziale);
		this.piattoIniziale = piatto;
		if (distribuzioneOra) {
			daiLeCarte(this.ordineDelleMani);
		} else {
			this.distribuzione = new Distribuzione(List.of(), List.of());
		}
	}

	/** Ricostruisce la partita dallo stato salvato, senza distribuire di nuovo. */
	private Partita(Stato stato) {
		this.stopponePrevisto = stato.stopponePrevisto();
		// Un salvataggio ripreso non mescola di nuovo: il mazzo serve solo se
		// il cartaro deve ancora scegliere l'ordine della prima mano.
		this.random = new Random();
		this.ordineDelleMani = stato.ordineDelleMani() == null ? OrdineMani.PUNTINO_ULTIMO : stato.ordineDelleMani();
		this.ordineScelto = stato.ordineScelto();
		this.giocatori = stato.giocatori().stream().map(Giocatore::da).toList();
		this.distribuzione = stato.distribuzione() == null ? new Distribuzione(List.of(), List.of())
				: new Distribuzione(stato.distribuzione().mani(), stato.distribuzione().scartate());
		this.piattoIniziale = stato.piattoIniziale();
		this.piatto = stato.piatto();
		this.cartaro = stato.cartaro();
		this.numeroMano = stato.numeroMano();
		this.mano = stato.mano() == null ? null : Mano.da(stato.mano(), this.giocatori);
		this.stoppone = stato.stoppone() == null ? null : Stoppone.da(stato.stoppone(), this.giocatori);
		this.puntoFinaleMostrato = stato.puntoFinaleMostrato();
		this.stoppaFinalePartita = mano != null && mano.finale();
		this.giroPiantato = stato.giroPiantato();
		this.fase = stato.fase();
	}

	/** I dati di una partita, per il salvataggio su file. */
	public record Stato(List<Giocatore.Stato> giocatori, Distribuzione distribuzione, int piattoIniziale, int piatto,
			int cartaro, int numeroMano, Mano.Stato mano, boolean stopponePrevisto, Stoppone.Stato stoppone,
			boolean giroPiantato, Fase fase, Boolean puntoFinaleMostrato, OrdineMani ordineDelleMani,
			Boolean ordineScelto) {

		/** Vecchi salvataggi: punto finale, ordine delle mani e scelta non esistono ancora. */
		public Stato {
			puntoFinaleMostrato = puntoFinaleMostrato != null && puntoFinaleMostrato;
			ordineDelleMani = ordineDelleMani == null ? OrdineMani.PUNTINO_ULTIMO : ordineDelleMani;
			ordineScelto = ordineScelto != null && ordineScelto;
		}
	}

	public Stato salva() {
		return new Stato(giocatori.stream().map(Giocatore::salva).toList(), distribuzione, piattoIniziale, piatto,
				cartaro, numeroMano, mano == null ? null : mano.salva(), stopponePrevisto,
				stoppone == null ? null : stoppone.salva(), giroPiantato, fase, puntoFinaleMostrato, ordineDelleMani,
				ordineScelto);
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

	/** L'ordine delle mani scelto dal cartaro per tutta la partita. */
	public OrdineMani ordineDelleMani() {
		return ordineDelleMani;
	}

	/** Il cartaro ha gia' scelto l'ordine delle mani della prima mano. */
	public boolean ordineScelto() {
		return ordineScelto;
	}

	/** Vero finche' le carte non sono state date: il cartaro deve ancora scegliere. */
	public boolean senzaOrdineScelto() {
		return !ordineScelto && distribuzione.numeroMani() == 0 && mano == null;
	}

	/**
	 * Il cartaro sceglie l'ordine mentre mischia, prima che le carte siano date:
	 * solo allora il mazzo si mescola e si distribuisce, una volta sola.
	 */
	public void scegliOrdine(OrdineMani ordine) {
		if (fase == Fase.FINITA) {
			throw new IllegalStateException("la partita e' finita");
		}
		if (ordineScelto || distribuzione.numeroMani() > 0 || numeroMano != 1
				|| (mano != null && (mano.chiusa() || mano.mosse() > 0))) {
			throw new IllegalStateException("le carte sono gia' in gioco: l'ordine non si cambia piu'");
		}
		this.ordineDelleMani = ordine == null ? OrdineMani.PUNTINO_ULTIMO : ordine;
		daiLeCarte(this.ordineDelleMani);
		this.ordineScelto = true;
	}

	/**
	 * Senza una mano da due non c'e' niente da scegliere: il cartaro conferma e
	 * solo allora le carte vengono date, una volta sola.
	 */
	public void confermaSenzaScelta() {
		if (fase == Fase.FINITA) {
			throw new IllegalStateException("la partita e' finita");
		}
		if (ordineScelto || distribuzione.numeroMani() > 0) {
			return;
		}
		daiLeCarte(ordineDelleMani);
		this.ordineScelto = true;
	}

	/** Mescola e distribuisce una volta sola, con l'ordine scelto. */
	private void daiLeCarte(OrdineMani ordine) {
		this.distribuzione = new Mazziere(random).distribuisci(giocatori.size(), ordine);
		this.mano = nuovaMano();
	}

	/** Vero dopo l'ultima mano, quando si deve vedere prima il punto finale. */
	public boolean puntoFinaleMostrato() {
		return puntoFinaleMostrato;
	}

	/** Segna che il punto finale e' stato mostrato: il prossimo passo e' lo Stoppone. */
	public void mostraPuntoFinale() {
		puntoFinaleMostrato = true;
	}

	/** La stoppa finale con le carte raccolte e' in corso o si e' giocata. */
	public boolean stoppaFinalePartita() {
		return stoppaFinalePartita;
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

	public void diciSeiBuono(int giocatore) {
		mano.diciSeiBuono(giocatore);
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
		// Il giro piantato si chiude subito: niente stoppa finale. La stoppa finale
		// arriva solo a fine naturale delle mani, dopo l'ultima mano (il puntino).
		if (giroPiantato) {
			finalizza();
			return;
		}
		if (numeroMano >= maniTotali()) {
			if (mano.finale()) {
				if (stopponePrevisto && !puntoFinaleMostrato) {
					// Prima il punto finale: la chiamata successiva fa partire lo Stoppone.
					puntoFinaleMostrato = true;
					return;
				}
				if (stopponePrevisto) {
					stoppone = new Stoppone(giocatori, (cartaro + 1) % giocatori.size());
				} else {
					finalizza();
				}
				return;
			}
			if (!stoppaFinalePartita) {
				stoppaFinalePartita = true;
				mano = nuovaManoFinale();
				return;
			}
		}
		numeroMano++;
		// Il primo giocatore resta sempre lo stesso: niente rotazione del cartaro.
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
			boolean attivo = mano != null && mano.attivi().contains(i);
			righe.add(new RiepilogoPartita.RigaGiocatore(i, giocatore.nome(), giocatore.fiches(), giocatore.debito(),
					giocatore.punteggio(), attivo, mano == null ? 0 : mano.puntate().getOrDefault(i, 0),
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
		if (mano.finale()) {
			// Stoppa finale: le carte sono gia' raccolte, non si raccolgono di nuovo.
			// Chi vince prende le puntate e tutto il piatto rimasto. Senza puntate
			// il piatto va a chi ha il punto piu' alto sulle carte raccolte.
			int vincitore = mano.senzaPuntate() ? classifica().getFirst() : mano.vincitori().getFirst();
			giocatori.get(vincitore).aggiungiFiches(mano.totalePuntate() + piatto);
			piatto = 0;
			giocatori.forEach(Giocatore::cambio);
			return;
		}
		for (int giocatore = 0; giocatore < giocatori.size(); giocatore++) {
			giocatori.get(giocatore).raccogli(mano.carteDi(giocatore));
		}
		if (mano.puntino() > 0) {
			// Nel puntino non ci sono puntate ne' fiche dal piatto: il piatto a
			// parte e' gia' stato pagato in Mano a chi ha detto il punto piu' alto.
			giocatori.forEach(Giocatore::cambio);
			return;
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

	/** All'inizio della partita ogni giocatore mette una fiche nel piatto del tavolo. */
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

	private Mano nuovaManoFinale() {
		List<List<Carta>> carte = new ArrayList<>(giocatori.size());
		for (Giocatore giocatore : giocatori) {
			carte.add(new ArrayList<>(giocatore.raccolte()));
		}
		return new Mano(maniTotali() + 1, cartaro, giocatori, carte, true);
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
