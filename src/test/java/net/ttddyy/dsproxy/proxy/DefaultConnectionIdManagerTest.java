package net.ttddyy.dsproxy.proxy;

import net.ttddyy.dsproxy.ConnectionIdManager;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * @author Tadaya Tsuyukubo
 * @since 1.4.2
 */
class DefaultConnectionIdManagerTest {

    @Test
    void getId() {
        DefaultConnectionIdManager idManager = new DefaultConnectionIdManager();

        assertThat(idManager.getId(null)).isEqualTo("1");
        assertThat(idManager.getId(null)).isEqualTo("2");
        assertThat(idManager.getId(null)).isEqualTo("3");

        Connection conn = mock(Connection.class);
        idManager = new DefaultConnectionIdManager();

        assertThat(idManager.getId(conn)).isEqualTo("1");
        assertThat(idManager.getId(conn)).isEqualTo("2");
        assertThat(idManager.getId(conn)).isEqualTo("3");
    }

    @Test
    void getOpenConnectionIds() {
        DefaultConnectionIdManager idManager = new DefaultConnectionIdManager();

        assertThat(idManager.getOpenConnectionIds()).isEmpty();

        String id1 = idManager.getId(null);
        assertThat(idManager.getOpenConnectionIds()).containsExactly(id1);

        String id2 = idManager.getId(null);
        assertThat(idManager.getOpenConnectionIds()).containsExactly(id1, id2);

        idManager.addClosedId(id2);
        assertThat(idManager.getOpenConnectionIds()).containsExactly(id1);

        idManager.addClosedId(id1);
        assertThat(idManager.getOpenConnectionIds()).isEmpty();

    }

    @Test
    void concurrentOpenCloseAndRead() throws Exception {
        assertConcurrentOpenCloseAndRead(new DefaultConnectionIdManager());
    }

    // Many tasks open and close ids while another thread keeps reading the open ids.
    // Probabilistic: a pass means no race showed up in this run, not that none exists.
    static void assertConcurrentOpenCloseAndRead(ConnectionIdManager manager) throws Exception {
        int tasks = 10_000;
        Connection connection = mock(Connection.class);
        Set<String> ids = ConcurrentHashMap.newKeySet();
        AtomicBoolean stop = new AtomicBoolean();
        AtomicReference<Throwable> readerError = new AtomicReference<>();
        Thread reader = new Thread(() -> {
            try {
                while (!stop.get()) {
                    for (String id : manager.getOpenConnectionIds()) {
                        assertThat(id).isNotNull();
                    }
                }
            } catch (Throwable t) {
                readerError.set(t);
            }
        });
        reader.start();

        // tests compile with release 17: reach the JDK 21 factory reflectively, as QueryCounterWrapTest does
        ExecutorService executor = (ExecutorService) Executors.class.getMethod("newVirtualThreadPerTaskExecutor").invoke(null);
        for (int i = 0; i < tasks; i++) {
            executor.submit(() -> {
                String id = manager.getId(connection);
                ids.add(id);
                manager.addClosedId(id);
            });
        }
        executor.shutdown();
        assertThat(executor.awaitTermination(30, TimeUnit.SECONDS)).isTrue();
        stop.set(true);
        reader.join();

        assertThat(readerError.get()).isNull();
        assertThat(ids).hasSize(tasks);
        assertThat(manager.getOpenConnectionIds()).isEmpty();
    }
}
