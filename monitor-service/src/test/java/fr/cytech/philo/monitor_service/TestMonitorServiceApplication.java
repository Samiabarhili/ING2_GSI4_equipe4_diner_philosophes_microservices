package fr.cytech.philo.monitor_service;

import org.springframework.boot.SpringApplication;

public class TestMonitorServiceApplication {

	public static void main(String[] args) {
		SpringApplication.from(MonitorServiceApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
