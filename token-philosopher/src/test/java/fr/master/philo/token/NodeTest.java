package fr.master.philo.token;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Tests unitaires du protocole : Transport mocke (Mockito), aucun reseau, aucun port. */
class NodeTest {
    private static final int N = 5;
    private ScheduledExecutorService sched;
    private Transport tx;

    @BeforeEach void setUp() { sched = Executors.newScheduledThreadPool(2); tx = mock(Transport.class); }
    @AfterEach void tearDown() { sched.shutdownNow(); }

    private Node node(int id, long eatMs) { return new Node(id, N, tx, sched, eatMs, 10, 20, 0, null); }

    @Test void hungryBroadcastsTimestampedRequestToAllOthers() {
        Node p = node(2, 10_000);
        p.becomeHungry();
        for (int to = 0; to < N; to++) if (to != 2) verify(tx).sendRequest(to, 1L, 2);
        verify(tx, never()).sendRequest(eq(2), anyLong(), anyInt());
        assertEquals(Node.State.HUNGRY, p.state());
    }

    @Test void thinkingHolderGivesTokenToRequesterWhoNeedsIt() {
        Node p0 = node(0, 10_000);                     // detient le jeton 0 ; P4 a besoin des fourchettes 4 et 0
        p0.onRequest(4, 3);
        verify(tx).sendToken(4, 0, 1L, 0);             // epoch incremente
        assertFalse(p0.holds(0));
    }

    @Test void tokenNotGivenToRequesterWhoDoesNotNeedIt() {
        Node p0 = node(0, 10_000);                     // P2 a besoin de 2 et 3, pas de 0
        p0.onRequest(2, 1);
        verify(tx, never()).sendToken(anyInt(), anyInt(), anyLong(), anyInt());
        assertTrue(p0.holds(0));
    }

    @Test void hungryHolderWithBetterPriorityKeepsToken() {
        Node p1 = node(1, 10_000);                     // detient jeton 1, affame avec ts=1
        p1.becomeHungry();
        p1.onRequest(2, 5);                            // P2 (ts 5) a aussi besoin de la fourchette 2 ; fourchette 1 : P0 et P1 seulement
        p1.onRequest(0, 7);                            // P0 a ts=7 > 1 : moins prioritaire
        verify(tx, never()).sendToken(eq(0), eq(1), anyLong(), anyInt());
        assertTrue(p1.holds(1));
    }

    @Test void hungryHolderYieldsToHigherPriorityRequest() {
        Node p1 = node(1, 10_000);
        p1.becomeHungry();                             // myTs = 1, detient le jeton 1
        p1.onRequest(0, 1);                            // meme ts, id 0 < id 1 => P0 gagne le departage
        verify(tx).sendToken(0, 1, 1L, 1);
        assertFalse(p1.holds(1));
    }

    @Test void duplicateTokenIsIgnored() {
        Node p0 = node(0, 10_000);
        assertTrue(p0.onToken(1, 1, 1));
        assertFalse(p0.onToken(1, 1, 1));              // retransmission : meme epoch
        assertEquals(1, p0.epoch(1));
    }

    @Test void staleTokenWithOlderEpochIsIgnored() {
        Node p0 = node(0, 10_000);
        assertTrue(p0.onToken(1, 5, 1));
        assertFalse(p0.onToken(1, 3, 2));
    }

    @Test void startsEatingOnlyWithBothTokens() {
        Node p0 = node(0, 10_000);
        p0.becomeHungry();
        assertEquals(Node.State.HUNGRY, p0.state());   // n'a que le jeton 0
        p0.onToken(1, 1, 1);
        assertEquals(Node.State.EATING, p0.state());
    }

    @Test void eatingNeverGivesAwayTokensThenReleasesAfterMeal() {
        Node p0 = node(0, 100);
        p0.becomeHungry(); p0.onToken(1, 1, 1);
        assertEquals(Node.State.EATING, p0.state());
        p0.onRequest(4, 9);                            // P4 veut la fourchette 0 pendant le repas
        verify(tx, never()).sendToken(anyInt(), anyInt(), anyLong(), anyInt());
        verify(tx, timeout(2000)).sendToken(4, 0, 1L, 0);   // apres le repas : cession du jeton 0 (epoch 0 -> 1)
    }

    @Test void doneRemovesPendingRequest() {
        Node p0 = node(0, 10_000);
        p0.onRequest(2, 4);
        assertTrue(p0.pending().containsKey(2));
        p0.onDone(2, 4);
        assertFalse(p0.pending().containsKey(2));
    }

    @Test void duplicateRequestDoesNotChangeState() {
        Node p0 = node(0, 10_000);
        p0.onRequest(2, 4); p0.onRequest(2, 4);
        assertEquals(4L, p0.pending().get(2));
    }

    @Test void lamportClockAdvancesPastReceivedTimestamps() {
        Node p0 = node(0, 10_000);
        p0.onRequest(2, 41);
        assertTrue(p0.clock() >= 42);
    }
}
