package fr.master.philo.monitor;

public record Event(int philosopherId, String type, long lamport, long wallMillis) { }
