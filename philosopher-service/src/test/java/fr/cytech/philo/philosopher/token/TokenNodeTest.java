package fr.cytech.philo.philosopher.token;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.sun.net.httpserver.HttpServer;
import fr.cytech.philo.philosopher.PhilosopherProperties;
import fr.cytech.philo.philosopher.token.ProtocolMessages.*;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Tests de TokenNode (messages HTTP entre philosophes).
 * TokenState est simulé (Mockito) ; les pairs sont de vrais petits serveurs HTTP du JDK,
 * ce qui permet de simuler indisponibilités, erreurs 500 et réponses lentes (tests de résilience).
 */
class TokenNodeTest {

    private static final AtomicInteger NEXT_BASE = new AtomicInteger(21000);

    private final TokenState state = mock(TokenState.class);
    private final List<FakePeer> peers = new ArrayList<>();

    @AfterEach
    void tearDown() {
        closeAll();
    }

    // ---------- outils de test ----------

    /** Faux pair : enregistre chaque requête reçue, échoue (500) les `failFirst` premières fois, répond après `delayMs`. */
    static class FakePeer implements AutoCloseable {
        final HttpServer server;
        final List<String> received = new CopyOnWriteArrayList<>();
        final AtomicInteger failuresLeft;

        FakePeer(int port, int failFirst, long delayMs) throws IOException {
            this.failuresLeft = new AtomicInteger(failFirst);
            this.server = HttpServer.create(new InetSocketAddress("localhost", port), 0);
            server.createContext("/protocol", ex -> {
                String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                received.add(ex.getRequestURI().getPath() + " " + body);
                try {
                    Thread.sleep(delayMs);
                } catch (InterruptedException ignored) {
                }
                int code = failuresLeft.getAndDecrement() > 0 ? 500 : 200;
                ex.sendResponseHeaders(code, -1);
                ex.close();
            });
            server.start();
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }

    /** Cherche un port de base tel que base+1 .. base+peers soient libres (TokenNode vise base + indice du pair). */
    private static int freeBasePort(int peers) throws IOException {
        for (int attempt = 0; attempt < 200; attempt++) {
            int base = NEXT_BASE.getAndAdd(10);
            if (base + peers >= 40000) {
                NEXT_BASE.set(21000);
                base = NEXT_BASE.getAndAdd(10);
            }
            List<ServerSocket> sockets = new ArrayList<>();
            try {
                for (int j = 1; j <= peers; j++) {
                    sockets.add(new ServerSocket(base + j));
                }
                return base;
            } catch (IOException busy) {
                // essayer la base suivante
            } finally {
                for (ServerSocket s : sockets) {
                    s.close();
                }
            }
        }
        throw new IOException("aucun port libre");
    }

    private TokenNode node(int total, int basePort) {
        var props = new PhilosopherProperties("philo-0", "token", 0, total, "http://unused", 50, 0, 0, 0, 0);
        return new TokenNode(state, props, "localhost", basePort);
    }

    private static void await(BooleanSupplier condition, long timeoutMs) throws InterruptedException {
        long end = System.currentTimeMillis() + timeoutMs;
        while (!condition.getAsBoolean() && System.currentTimeMillis() < end) {
            Thread.sleep(10);
        }
    }

    private FakePeer peer(int port, int failFirst, long delayMs) throws IOException {
        FakePeer p = new FakePeer(port, failFirst, delayMs);
        peers.add(p);
        return p;
    }

    private void closeAll() {
        peers.forEach(FakePeer::close);
        peers.clear();
    }

    // ---------- délégation vers TokenState ----------

    @Test
    @DisplayName("handleGrant / handleDone / handleRequest transmettent les champs à TokenState")
    void handlers_deleguentAEtat() throws Exception {
        TokenNode n = node(2, freeBasePort(1));
        when(state.onRequest(any(), anyLong())).thenReturn(List.of());
        when(state.onGrant(anyInt(), anyLong(), anyLong())).thenReturn(List.of());
        when(state.onDone(any(), anyLong(), anyLong())).thenReturn(List.of());

        n.handleRequest(new RequestMessage("philo-3", 7, Set.of(0, 3), 11));
        n.handleGrant(new GrantMessage("philo-3", "philo-0", 0, 7, 4, 12));
        n.handleDone(new DoneMessage("philo-3", 7, 13));

        verify(state).onRequest(new ForkRequest("philo-3", 7, Set.of(0, 3)), 11);
        verify(state).onGrant(0, 4, 12);
        verify(state).onDone("philo-3", 7, 13);
    }

    // ---------- émission d'un jeton ----------

    @Test
    @DisplayName("un jeton à céder est envoyé en POST /protocol/grant puis marqué comme parti (completeTransfer)")
    void grant_envoyeEtAccuse() throws Exception {
        int base = freeBasePort(1);
        try (FakePeer p1 = peer(base + 1, 0, 0)) {
            Transfer t = new Transfer(0, "philo-1", 7, 1);
            when(state.onRequest(any(), anyLong())).thenReturn(List.of(t));

            node(2, base).handleRequest(new RequestMessage("philo-1", 7, Set.of(0, 1), 5));

            verify(state, timeout(2000)).completeTransfer(t);
            assertEquals(1, p1.received.size(), "Reçu : " + p1.received);
            String msg = p1.received.get(0);
            assertTrue(msg.startsWith("/protocol/grant"), msg);
            assertTrue(msg.contains("\"forkId\":0") && msg.contains("\"epoch\":1"), msg);
        }
    }

