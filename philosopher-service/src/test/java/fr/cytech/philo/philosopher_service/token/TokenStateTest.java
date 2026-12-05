package fr.cytech.philo.philosopher.token;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Tests unitaires de la logique du protocole par jetons (TokenState).
 * Aucun Spring, aucun réseau : on teste uniquement les décisions locales.
 *
 * Convention : N = 5, règle de test +2. philo-0 a besoin de {0,2} et détient F0 ;
 * philo-3 a besoin de {3,0} et détient F3.
 */
class TokenStateTest {

    private static TokenState philo0() { return new TokenState("philo-0", Set.of(0, 2), Set.of(0)); }
    private static TokenState philo3() { return new TokenState("philo-3", Set.of(3, 0), Set.of(3)); }

    private static ForkRequest req(String id, long ts, Integer... forks) {
        return new ForkRequest(id, ts, Set.of(forks));
    }

    // ---------- traitement des demandes horodatées ----------

    @Test
    @DisplayName("becomeHungry : passe HUNGRY et produit une demande horodatée avec les fourchettes visées")
    void becomeHungry_produitUneDemandeHorodatee() {
        TokenState p = philo0();
        ForkRequest r = p.becomeHungry();
        assertEquals(PhilosopherState.HUNGRY, p.state());
        assertEquals("philo-0", r.requesterId());
        assertEquals(1L, r.timestamp());
        assertEquals(Set.of(0, 2), r.forkIds());
    }

    @Test
    @DisplayName("becomeHungry : si le philosophe détient déjà ses deux jetons, il mange tout de suite")
    void becomeHungry_mangeDirectSiDeuxJetons() {
        TokenState p = new TokenState("philo-0", Set.of(0, 2), Set.of(0, 2));
        p.becomeHungry();
        assertEquals(PhilosopherState.EATING, p.state());
    }

    @Test
    @DisplayName("horloge de Lamport : max(local, reçu) + 1 à chaque message")
    void horlogeDeLamport() {
        TokenState p = philo0();
        assertEquals(0L, p.clock());
        p.onRequest(req("philo-3", 4, 0, 3), 10);
        assertEquals(11L, p.clock());
        p.onRequest(req("philo-4", 5, 1, 4), 3);   // reçu < local : local + 1
        assertEquals(12L, p.clock());
    }

    @Test
    @DisplayName("demande d'un pair alors que je pense : je cède le jeton demandé que je détiens")
    void thinking_cedeLeJeton() {
        TokenState p = philo0();
        List<Transfer> out = p.onRequest(req("philo-3", 7, 0, 3), 7);
        assertEquals(1, out.size());
        Transfer t = out.get(0);
        assertEquals(0, t.forkId());
        assertEquals("philo-3", t.toId());
        assertEquals(7L, t.reqTs());
        assertEquals(1L, t.epoch());
    }

    @Test
    @DisplayName("une demande pour une fourchette que je ne détiens pas ne déclenche aucun transfert")
    void demandePourFourchetteAbsente_aucunTransfert() {
        TokenState p = philo0();
        assertTrue(p.onRequest(req("philo-3", 7, 3, 4), 7).isEmpty());
    }

    @Test
    @DisplayName("ma propre demande n'est jamais traitée comme une demande d'un autre")
    void ignoreSaPropreDemande() {
        TokenState p = philo0();
        assertTrue(p.onRequest(req("philo-0", 3, 0, 2), 3).isEmpty());
    }

    @Test
    @DisplayName("demande dupliquée (retransmission) : un seul transfert, pas de second jeton")
    void demandeDupliquee_unSeulTransfert() {
        TokenState p = philo0();
        ForkRequest r = req("philo-3", 7, 0, 3);
        assertEquals(1, p.onRequest(r, 7).size());
        assertTrue(p.onRequest(r, 7).isEmpty(), "le jeton est déjà en transit");
    }

    @Test
    @DisplayName("demande périmée (déjà servie par un DONE) : ignorée")
    void demandePerimee_ignoree() {
        TokenState p = philo0();
        p.onDone("philo-3", 7, 8);
        assertTrue(p.onRequest(req("philo-3", 7, 0, 3), 9).isEmpty());
        assertTrue(p.onRequest(req("philo-3", 5, 0, 3), 9).isEmpty());
    }

    // ---------- priorité (timestamp, id) ----------

    @Test
    @DisplayName("HUNGRY : je garde mon jeton face à une demande plus récente que la mienne")
    void hungry_gardeFaceAUneDemandePlusRecente() {
        TokenState p = philo0();
        p.becomeHungry();                                  // myReqTs = 1
        assertTrue(p.onRequest(req("philo-3", 5, 0, 3), 5).isEmpty());
    }

