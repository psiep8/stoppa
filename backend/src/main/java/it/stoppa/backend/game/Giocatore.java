package it.stoppa.backend.game;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Un giocatore al tavolo: nome, gettoni e carte raccolte mano dopo mano.
 * Le fiches possono scendere sotto zero: si gioca a debito e l'automatico
 * cambio da dieci gettoni copre quello che manca a chi ha vinto.
 */
public final class Giocatore {

	public static final int FICHES_INIZIALI = 10;

	private final String nome;

	private int fiches;

	private int giocati;

	private int incassati;

	private int cambi;

	private final List<Carta> raccolte = new ArrayList<>();

	public Giocatore(String nome) {
		this.nome = Objects.requireNonNull(nome, "nome");
		this.fiches = FICHES_INIZIALI;
	}

	private Giocatore(Stato stato) {
		this.nome = Objects.requireNonNull(stato.nome(), "nome");
		this.fiches = stato.fiches();
		this.giocati = stato.giocati();
		this.incassati = stato.incassati();
		this.cambi = stato.cambi();
		this.raccolte.addAll(stato.raccolte());
	}

	/** I dati di un giocatore, per il salvataggio su file. */
	public record Stato(String nome, int fiches, int giocati, int incassati, int cambi, List<Carta> raccolte) {
	}

	public Stato salva() {
		return new Stato(nome, fiches, giocati, incassati, cambi, List.copyOf(raccolte));
	}

	public static Giocatore da(Stato stato) {
		return new Giocatore(stato);
	}

	public String nome() {
		return nome;
	}

	public int fiches() {
		return fiches;
	}

	/** Gettoni giocati a debito e non ancora coperti dal cambio. */
	public int debito() {
		return Math.max(0, -fiches);
	}

	public void aggiungiFiches(int gettoni) {
		if (gettoni < 0) {
			throw new IllegalArgumentException("gettoni negativi: " + gettoni);
		}
		fiches += gettoni;
		incassati += gettoni;
	}

	public void scalaFiches(int gettoni) {
		if (gettoni < 0) {
			throw new IllegalArgumentException("gettoni negativi: " + gettoni);
		}
		fiches -= gettoni;
		giocati += gettoni;
	}

	/** Il cambio automatico: dieci gettoni nuovi quando si e' rimasti senza. */
	public boolean cambio() {
		if (fiches > 0) {
			return false;
		}
		fiches += FICHES_INIZIALI;
		cambi++;
		return true;
	}

	/** Gettoni messi sul tavolo dall'inizio, piatto compreso. */
	public int giocati() {
		return giocati;
	}

	/** Gettoni arrivati dal piatto, dalle puntate avversarie e dai cambi. */
	public int incassati() {
		return incassati;
	}

	/** Cambi automatici da dieci gettoni. */
	public int cambi() {
		return cambi;
	}

	public void raccogli(List<Carta> carte) {
		raccolte.addAll(carte);
	}

	public List<Carta> raccolte() {
		return List.copyOf(raccolte);
	}

	public int punteggio() {
		return Punteggio.calcola(raccolte);
	}

	@Override
	public String toString() {
		return nome + " (" + fiches + " gettoni)";
	}

}
