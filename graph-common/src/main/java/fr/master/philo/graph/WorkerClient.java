package fr.master.philo.graph;

/** Vue d'un Worker par le Master : implementee en HTTP (production) ou en memoire (tests de panne). */
public interface WorkerClient {
    Messages.DegreeResult degrees(Messages.DegreeTask task);
    void load(Messages.LoadMsg msg);
    int[] expand(Messages.ExpandMsg msg);      // peut lever MissingPartitionException
}
