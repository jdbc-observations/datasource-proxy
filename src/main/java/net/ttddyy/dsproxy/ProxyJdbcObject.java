package net.ttddyy.dsproxy;

/**
 * Provide a method to unwrap the original jdbc object from proxy object.
 *
 * <p>Every proxy a {@link JdbcProxyFactory} creates implements this interface besides its JDBC interface. The proxy
 * handler classes answer its methods, so a factory only has to add it to the proxied interfaces.
 *
 * @author Tadaya Tsuyukubo
 * @see JdbcProxyFactory
 */
public interface ProxyJdbcObject {

    /**
     * Method to return wrapped source object (DataSource, Connection, Statement, PreparedStatement, CallableStatement, ResultSet).
     *
     * @return source object
     */
    Object getTarget();

    /**
     * Retrieve an associated {@link ProxyConfig}.
     * @return an associated {@link ProxyConfig}
     * @since 1.10
     */
    ProxyConfig getProxyConfig();
}
