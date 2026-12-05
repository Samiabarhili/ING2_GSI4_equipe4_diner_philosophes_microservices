package fr.cytech.philo.supervisor;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Superviseur naïf : il attribue une fourchette si elle est libre, et accepte sa libération.
 * Rien d'autre. Aucun verrou, aucune vérification de l'appelant.
 */
@Component
public class NaiveForkManager implements ForkManager {

    private final String[] owners;     // état partagé, volontairement non protégé
    private final long delayMs;        // élargit la fenêtre de course pour les tests

    public NaiveForkManager(@Value("${supervisor.forks:5}") int forks,
                            @Value("${supervisor.naive-delay-ms:0}") long delayMs) {
        this.owners = new String[forks];
        this.delayMs = delayMs;
    }

    @Override
    public boolean isAvailable(int fork) {
        return owners[fork] == null;
    }

    @Override
    public boolean take(int fork, String philosopher) {
        if (owners[fork] != null) return false;   // 1. vérifier
        pause();
        owners[fork] = philosopher;               // 2. agir (non atomique)
        return true;
    }

    @Override
    public void release(int fork, String philosopher) {
        owners[fork] = null;                      // ne vérifie pas le propriétaire
    }

    @Override
    public Map<Integer, String> snapshot() {
        Map<Integer, String> m = new LinkedHashMap<>();
        for (int i = 0; i < owners.length; i++) m.put(i, owners[i]);
        return m;
    }

    private void pause() {
        if (delayMs > 0) {
            try { Thread.sleep(delayMs); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
    }
}