    @Test
    @DisplayName("HUNGRY : je cède mon jeton face à une demande plus ancienne que la mienne")
    void hungry_cedeFaceAUneDemandePlusAncienne() {
        TokenState p = philo0();
        p.onRequest(req("philo-4", 9, 1, 4), 9);           // fait avancer l'horloge à 10
        p.becomeHungry();                                  // myReqTs = 11
        List<Transfer> out = p.onRequest(req("philo-3", 2, 0, 3), 2);
        assertEquals(1, out.size());
        assertEquals(0, out.get(0).forkId());
    }

    @Test
    @DisplayName("égalité d'horodatage : le plus petit identifiant gagne")
    void egaliteDHorodatage_departageParIdentifiant() {
        TokenState p = philo3();
        p.becomeHungry();                                  // myReqTs = 1, id = philo-3
        assertEquals(1, p.onRequest(req("philo-0", 1, 3), 1).size(), "philo-0 < philo-3 : il passe");

        TokenState q = philo3();
        q.becomeHungry();
        assertTrue(q.onRequest(req("philo-4", 1, 3), 1).isEmpty(), "philo-4 > philo-3 : je garde");
    }

    @Test
    @DisplayName("HUNGRY : un jeton qui ne fait pas partie de mes fourchettes visées est cédé quoi qu'il arrive")
    void hungry_cedeUnJetonQuiNeMeSertPas() {
        TokenState p = new TokenState("philo-0", Set.of(0, 2), Set.of(0, 4));
        p.becomeHungry();
        List<Transfer> out = p.onRequest(req("philo-3", 99, 4), 99);   // très récente, mais F4 ne me sert pas
        assertEquals(1, out.size());
        assertEquals(4, out.get(0).forkId());
    }

    @Test
    @DisplayName("jeton déjà en transit vers un demandeur : il n'est pas réexpédié à un second demandeur")
    void jetonEnTransit_pasDeDoubleEnvoi() {
        TokenState p = philo0();
        assertEquals(1, p.onRequest(req("philo-4", 8, 0, 1), 8).size());   // F0 part vers philo-4
        assertTrue(p.onRequest(req("philo-3", 6, 0, 3), 6).isEmpty());     // en transit : pas de second envoi
    }

    @Test
    @DisplayName("une demande plus ancienne arrivée en premier passe devant une plus récente")
    void ordreDeService() {
        TokenState p = new TokenState("philo-0", Set.of(0, 2), Set.of(0, 2));
        p.becomeHungry();                                  // EATING (a ses deux jetons)
        assertEquals(PhilosopherState.EATING, p.state());
        assertTrue(p.onRequest(req("philo-4", 8, 0, 1), 8).isEmpty());
        assertTrue(p.onRequest(req("philo-3", 6, 0, 3), 6).isEmpty());
        p.finishEating();
        List<Transfer> out = p.collectGrants();
        Transfer f0 = out.stream().filter(t -> t.forkId() == 0).findFirst().orElseThrow();
        assertEquals("philo-3", f0.toId(), "ts=6 est plus ancien que ts=8");
    }

    // ---------- gestion des jetons ----------

    @Test
    @DisplayName("EATING : je ne cède jamais un jeton, même face à une demande plus ancienne")
    void eating_neCedeJamais() {
        TokenState p = new TokenState("philo-0", Set.of(0, 2), Set.of(0, 2));
        p.becomeHungry();
        assertEquals(PhilosopherState.EATING, p.state());
        assertTrue(p.onRequest(req("philo-3", 0, 0, 3), 1).isEmpty());
        assertEquals(Set.of(0, 2), p.heldForks());
    }

    @Test
    @DisplayName("fin de repas : les demandes mémorisées pendant le repas sont servies")
    void finDeRepas_serviLesDemandesEnAttente() {
        TokenState p = new TokenState("philo-0", Set.of(0, 2), Set.of(0, 2));
        p.becomeHungry();
        p.onRequest(req("philo-3", 6, 0, 3), 6);
        long served = p.finishEating();
        assertEquals(1L, served);
        assertEquals(PhilosopherState.THINKING, p.state());
        List<Transfer> out = p.collectGrants();
        assertEquals(1, out.size());
        assertEquals("philo-3", out.get(0).toId());
    }

    @Test
    @DisplayName("onGrant : je passe EATING dès que je détiens les deux jetons visés")
    void onGrant_passeEatingAvecDeuxJetons() {
        TokenState p = philo0();
        p.becomeHungry();
        assertEquals(PhilosopherState.HUNGRY, p.state());
        p.onGrant(2, 1, 5);
        assertEquals(PhilosopherState.EATING, p.state());
        assertEquals(Set.of(0, 2), p.heldForks());
    }

