package fr.cytech.philo.philosopher.strategy;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import fr.cytech.philo.philosopher.token.ForkRequest;
import fr.cytech.philo.philosopher.token.PhilosopherState;
import fr.cytech.philo.philosopher.token.TokenNode;
import fr.cytech.philo.philosopher.token.TokenState;
import fr.cytech.philo.philosopher.token.Transfer;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

/** Tests unitaires de TokenStrategy : TokenState et TokenNode sont simulés avec Mockito. */
class TokenStrategyTest {

    private final TokenState state = mock(TokenState.class);
    private final TokenNode node = mock(TokenNode.class);
    private final TokenStrategy strategy = new TokenStrategy(state, node);
    private final ForkRequest request = new ForkRequest("philo-0", 1, Set.of(0, 2));

    @Test
    @DisplayName("acquireForks : devient HUNGRY, diffuse la demande, sert ce qui est cédable, puis attend EATING")
    void acquireForks_enchainementDesAppels() throws Exception {
        when(state.becomeHungry()).thenReturn(request);
        when(state.collectGrants()).thenReturn(List.of());
        when(state.state()).thenReturn(PhilosopherState.HUNGRY, PhilosopherState.EATING);

        strategy.acquireForks();

        InOrder order = inOrder(state, node);
        order.verify(state).becomeHungry();
        order.verify(node).broadcastRequest(request);
        order.verify(state).collectGrants();
        order.verify(node).sendAll(List.of());
    }

    @Test
    @DisplayName("acquireForks : ne rend pas la main tant que le philosophe n'est pas EATING")
    void acquireForks_attendLesDeuxJetons() throws Exception {
        AtomicReference<PhilosopherState> current = new AtomicReference<>(PhilosopherState.HUNGRY);
        when(state.becomeHungry()).thenReturn(request);
        when(state.collectGrants()).thenReturn(List.of());
        when(state.state()).thenAnswer(inv -> current.get());

        AtomicBoolean returned = new AtomicBoolean(false);
        Thread t = new Thread(() -> {
            try {
                strategy.acquireForks();
                returned.set(true);
            } catch (InterruptedException ignored) { }
        });
        t.start();

        Thread.sleep(150);
        assertFalse(returned.get(), "ne doit pas manger sans ses deux jetons");

        current.set(PhilosopherState.EATING);
        t.join(2000);
        assertTrue(returned.get(), "doit repartir dès qu'il est EATING");
    }

    @Test
    @DisplayName("acquireForks : une interruption pendant l'attente est propagée")
    void acquireForks_interruptionPropagee() throws Exception {
        when(state.becomeHungry()).thenReturn(request);
        when(state.collectGrants()).thenReturn(List.of());
        when(state.state()).thenReturn(PhilosopherState.HUNGRY);

        AtomicBoolean interrupted = new AtomicBoolean(false);
        Thread t = new Thread(() -> {
            try {
                strategy.acquireForks();
            } catch (InterruptedException e) {
                interrupted.set(true);
            }
        });
        t.start();
        Thread.sleep(100);
        t.interrupt();
        t.join(2000);

        assertTrue(interrupted.get());
    }

    @Test
    @DisplayName("acquireForks : si becomeHungry échoue, rien n'est diffusé")
    void acquireForks_erreurDEtat_aucuneDiffusion() {
        when(state.becomeHungry()).thenThrow(new IllegalStateException("déjà HUNGRY"));

        assertThrows(IllegalStateException.class, strategy::acquireForks);

        verifyNoInteractions(node);
    }

    @Test
    @DisplayName("releaseForks : termine le repas, diffuse DONE avec l'horodatage servi, puis sert les demandes en attente")
    void releaseForks_enchainementDesAppels() {
        Transfer grant = new Transfer(0, "philo-3", 6, 2);
        when(state.finishEating()).thenReturn(7L);
        when(state.collectGrants()).thenReturn(List.of(grant));

        strategy.releaseForks();

        InOrder order = inOrder(state, node);
        order.verify(state).finishEating();
        order.verify(node).broadcastDone(7L);
        order.verify(state).collectGrants();
        order.verify(node).sendAll(List.of(grant));
    }

    @Test
    @DisplayName("releaseForks : si le philosophe ne mange pas, l'erreur est propagée et rien n'est diffusé")
    void releaseForks_sansManger_aucuneDiffusion() {
        when(state.finishEating()).thenThrow(new IllegalStateException("pas EATING"));

        assertThrows(IllegalStateException.class, strategy::releaseForks);

        verifyNoInteractions(node);
    }
}