package it.stoppa.backend.game;

/**
 * Una voce del puntino: i punti detti da un giocatore, oppure "sei buono" se
 * non supera il punto gia' detto. Serve alle nuvolette di fine mano.
 */
public record VocePuntino(int giocatore, int punti, boolean buono) {
}
