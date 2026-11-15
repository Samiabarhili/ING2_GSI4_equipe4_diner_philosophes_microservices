package fr.master.philo.monitor;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class EventStoreTest {
    @Test void timelineReordersByLamportThenId() {
        EventStore s = new EventStore();
        s.add(new Event(2, "EATING", 5, 0));
        s.add(new Event(1, "HUNGRY", 1, 0));   // arrive en retard (reseau)
        s.add(new Event(0, "HUNGRY", 5, 0));
        List<Event> t = s.timeline();
        assertEquals(1, t.get(0).lamport());
        assertEquals(0, t.get(1).philosopherId());  // egalite lamport=5 -> id 0 avant id 2
        assertEquals(2, t.get(2).philosopherId());
    }
    @Test void arrivalOrderIsPreserved() {
        EventStore s = new EventStore();
        s.add(new Event(2, "EATING", 5, 0)); s.add(new Event(1, "HUNGRY", 1, 0));
        assertEquals(2, s.arrival().get(0).philosopherId());
    }
}
