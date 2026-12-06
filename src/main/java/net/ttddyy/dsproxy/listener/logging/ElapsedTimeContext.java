package net.ttddyy.dsproxy.listener.logging;

import net.ttddyy.dsproxy.QueryInfo;
import net.ttddyy.dsproxy.StatementType;
import net.ttddyy.dsproxy.listener.QueryExecutionContext;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Duration;
import java.util.List;

/**
 * View of a {@link QueryExecutionContext} that reports a given elapsed time, leaving the shared context untouched.
 *
 * @author Tadaya Tsuyukubo
 * @since 2.0.0
 */
final class ElapsedTimeContext implements QueryExecutionContext {

    private final QueryExecutionContext delegate;
    private final Duration elapsedTime;

    ElapsedTimeContext(QueryExecutionContext delegate, Duration elapsedTime) {
        this.delegate = delegate;
        this.elapsedTime = elapsedTime;
    }

    @Override
    public Duration getElapsedTime() {
        return this.elapsedTime;
    }

    @Override
    public @Nullable String getDataSourceName() {
        return this.delegate.getDataSourceName();
    }

    @Override
    public @Nullable String getConnectionId() {
        return this.delegate.getConnectionId();
    }

    @Override
    public int getIsolationLevel() {
        return this.delegate.getIsolationLevel();
    }

    @Override
    public @Nullable Method getMethod() {
        return this.delegate.getMethod();
    }

    @Override
    public @Nullable Object[] getMethodArgs() {
        return this.delegate.getMethodArgs();
    }

    @Override
    public @Nullable Object getResult() {
        return this.delegate.getResult();
    }

    @Override
    public @Nullable Throwable getThrowable() {
        return this.delegate.getThrowable();
    }

    @Override
    public boolean isSuccess() {
        return this.delegate.isSuccess();
    }

    @Override
    public @Nullable StatementType getStatementType() {
        return this.delegate.getStatementType();
    }

    @Override
    public boolean isBatch() {
        return this.delegate.isBatch();
    }

    @Override
    public int getBatchSize() {
        return this.delegate.getBatchSize();
    }

    @Override
    public @Nullable Statement getStatement() {
        return this.delegate.getStatement();
    }

    @Override
    public @Nullable ResultSet getGeneratedKeys() {
        return this.delegate.getGeneratedKeys();
    }

    @Override
    public List<QueryInfo> getQueries() {
        return this.delegate.getQueries();
    }

    @Override
    public <T> @Nullable T getCustomValue(String key, Class<T> type) {
        return this.delegate.getCustomValue(key, type);
    }

    @Override
    public void addCustomValue(String key, Object value) {
        this.delegate.addCustomValue(key, value);
    }
}
