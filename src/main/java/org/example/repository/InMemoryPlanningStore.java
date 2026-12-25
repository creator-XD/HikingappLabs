package org.example.repository;

import java.io.IOException;

public final class InMemoryPlanningStore implements PlanningStore {
    private PlanningRows rows = new PlanningRows();

    @Override
    public synchronized <T> T read(Work<T> work) throws IOException {
        return work.run(new PlanningRows(rows));
    }

    @Override
    public synchronized <T> T write(Work<T> work) throws IOException {
        var pending = new PlanningRows(rows);
        T result = work.run(pending);
        rows = pending;
        return result;
    }
}

