package it.stoppa.backend.salvataggio;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import it.stoppa.backend.lobby.LobbyService;
import it.stoppa.backend.lobby.SessioniService;
import it.stoppa.backend.lobby.StanzaCambiata;
import it.stoppa.backend.tavolo.StatoTavoloCambiato;
import it.stoppa.backend.tavolo.TavoloService;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import tools.jackson.databind.json.JsonMapper;

/**
 * Tiene stanze, sessioni e tavoli su un file, cosi' un riavvio del backend non
 * cancella la partita in corso.
 *
 * Il file si riscrive a ogni modifica: prima su un file temporaneo, poi
 * rinominato sopra quello buono, quindi un salvataggio interrotto non lascia un
 * file a meta'. All'avvio il file si rilegge; se e' illeggibile lo si sposta in
 * {@code .rotto} e si riparte da vuoto, invece di non partire affatto.
 *
 * Il salvataggio si puo' spegnere con {@code stoppa.salvataggio.attivo=false}
 * (lo fanno i test) e il file si sceglie con {@code stoppa.salvataggio.file}.
 */
@Component
public class Salvataggio {

	private static final Logger log = LoggerFactory.getLogger(Salvataggio.class);

	private final Path file;

	private final boolean attivo;

	private final JsonMapper json = JsonMapper.builder().build();

	private final SessioniService sessioni;

	private final LobbyService lobby;

	private final TavoloService tavolo;

	public Salvataggio(@Value("${stoppa.salvataggio.file:dati/stato.json}") String file,
			@Value("${stoppa.salvataggio.attivo:true}") boolean attivo, SessioniService sessioni,
			LobbyService lobby, TavoloService tavolo) {
		this.file = Path.of(file).toAbsolutePath();
		this.attivo = attivo;
		this.sessioni = sessioni;
		this.lobby = lobby;
		this.tavolo = tavolo;
	}

	/** Rilegge il file all'avvio, prima che il server accetti richieste. */
	@PostConstruct
	public synchronized void carica() {
		if (!attivo || !Files.exists(file)) {
			return;
		}
		StatoSalvato stato;
		try {
			stato = json.readValue(Files.readString(file, StandardCharsets.UTF_8), StatoSalvato.class);
		}
		catch (IOException | RuntimeException errore) {
			log.warn("Salvataggio illeggibile in {}: riparto da vuoto ({})", file, errore.toString());
			mettiDaParte();
			return;
		}
		try {
			sessioni.carica(stato.sessioni());
			lobby.carica(stato.stanze());
			tavolo.carica(stato.tavoli());
		}
		catch (RuntimeException errore) {
			// Meglio una partita in meno che un server che non parte: si riparte da vuoto.
			log.warn("Salvataggio non applicabile in {}: riparto da vuoto ({})", file, errore.toString());
			sessioni.svuota();
			lobby.svuota();
			tavolo.svuota();
			mettiDaParte();
			return;
		}
		log.info("Ripresa da {}: {} sessioni, {} stanze, {} tavoli", file, stato.sessioni().size(),
				stato.stanze().size(), stato.tavoli().size());
	}

	/** Un ultimo salvataggio quando il server si spegne. */
	@PreDestroy
	public synchronized void salvaAllaChiusura() {
		salva();
	}

	@EventListener
	public void dopoUnaStanza(StanzaCambiata evento) {
		salva();
	}

	@EventListener
	public void dopoUnaMossa(StatoTavoloCambiato evento) {
		salva();
	}

	/** Riscrive il file con tutto quello che c'e' adesso. */
	public synchronized boolean salva() {
		if (!attivo) {
			return false;
		}
		StatoSalvato stato = new StatoSalvato(sessioni.tutte(), lobby.salva(), tavolo.salva());
		try {
			Path cartella = file.getParent();
			if (cartella != null) {
				Files.createDirectories(cartella);
			}
			Path temporaneo = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(temporaneo, json.writeValueAsString(stato), StandardCharsets.UTF_8);
			try {
				Files.move(temporaneo, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			}
			catch (AtomicMoveNotSupportedException alternativa) {
				Files.move(temporaneo, file, StandardCopyOption.REPLACE_EXISTING);
			}
			return true;
		}
		catch (IOException | RuntimeException errore) {
			log.warn("Salvataggio non riuscito in {}: {}", file, errore.toString());
			return false;
		}
	}

	/** Il file che si usa: serve ai test e ai messaggi di avvio. */
	public Path file() {
		return file;
	}

	private void mettiDaParte() {
		try {
			Files.move(file, file.resolveSibling(file.getFileName() + ".rotto"), StandardCopyOption.REPLACE_EXISTING);
		}
		catch (IOException errore) {
			log.warn("Il file {} non si sposta: {}", file, errore.toString());
		}
	}

}
