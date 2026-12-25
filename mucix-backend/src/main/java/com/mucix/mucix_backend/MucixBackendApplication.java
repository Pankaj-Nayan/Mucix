package com.mucix.mucix_backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class MucixBackendApplication {

	public static void main(String[] args) {
		SpringApplication.run(MucixBackendApplication.class, args);
	}

}
