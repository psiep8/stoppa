package it.stoppa.backend.game;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lo Stoppone: la fase finale a cinque giocatori con le otto carte raccolte.
 *
 * E' un gioco a parte: i semi non contano, conta solo la scala dei valori.
 * Si butta una carta alla volta: chi apre sceglie una carta qualsiasi, poi
 * chi tocca butta solo la carta che serve a proseguire la scala. Il turno
 * resta a chi sta giocando finche' butta carte valide o passa; quando passa
 * il turno va al giocatore dopo. Il re chiude la scala e chi lo gioca ne
 * apre subito una nuova, restando di turno. Dopo un asso l'altro giocatore
 * puo' giocare un altro asso, oltre al due. Chi ha tre 2 e' eliminato.
 * Vince chi resta senza carte; gli altri pagano una fiche ogni due carte
 * rimaste, per difetto.
 */
public final class Stoppone {

	public static final int GIOCATORI = 5;

	/** Quante mosse sono state giocate: distingue un turno dall'altro. */
	private int mosse;

	public static final int CARTE = 8;

	private final List<Giocatore> giocatori;

	private final List<List<Carta>> mani;

	private final Set<Integer> eliminati = new LinkedHashSet<>();

	private final Map<Integer, Integer> pagamenti = new LinkedHashMap<>();

	private final List<Carta> ultime = new ArrayList<>();

	private int turno;

	/** Valore richiesto (1..10); zero vuol dire che si apre da una carta qualsiasi. */
	private int richiesto;

	/** Ultimo valore giocato: dopo un asso si puo' giocare un altro asso. */
	private int ultimoValore;

	/** Passaggi di fila: quando hanno passato tutti si riapre la scala. */
	private int passaggi;

	private int ultimoGiocatore = -1;

	private boolean finito;

	private int vincitore = -1;

	public Stoppone(List<Giocatore> giocatori, int primo) {
		if (giocatori.size() != GIOCATORI) {
			throw new IllegalArgumentException("lo stoppone si gioca in " + GIOCATORI);
		}
		this.giocatori = List.copyOf(giocatori);
		List<List<Carta>> copie = new ArrayList<>(giocatori.size());
		for (Giocatore giocatore : giocatori) {
			if (giocatore.raccolte().size() != CARTE) {
				throw new IllegalArgumentException("servono " + CARTE + " carte a testa");
			}
			copie.add(new ArrayList<>(giocatore.raccolte()));
		}
		this.mani = copie;
		for (int i = 0; i < giocatori.size(); i++) {
			long due = mani.get(i).stream().filter(carta -> carta.valore() == Valore.DUE).count();
			if (due >= 3) {
				eliminati.add(i);
			}
		}
		int partenza = Math.floorMod(primo, giocatori.size());
		this.turno = -1;
		for (int salto = 0; salto < giocatori.size(); salto++) {
			int indice = (partenza + salto) % giocatori.size();
			if (!eliminati.contains(indice) && !mani.get(indice).isEmpty()) {
				this.turno = indice;
				break;
			}
		}
		if (this.turno < 0) {
			this.turno = partenza;
		}
	}

	/** Riprende lo Stoppone dal punto in cui era, senza ridare le carte. */
	private Stoppone(Stato stato, List<Giocatore> giocatori) {
		this.giocatori = List.copyOf(giocatori);
		List<List<Carta>> copie = new ArrayList<>(stato.mani().size());
		for (List<Carta> mano : stato.mani()) {
			copie.add(new ArrayList<>(mano));
		}
		this.mani = copie;
		this.eliminati.addAll(stato.eliminati());
		this.pagamenti.putAll(stato.pagamenti());
		this.ultime.addAll(stato.ultime());
		this.turno = stato.turno();
		this.richiesto = stato.richiesto();
		this.ultimoValore = stato.ultimoValore();
		this.passaggi = stato.passaggi();
		this.mosse = stato.mosse();
		this.ultimoGiocatore = stato.ultimoGiocatore();
		this.finito = stato.finito();
		this.vincitore = stato.vincitore();
	}

	/** I dati dello Stoppone, per il salvataggio su file. */
	public record Stato(List<List<Carta>> mani, Set<Integer> eliminati, Map<Integer, Integer> pagamenti,
			List<Carta> ultime, int turno, int richiesto, int ultimoValore, int passaggi, int ultimoGiocatore,
			boolean finito, int vincitore, Integer mosse) {

		/** Come in Mano: nei vecchi salvataggi il campo mosse non esiste. */
		public Stato {
			mosse = mosse == null ? 0 : mosse;
		}
	}

	public Stato salva() {
		return new Stato(mani, eliminati, pagamenti, ultime, turno, richiesto, ultimoValore, passaggi,
				ultimoGiocatore, finito, vincitore, mosse);
	}

	public static Stoppone da(Stato stato, List<Giocatore> giocatori) {
		return new Stoppone(stato, giocatori);
	}

	public int turno() {
		return turno;
	}

	public int richiesto() {
		return richiesto;
	}

	public boolean finito() {
		return finito;
	}

	/** Quante mosse sono state giocate: un turno nuovo e' una firma nuova. */
	public int mosse() {
		return mosse;
	}

