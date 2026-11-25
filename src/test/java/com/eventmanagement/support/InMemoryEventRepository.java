package com.eventmanagement.support;

import com.eventmanagement.persistence.DataSnapshot;
import com.eventmanagement.persistence.EventRepository;

import java.io.IOException;
import java.util.List;

/**
 * Test double for {@link EventRepository} that keeps the snapshot in memory.
 *
 * <p>It records how many times data was written and can be told to fail, so tests
 * can prove that the service does not corrupt its in-memory state when the
 * underlying storage rejects a write.</p>
 */
public final class InMemoryEventRepository implements EventRepository {

    private DataSnapshot snapshot;
    private boolean failOnSave;
    private int saveCount;

    public InMemoryEventRepository() {
        this(new DataSnapshot(List.of(), List.of()));
    }

    public InMemoryEventRepository(DataSnapshot snapshot) {
        this.snapshot = snapshot;
    }

    @Override
    public DataSnapshot load() {
        return snapshot;
    }

    @Override
    public void save(DataSnapshot snapshot) throws IOException {
        if (failOnSave) {
            throw new IOException("simulated disk failure");
        }
        this.snapshot = snapshot;
        saveCount++;
    }

    public void failOnSave(boolean fail) {
        this.failOnSave = fail;
    }

    public int saveCount() {
        return saveCount;
    }

    public DataSnapshot snapshot() {
        return snapshot;
    }
}
