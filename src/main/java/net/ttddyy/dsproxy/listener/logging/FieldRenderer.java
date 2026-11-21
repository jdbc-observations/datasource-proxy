package net.ttddyy.dsproxy.listener.logging;

import net.ttddyy.dsproxy.listener.QueryExecutionContext;

/**
 * Writes the value of one log field.
 *
 * @author Tadaya Tsuyukubo
 * @since 2.0
 */
@FunctionalInterface
public interface FieldRenderer {

    void render(QueryExecutionContext ctx, StringBuilder out);
}
