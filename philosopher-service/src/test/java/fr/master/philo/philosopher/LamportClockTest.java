package fr.master.philo.philosopher;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LamportClockTest {
    @Test void tickIsStrictlyIncreasing() {
        LamportClock c = new LamportClock();
        assertEquals(1, c.tick()); assertEquals(2, c.tick());
    }
    @Test void updateJumpsPastReceivedTimestamp() {
        LamportClock c = new LamportClock(); c.tick();
        assertEquals(11, c.update(10));   // max(1,10)+1
        assertEquals(12, c.update(3));    // jamais de retour en arriere
    }
}
