package fr.master.philo.graphmaster;

import fr.master.philo.graph.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class GraphMasterTest {

    /** Worker en memoire avec injection de panne / lenteur. */
    static class FakeWorker implements WorkerClient {
        final WorkerLogic logic = new WorkerLogic();
        volatile boolean dead; volatile long delayMs;
        private void chaos() { if (dead) throw new IllegalStateException("down"); if (delayMs > 0) try { Thread.sleep(delayMs); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }
        public Messages.DegreeResult degrees(Messages.DegreeTask t) { chaos(); return logic.degrees(t); }
        public void load(Messages.LoadMsg m) { chaos(); logic.load(m); }
        public int[] expand(Messages.ExpandMsg m) { chaos(); return logic.expand(m); }
    }

    private GraphMaster master;
    @AfterEach void tearDown() { if (master != null) master.close(); }

    private GraphMaster master(long timeout, WorkerClient... ws) { master = new GraphMaster(List.of(ws), timeout); return master; }

    @Test void degreesMatchSequentialWithCrossPartitionEdges() throws Exception {
        int[][] g = GraphGen.random(300, 2000, 42);
        var out = master(1000, new FakeWorker(), new FakeWorker(), new FakeWorker()).degrees(g, 4);
        assertEquals(GraphGen.sequentialDegrees(g), out.degrees());           // aucun double comptage
        assertEquals(0, out.retries());
    }

    @Test void degreeSumIsTwiceNumberOfEdges() throws Exception {
        int[][] g = GraphGen.random(50, 400, 7);
        var out = master(1000, new FakeWorker(), new FakeWorker()).degrees(g, 3);
        assertEquals(2L * g.length, out.degrees().values().stream().mapToLong(Integer::longValue).sum());
    }

    @Test void deadWorkerIsReplaced() throws Exception {
        FakeWorker dead = new FakeWorker(); dead.dead = true;
        int[][] g = GraphGen.random(200, 1500, 3);
        var out = master(500, dead, new FakeWorker(), new FakeWorker()).degrees(g, 4);
        assertEquals(GraphGen.sequentialDegrees(g), out.degrees());
        assertTrue(out.retries() > 0);
    }

    @Test void slowWorkerTriggersTimeoutAndReassignment() throws Exception {
        FakeWorker slow = new FakeWorker(); slow.delayMs = 1500;
        int[][] g = GraphGen.random(200, 1500, 5);
        var out = master(200, slow, new FakeWorker(), new FakeWorker()).degrees(g, 3);
        assertEquals(GraphGen.sequentialDegrees(g), out.degrees());           // resultat tardif ignore sans effet
        assertTrue(out.retries() > 0);
    }

    @Test void allWorkersDownFailsExplicitly() {
        FakeWorker a = new FakeWorker(), b = new FakeWorker(); a.dead = true; b.dead = true;
        GraphMaster m = master(200, a, b);
        assertThrows(Exception.class, () -> m.degrees(GraphGen.random(20, 50, 1), 2));
    }

    @Test void reachabilityMatchesSequentialBfs() throws Exception {
        int[][] g = GraphGen.random(400, 700, 11);
        GraphMaster m = master(1000, new FakeWorker(), new FakeWorker(), new FakeWorker());
        for (int t : new int[]{1, 50, 123, 399, 5}) {
            assertEquals(GraphGen.sequentialReach(g, 0, t), m.reach(g, 4, 0, t, "g11").reachable(), "t=" + t);
        }
    }

    @Test void reachabilitySurvivesWorkerFailure() throws Exception {
        FakeWorker dead = new FakeWorker(); dead.dead = true;
        int[][] g = GraphGen.random(300, 600, 13);
        GraphMaster m = master(300, dead, new FakeWorker(), new FakeWorker());
        for (int t : new int[]{2, 77, 250})
            assertEquals(GraphGen.sequentialReach(g, 0, t), m.reach(g, 3, 0, t, "g13").reachable());
    }
}
