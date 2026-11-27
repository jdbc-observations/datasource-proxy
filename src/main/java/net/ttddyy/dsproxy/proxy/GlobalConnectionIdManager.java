package net.ttddyy.dsproxy.proxy;

import net.ttddyy.dsproxy.ConnectionIdManager;

import java.sql.Connection;
import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * {@link ConnectionIdManager} implementation that generates sequential connection IDs that are unique across all
 * data sources in the JVM.
 *
 * @author Tadaya Tsuyukubo
 * @since 1.6
 */
public class GlobalConnectionIdManager implements ConnectionIdManager {

    private static AtomicLong ID_COUNTER = new AtomicLong(0);

    private final Set<String> openIds = ConcurrentHashMap.newKeySet();

    /**
     * Reset internal id counter.
     */
    public static void resetId() {
        ID_COUNTER.set(0);
    }

    @Override
    public String getId(Connection connection) {
        String id = String.valueOf(ID_COUNTER.incrementAndGet());
        this.openIds.add(id);
        return id;
    }

    @Override
    public void addClosedId(String closedId) {
        this.openIds.remove(closedId);
    }

    @Override
    public Set<String> getOpenConnectionIds() {
        return Collections.unmodifiableSet(this.openIds);
    }

}
