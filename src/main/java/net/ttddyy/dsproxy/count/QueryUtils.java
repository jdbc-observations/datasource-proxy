package net.ttddyy.dsproxy.count;

import org.jspecify.annotations.Nullable;

import net.ttddyy.dsproxy.count.QueryType;

/**
 * @author Tadaya Tsuyukubo
 */
public class QueryUtils {
    public static @Nullable String removeCommentAndWhiteSpace(@Nullable String query) {
        if (query == null) {
            return null;
        }
        return query.replaceAll("--.*\n", "").replaceAll("\n", "").replaceAll("/\\*.*\\*/", "").trim();
    }

    /**
     * Returns type of query from given query string.
     *
     * @param query a query string
     * @return type of query
     * @since 1.4
     */
    public static QueryType getQueryType(@Nullable String query) {

        final String trimmedQuery = removeCommentAndWhiteSpace(query);
        if (trimmedQuery == null || trimmedQuery.length() < 1) {
            return QueryType.OTHER;
        }

        final char firstChar = trimmedQuery.charAt(0);
        return switch (firstChar) {
            case 'S', 's' -> QueryType.SELECT;
            case 'I', 'i' -> QueryType.INSERT;
            case 'U', 'u' -> QueryType.UPDATE;
            case 'D', 'd' -> QueryType.DELETE;
            default -> QueryType.OTHER;
        };
    }

}
