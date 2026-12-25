package org.example.repository;

import java.sql.Connection;
import java.sql.SQLException;

final class JdbcTransactions {
    private JdbcTransactions() {
    }

    @FunctionalInterface
    interface Work<T, E extends Exception> {
        T run(Connection connection) throws SQLException, E;
    }

    static <T, E extends Exception> T run(JdbcConnectionFactory factory, Work<T, E> work)
            throws SQLException, E {
        try (Connection connection = factory.openConnection()) {
            connection.setAutoCommit(false);
            try {
                T result = work.run(connection);
                connection.commit();
                return result;
            } catch (Exception | Error failure) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
                throw failure;
            }
        }
    }
}

