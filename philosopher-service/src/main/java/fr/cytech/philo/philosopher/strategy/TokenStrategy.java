package fr.cytech.philo.philosopher.strategy;

import fr.cytech.philo.philosopher.token.ForkRequest;
import fr.cytech.philo.philosopher.token.PhilosopherState;
import fr.cytech.philo.philosopher.token.TokenNode;
import fr.cytech.philo.philosopher.token.TokenState;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Étape 3.3 : exclusion mutuelle par jetons, sans superviseur. */
@Component
@ConditionalOnProperty(name = "philosopher.mode", havingValue = "token")
public class TokenStrategy implements EatingStrategy {
    private static final Logger log = LoggerFactory.getLogger(TokenStrategy.class);

    private final TokenState state;
    private final TokenNode node;

    public TokenStrategy(TokenState state, TokenNode node) {
        this.state = state;
        this.node = node;
    }

    @Override
    public void acquireForks() throws InterruptedException {
        long t0 = System.nanoTime();
        ForkRequest request = state.becomeHungry();        // horodatage fixé ici, une seule fois
        node.broadcastRequest(request);                    // diffusion à tous les pairs
        node.sendAll(state.collectGrants());               // je cède déjà ce qui ne me sert pas
        while (state.state() != PhilosopherState.EATING) { // j'attends d'avoir mes deux jetons
            Thread.sleep(5);
        }
        log.info("{} TOKEN_WAIT {} ms", request.requesterId(),
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0));
    }

    @Override
    public void releaseForks() {
        long servedTs = state.finishEating();
        node.broadcastDone(servedTs);                      // /done à tous
        node.sendAll(state.collectGrants());               // je sers les demandes en attente
    }
}