package tn.taxistes.support;

import org.springframework.boot.SpringApplication;

import tn.taxistes.TaxistesBackendApplication;

/** Runs the app against a Testcontainers PostGIS: {@code ./mvnw spring-boot:test-run}. */
public class TestTaxistesBackendApplication {

	public static void main(String[] args) {
		SpringApplication.from(TaxistesBackendApplication::main).with(TestcontainersConfiguration.class).run(args);
	}
}
