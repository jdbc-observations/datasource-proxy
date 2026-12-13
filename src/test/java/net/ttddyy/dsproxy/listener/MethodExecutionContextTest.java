package net.ttddyy.dsproxy.listener;

import net.ttddyy.dsproxy.ConnectionInfo;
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

    @Test
    void connectionGettersDelegateToConnectionInfo() {
        MethodExecutionContext context = MethodExecutionContext.Builder.create().build();
        assertThat(context.getDataSourceName()).isNull();
        assertThat(context.getConnectionId()).isNull();

        ConnectionInfo info = new ConnectionInfo();
        info.setDataSourceName("myDs");
        info.setConnectionId("42");
        context.setConnectionInfo(info);
        assertThat(context.getDataSourceName()).isEqualTo("myDs");
        assertThat(context.getConnectionId()).isEqualTo("42");

        info.setConnectionId("43");
        assertThat(context.getConnectionId()).isEqualTo("43");
    }

}
