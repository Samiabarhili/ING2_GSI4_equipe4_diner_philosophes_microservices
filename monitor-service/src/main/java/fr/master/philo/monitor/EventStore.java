package fr.master.philo.monitor;

import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

@Component
public class EventStore {
    /** Ordre total (lamport, id) : etend la relation happened-before ; les evenements concurrents sont departages par l'id. */
    public static final Comparator<Event> LAMPORT_ORDER =
            Comparator.comparingLong(Event::lamport).thenComparingInt(Event::philosopherId);

    private final List<Event> events = new CopyOnWriteArrayList<>();

    public void add(Event e) { events.add(e); }
    public void clear() { events.clear(); }
    public List<Event> arrival() { return List.copyOf(events); }               // ordre d'arrivee (peut etre desordonne)
    public List<Event> timeline() { List<Event> l = new ArrayList<>(events); l.sort(LAMPORT_ORDER); return l; }

    public Map<Integer, Map<String, Object>> dashboard() {
        Map<Integer, Map<String, Object>> out = new TreeMap<>();
        Map<Integer, Event> last = new HashMap<>();
        Map<Integer, Integer> meals = new HashMap<>();
        for (Event e : timeline()) {
            last.put(e.philosopherId(), e);
            if ("DONE".equals(e.type())) meals.merge(e.philosopherId(), 1, Integer::sum);
        }
        last.forEach((id, e) -> out.put(id, Map.of("lastEvent", e.type(), "lamport", e.lamport(), "meals", meals.getOrDefault(id, 0))));
        return out;
    }
}
