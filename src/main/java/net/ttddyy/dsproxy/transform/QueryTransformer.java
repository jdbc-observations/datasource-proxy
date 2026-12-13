package net.ttddyy.dsproxy.transform;

/**
 * Interceptor that can transform the query statement.
 *
 * @author Tadaya Tsuyukubo
 * @since 1.2
 */
public interface QueryTransformer {

    /** Returns the query unchanged. */
    QueryTransformer DEFAULT = TransformInfo::getQuery;

    String transformQuery(TransformInfo transformInfo);
}
