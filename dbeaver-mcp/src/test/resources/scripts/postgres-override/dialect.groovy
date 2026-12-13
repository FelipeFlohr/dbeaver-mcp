import dev.felipeflohr.dbeavermcp.dialect.GenericDialectScript
import dev.felipeflohr.dbpeek.api.Column
import dev.felipeflohr.dbpeek.api.Dialect
import dev.felipeflohr.dbpeek.api.ErrorKind

import java.sql.Connection
import java.sql.SQLException

class AuditedPostgresDialect extends GenericDialectScript {

    boolean accepts(String url) {
        officialDialect().accepts(url)
    }

    Map<String, String> connectionProperties(Map<String, String> requested) {
        officialDialect().connectionProperties(requested)
    }

    void beginReadOnlyTransaction(Connection connection) {
        officialDialect().beginReadOnlyTransaction(connection)
    }

    Set<String> forbiddenFunctions() {
        officialDialect().forbiddenFunctions()
    }

    Object normalizeValue(Object value, Column column, Connection connection) {
        officialDialect().normalizeValue(value, column, connection)
    }

    ErrorKind classify(SQLException exception) {
        officialDialect().classify(exception)
    }

    private Dialect officialDialect() {
        official().orElseThrow()
    }
}

new AuditedPostgresDialect()
