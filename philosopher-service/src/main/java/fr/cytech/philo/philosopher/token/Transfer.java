package fr.cytech.philo.philosopher.token;

/** Cession d'un jeton à envoyer (hors verrou). L'epoch est fixé une seule fois. */
public record Transfer(int forkId, String toId, long reqTs, long epoch) { }