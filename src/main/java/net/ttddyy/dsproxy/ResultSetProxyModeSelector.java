package net.ttddyy.dsproxy;

import java.util.List;

/**
 * Chooses the kind of {@link java.sql.ResultSet} proxy for each result set, for example by query. A
 * {@link ResultSetProxyMode} is itself a selector that always chooses that mode.
 *
 * @author Tadaya Tsuyukubo
 * @since 2.0.0
 */
@FunctionalInterface
public interface ResultSetProxyModeSelector {

    /**
     * Called once for each result set proxy to create.
     *
     * @param queries       queries that produced the result set; empty when unknown (e.g. {@code getGeneratedKeys()}
     *                      called before any execution). Unmodifiable.
     * @param generatedKeys {@code true} when the result set is the generated keys of the queries
     * @return kind of proxy; must not be {@code null}
     */
    ResultSetProxyMode select(List<QueryInfo> queries, boolean generatedKeys);

}