    // ---------- résilience ----------

    @Test
    @DisplayName("RÉSILIENCE erreurs 500 : le grant est rejoué avec le MÊME epoch, et n'est acquitté qu'une fois, après le succès")
    void grant_rejeuAvecMemeEpoch() throws Exception {
        int base = freeBasePort(1);
        try (FakePeer p1 = peer(base + 1, 3, 0)) {
            Transfer t = new Transfer(2, "philo-1", 9, 4);
            when(state.onRequest(any(), anyLong())).thenReturn(List.of(t));

            node(2, base).handleRequest(new RequestMessage("philo-1", 9, Set.of(1, 2), 5));

            verify(state, timeout(3000)).completeTransfer(t);
            verify(state, times(1)).completeTransfer(t);
            assertEquals(4, p1.received.size(), "3 échecs + 1 succès");
            assertEquals(1, p1.received.stream().distinct().count(),
                    "chaque essai doit être identique (même epoch) : un retry ne crée pas un nouveau jeton");
        }
    }

    @Test
    @DisplayName("RÉSILIENCE pair injoignable : le jeton n'est PAS libéré tant qu'aucun 200 n'est reçu, puis il l'est quand le pair revient")
    void grant_pairInjoignablePuisRevenu() throws Exception {
        int base = freeBasePort(1);
        Transfer t = new Transfer(0, "philo-1", 7, 1);
        when(state.onRequest(any(), anyLong())).thenReturn(List.of(t));

        node(2, base).handleRequest(new RequestMessage("philo-1", 7, Set.of(0, 1), 5));

        Thread.sleep(300);
        verify(state, never()).completeTransfer(any());

        try (FakePeer p1 = peer(base + 1, 0, 0)) {
            verify(state, timeout(3000)).completeTransfer(t);
            assertFalse(p1.received.isEmpty());
        }
    }

    @Test
    @DisplayName("RÉSILIENCE réponse lente : l'acquittement n'arrive qu'après la réponse du pair")
    void grant_reponseLente() throws Exception {
        int base = freeBasePort(1);
        try (FakePeer p1 = peer(base + 1, 0, 500)) {
            Transfer t = new Transfer(0, "philo-1", 7, 1);
            when(state.onRequest(any(), anyLong())).thenReturn(List.of(t));

            node(2, base).handleRequest(new RequestMessage("philo-1", 7, Set.of(0, 1), 5));

            Thread.sleep(150);
            verify(state, never()).completeTransfer(any());
            verify(state, timeout(3000)).completeTransfer(t);
        }
    }

    // ---------- diffusion ----------

    @Test
    @DisplayName("broadcastRequest : la demande est envoyée à TOUS les autres philosophes, et pas à soi-même")
    void broadcastRequest_atteintTousLesPairs() throws Exception {
        int base = freeBasePort(2);
        try (FakePeer p1 = peer(base + 1, 0, 0); FakePeer p2 = peer(base + 2, 0, 0)) {
            node(3, base).broadcastRequest(new ForkRequest("philo-0", 1, Set.of(0, 2)));

            await(() -> !p1.received.isEmpty() && !p2.received.isEmpty(), 3000);
            Thread.sleep(100);
            for (FakePeer p : List.of(p1, p2)) {
                assertEquals(1, p.received.size(), "Reçu : " + p.received);
                String msg = p.received.get(0);
                assertTrue(msg.startsWith("/protocol/request"), msg);
                assertTrue(msg.contains("\"requesterId\":\"philo-0\"") && msg.contains("\"timestamp\":1"), msg);
            }
        }
    }

    @Test
    @DisplayName("broadcastDone : DONE est diffusé à tous les autres avec l'horodatage servi")
    void broadcastDone_atteintTousLesPairs() throws Exception {
        int base = freeBasePort(2);
        try (FakePeer p1 = peer(base + 1, 0, 0); FakePeer p2 = peer(base + 2, 0, 0)) {
            node(3, base).broadcastDone(42);

            await(() -> !p1.received.isEmpty() && !p2.received.isEmpty(), 3000);
            Thread.sleep(100);
            for (FakePeer p : List.of(p1, p2)) {
                assertEquals(1, p.received.size(), "Reçu : " + p.received);
                String msg = p.received.get(0);
                assertTrue(msg.startsWith("/protocol/done"), msg);
                assertTrue(msg.contains("\"requestTimestamp\":42"), msg);
            }
        }
    }

    @Test
    @DisplayName("un pair en panne ne bloque pas la diffusion vers les autres")
    void broadcast_unPairEnPanneNeBloquePasLesAutres() throws Exception {
        int base = freeBasePort(2);
        try (FakePeer p2 = peer(base + 2, 0, 0)) {
            node(3, base).broadcastRequest(new ForkRequest("philo-0", 1, Set.of(0, 2)));

            await(() -> !p2.received.isEmpty(), 3000);
            Thread.sleep(100);
            assertEquals(1, p2.received.size(), "philo-2 doit recevoir la demande malgré la panne de philo-1 ; reçu : " + p2.received);
        }
    }
}