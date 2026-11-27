package net.ttddyy.dsproxy.listener.logging;

import net.ttddyy.dsproxy.listener.QueryExecutionContext;

/**
 * Writes the value of one log field.
 *
 * @author Tadaya Tsuyukubo
 * @since 2.0.0
 */
@FunctionalInterface
public interface FieldRenderer {

    /**
     * Append the value to {@code out}. In JSON output the appended text is written as a quoted, escaped string.
     */
    void render(QueryExecutionContext ctx, StringBuilder out);
}
