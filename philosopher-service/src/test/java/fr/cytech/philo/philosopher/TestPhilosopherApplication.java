package fr.cytech.philo.philosopher;

import org.springframework.boot.SpringApplication;

public class TestPhilosopherApplication {

	public static void main(String[] args) {
		SpringApplication.from(PhilosopherApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
