package fr.master.philo.graph;

public final class Partitioner {
    private Partitioner() { }
    /** Proprietaire d'un noeud : hachage modulo (deterministe, sans etat partage). */
    public static int owner(int node, int parts) { return Math.floorMod(node, parts); }
}