    @Test
    @DisplayName("onGrant : un doublon réseau (même epoch) arrivé après le départ du jeton est ignoré")
    void onGrant_doublonIgnore() {
        TokenState p = philo0();
        p.onGrant(2, 1, 5);                                                  // je reçois F2 (epoch 1)
        Transfer t = p.onRequest(req("philo-4", 3, 2, 4), 3).get(0);         // je le cède à philo-4 (epoch 2)
        p.completeTransfer(t);
        assertTrue(p.onGrant(2, 1, 6).isEmpty());                            // doublon de l'epoch 1
        assertFalse(p.heldForks().contains(2), "le doublon ne doit pas me rendre un jeton déjà cédé");
    }

    @Test
    @DisplayName("onGrant : un epoch inférieur au dernier connu est ignoré")
    void onGrant_epochPerimeIgnore() {
        TokenState p = philo0();
        p.onGrant(2, 5, 5);
        Transfer t = p.onRequest(req("philo-4", 3, 2, 4), 3).get(0);         // epoch 6
        assertEquals(6L, t.epoch());
        p.completeTransfer(t);
        p.onGrant(2, 3, 6);                                                  // vieux message : epoch 3 < 6
        assertFalse(p.heldForks().contains(2), "epoch 3 < 6 : jeton périmé ignoré");
    }

    @Test
    @DisplayName("completeTransfer : le jeton quitte heldForks et l'epoch suivant est incrémenté")
    void completeTransfer_retireLeJetonEtIncrementeEpoch() {
        TokenState p = philo0();
        Transfer t1 = p.onRequest(req("philo-3", 7, 0, 3), 7).get(0);
        assertEquals(1L, t1.epoch());
        p.completeTransfer(t1);
        assertFalse(p.heldForks().contains(0));
        p.onDone("philo-3", 7, 8);                         // philo-3 a mangé : sa demande est purgée
        p.onGrant(0, 2, 8);                                // le jeton revient avec epoch 2
        Transfer t2 = p.onRequest(req("philo-4", 9, 0, 1), 9).get(0);
        assertEquals(3L, t2.epoch(), "epoch = dernier connu + 1");
    }

    @Test
    @DisplayName("un retry de grant garde le même epoch (Transfer figé)")
    void retry_memeEpoch() {
        TokenState p = philo0();
        Transfer t = p.onRequest(req("philo-3", 7, 0, 3), 7).get(0);
        assertTrue(p.collectGrants().isEmpty(), "pas de nouveau Transfer tant que le premier est en transit");
        assertEquals(1L, t.epoch());
    }

    @Test
    @DisplayName("RÉGRESSION (jeton perdu) : un ack tardif ne retire pas un jeton revenu entre-temps")
    void regression_ackTardifNeRetirePasUnJetonRevenu() {
        TokenState p = philo0();
        Transfer t1 = p.onRequest(req("philo-3", 7, 0, 3), 7).get(0);   // F0 part, epoch 1, en transit
        p.onGrant(0, 2, 9);                                             // F0 revient (epoch 2) avant l'ack
        p.completeTransfer(t1);                                         // ack du premier envoi, en retard
        assertTrue(p.heldForks().contains(0), "le jeton revenu ne doit pas être perdu");
    }

    // ---------- DONE ----------

    @Test
    @DisplayName("onDone : purge les demandes servies et débloque les demandes en attente")
    void onDone_purgeEtDebloque() {
        TokenState p = new TokenState("philo-0", Set.of(0, 2), Set.of(0, 2));
        p.becomeHungry();                                  // EATING
        p.onRequest(req("philo-3", 6, 0, 3), 6);
        p.onRequest(req("philo-4", 8, 0, 1), 8);
        p.finishEating();
        // philo-3 a mangé ailleurs entre-temps : sa demande ne doit plus être servie
        List<Transfer> out = p.onDone("philo-3", 6, 20);
        assertEquals(1, out.size());
        assertEquals("philo-4", out.get(0).toId());
    }

    // ---------- erreurs ----------

    @Test
    @DisplayName("becomeHungry deux fois de suite : IllegalStateException")
    void becomeHungryDeuxFois_erreur() {
        TokenState p = philo0();
        p.becomeHungry();
        assertThrows(IllegalStateException.class, p::becomeHungry);
    }

    @Test
    @DisplayName("finishEating sans être EATING : IllegalStateException")
    void finishEatingSansManger_erreur() {
        TokenState p = philo0();
        assertThrows(IllegalStateException.class, p::finishEating);
        p.becomeHungry();
        assertThrows(IllegalStateException.class, p::finishEating);
    }
}