	public int vincitore() {
		return vincitore;
	}

	public Map<Integer, Integer> pagamenti() {
		return Map.copyOf(pagamenti);
	}

	public Set<Integer> eliminati() {
		return Set.copyOf(eliminati);
	}

	public List<Carta> carteDi(int giocatore) {
		return List.copyOf(mani.get(giocatore));
	}

	/** Le ultime carte posate, per mostrarle sul tavolo. */
	public List<Carta> ultimeGiocate() {
		return List.copyOf(ultime);
	}

	public int rimaste(int giocatore) {
		return mani.get(giocatore).size();
	}

	/** Apertura libera: si puo' partire con qualsiasi carta. */
	public boolean apertura() {
		return richiesto == 0;
	}

	/** Vero se la carta puo' iniziare la scala richiesta. */
	public boolean ammessa(Carta carta) {
		if (richiesto == 0) {
			return true;
		}
		return carta.valore().ordine() == richiesto
				|| (richiesto == Valore.DUE.ordine() && ultimoValore == Valore.ASSO.ordine()
						&& carta.valore() == Valore.ASSO);
	}

	/**
	 * Butta la sola carta scelta: resta di turno, finche' non ha finito le
	 * carte o non passa. Il re chiude la scala e si continua da una carta
	 * qualsiasi, sempre lo stesso giocatore.
	 */
	public void gioca(int giocatore, int indice) {
		verificaTurno(giocatore);
		List<Carta> mano = mani.get(giocatore);
		if (indice < 0 || indice >= mano.size()) {
			throw new IllegalArgumentException("carta " + indice + " inesistente");
		}
		Carta carta = mano.get(indice);
		if (!ammessa(carta)) {
			throw new IllegalArgumentException("serve " + Valore.values()[richiesto - 1].name().toLowerCase());
		}
		int ordine = carta.valore().ordine();
		mano.remove(carta);
		ultime.add(carta);
		ultimoValore = ordine;
		ultimoGiocatore = giocatore;
		passaggi = 0;
		this.mosse++;
		if (mano.isEmpty()) {
			finisci(giocatore);
			return;
		}
		richiesto = ordine == Valore.RE.ordine() ? 0 : ordine + 1;
		// Il turno resta a chi ha giocato: continua lui, o passa lui.
	}

	/** Passa il turno: se hanno passato tutti, si riapre la scala. */
	public void passa(int giocatore) {
		verificaTurno(giocatore);
		passaggi++;
		int prossimo = prossimoConCarte(giocatore);
		if (prossimo < 0) {
			prossimo = giocatore;
		}
		this.mosse++;
		if (passaggi >= attivi()) {
			richiesto = 0;
			passaggi = 0;
			turno = ultimoGiocatore >= 0 ? ultimoGiocatore : prossimo;
			return;
		}
		turno = prossimo;
	}

	/** Una fiche ogni due carte rimaste, per difetto: cinque carte, due fiches. */
	static int gettoniDovuti(int carte) {
		return carte / 2;
	}

	/**
	 * Pagamenti: una fiche ogni due carte rimaste, per difetto. Il piatto finale
	 * lo assegna la partita.
	 */
	private void finisci(int giocatore) {
		finito = true;
		vincitore = giocatore;
		for (int i = 0; i < giocatori.size(); i++) {
			if (i == giocatore) {
				continue;
			}
			int dovute = gettoniDovuti(rimaste(i));
			if (dovute <= 0) {
				continue;
			}
			giocatori.get(i).scalaFiches(dovute);
			giocatori.get(giocatore).aggiungiFiches(dovute);
			pagamenti.put(i, dovute);
		}
		giocatori.forEach(Giocatore::cambio);
	}

	/** Ordine finale: vince chi ha finito, poi chi ha meno carte in mano. */
	public List<Integer> classifica() {
		List<Integer> ordine = new ArrayList<>();
		for (int i = 0; i < giocatori.size(); i++) {
			if (i != vincitore) {
				ordine.add(i);
			}
		}
		ordine.sort(Comparator.comparingInt(this::rimaste));
		if (vincitore >= 0) {
			ordine.addFirst(vincitore);
		}
		return List.copyOf(ordine);
	}

	private int prossimoConCarte(int da) {
		for (int salto = 1; salto <= giocatori.size(); salto++) {
			int indice = Math.floorMod(da + salto, giocatori.size());
			if (!eliminati.contains(indice) && !mani.get(indice).isEmpty()) {
				return indice;
			}
		}
		return -1;
	}

	private int attivi() {
		int attivi = 0;
		for (int i = 0; i < giocatori.size(); i++) {
			if (!eliminati.contains(i) && !mani.get(i).isEmpty()) {
				attivi++;
			}
		}
		return attivi;
	}

	private void verificaTurno(int giocatore) {
		if (finito) {
			throw new IllegalStateException("lo stoppone e' finito");
		}
		if (eliminati.contains(giocatore)) {
			throw new IllegalStateException("sei eliminato: hai tre 2");
		}
		if (turno != giocatore) {
			throw new IllegalStateException("non e' il tuo turno");
		}
	}

}
