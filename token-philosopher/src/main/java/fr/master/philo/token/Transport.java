package fr.master.philo.token;

/** Abstraction du reseau : implementee par HttpTransport en production, par un mock/en memoire dans les tests unitaires. */
public interface Transport {
    void sendRequest(int to, long ts, int from);                 // diffusion d'une demande horodatee
    void sendToken(int to, int fork, long epoch, int from);      // transfert d'un jeton (retransmis jusqu'a l'ack)
    void sendDone(int to, int from, long ts);                    // la demande (from, ts) est satisfaite
}
