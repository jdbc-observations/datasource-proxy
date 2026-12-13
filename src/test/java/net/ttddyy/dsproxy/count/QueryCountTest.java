package net.ttddyy.dsproxy.count;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Test for {@link QueryCount}.
 */
class QueryCountTest {

    @Test
    void sumAddsEveryField() {
        QueryCount a = new QueryCount(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, Duration.ofMillis(12));
        QueryCount b = new QueryCount(100, 200, 300, 400, 500, 600, 700, 800, 900, 1000, 1100, Duration.ofMillis(1200));
        assertThat(QueryCount.sum(List.of(a, b))).isEqualTo(
                new QueryCount(101, 202, 303, 404, 505, 606, 707, 808, 909, 1010, 1111, Duration.ofMillis(1212)));
    }

    @Test
    void sumOfEmptyIsZero() {
        assertThat(QueryCount.sum(List.of())).isEqualTo(QueryCount.ZERO);
    }

}
