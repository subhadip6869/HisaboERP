package app.vercel.originsd.hisaboerp.core.events;

import java.time.Instant;

/**
 * Marker interface for lightweight in-process domain events.
 */
public interface DomainEvent {

    default Instant occurredAt() {
        return Instant.now();
    }
}
