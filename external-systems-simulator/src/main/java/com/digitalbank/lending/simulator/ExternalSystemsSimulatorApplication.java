package com.digitalbank.lending.simulator;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@ConfigurationPropertiesScan
@SpringBootApplication
public class ExternalSystemsSimulatorApplication {

	public static void main(String[] args) {
		SpringApplication.run(ExternalSystemsSimulatorApplication.class, args);
	}

}
