package it.stoppa.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class StoppaBackendApplication {

	public static void main(String[] args) {
		SpringApplication.run(StoppaBackendApplication.class, args);
	}

}
