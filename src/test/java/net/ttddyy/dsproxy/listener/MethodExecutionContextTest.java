package net.ttddyy.dsproxy.listener;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @author Tadaya Tsuyukubo
 */
class MethodExecutionContextTest {

    @Test
    void nullMethodArgsBecomeEmpty() {
        MethodExecutionContext context = MethodExecutionContext.Builder.create().methodArgs(null).build();
        assertThat(context.getMethodArgs()).isEmpty();

        context.setMethodArgs(new Object[]{"foo"});
        context.setMethodArgs(null);
        assertThat(context.getMethodArgs()).isEmpty();

        assertThat(MethodExecutionContext.Builder.create().build().getMethodArgs()).isEmpty();
    }

}
