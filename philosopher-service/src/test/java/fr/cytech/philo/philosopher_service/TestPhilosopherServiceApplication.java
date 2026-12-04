package fr.cytech.philo.philosopher_service;

import org.springframework.boot.SpringApplication;

public class TestPhilosopherServiceApplication {

	public static void main(String[] args) {
		SpringApplication.from(PhilosopherServiceApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
