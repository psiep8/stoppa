package it.stoppa.backend.game;

/**
 * L'ordine delle mani scelto dal cartaro mentre mischia, e salvato per tutta la
 * partita: la mano da due carte (quella del puntino) puo' stare per prima, in
 * mezzo oppure per ultima. Senza una mano da due l'ordine non cambia nulla.
 */
public enum OrdineMani {

	/** Prima la mano da due carte del puntino, poi le mani da tre. */
	PUNTINO_PRIMA,

	/** La mano da due in mezzo: per esempio 3 + 2 + 3 con cinque giocatori. */
	PUNTINO_IN_MEZZO,

	/** Le mani da tre prima, la mano da due del puntino per ultima. */
	PUNTINO_ULTIMO;

	public static OrdineMani daValore(String valore) {
		if (valore == null) {
			return PUNTINO_ULTIMO;
		}
		for (OrdineMani ordine : values()) {
			if (ordine.name().equalsIgnoreCase(valore.trim())) {
				return ordine;
			}
		}
		return PUNTINO_ULTIMO;
	}
}
