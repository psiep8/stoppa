package it.stoppa.backend.salvataggio;

/**
 * Un posto di una stanza come sta nel file: la sessione che lo occupa (null se
 * il posto e' di un bot) e il nome del giocatore.
 */
public record PostoSalvato(String sessioneId, String nome) {
}
