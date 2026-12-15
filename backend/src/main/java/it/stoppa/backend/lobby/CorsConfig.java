package it.stoppa.backend.lobby;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * CORS per le chiamate REST della lobby e del tavolo: le stesse origini
 * ammesse per il WebSocket valgono anche per le richieste HTTP.
 */
@Configuration
public class CorsConfig implements WebMvcConfigurer {

	private final String[] originiAmmesse;

	public CorsConfig(@Value("${stoppa.origini-ammesse}") String[] originiAmmesse) {
		this.originiAmmesse = originiAmmesse;
	}

	@Override
	public void addCorsMappings(CorsRegistry registro) {
		registro.addMapping("/api/**")
				.allowedOriginPatterns(originiAmmesse)
				.allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
				.allowedHeaders("*")
				.exposedHeaders(SessioniService.HEADER)
				.allowCredentials(true);
	}

}
