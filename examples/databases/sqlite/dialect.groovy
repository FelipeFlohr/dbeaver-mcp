import dev.felipeflohr.dbeavermcp.dialect.GenericDialectScript
import dev.felipeflohr.dbpeek.api.ErrorKind

import java.sql.SQLException

class SqliteDialect extends GenericDialectScript {

    Map<String, String> connectionProperties() {
        ['open_mode': '1']
    }

    ErrorKind classify(SQLException exception) {
        String message = exception.message ?: ''
        message.contains('no such table') || message.contains('no such column') ? ErrorKind.UNKNOWN_IDENTIFIER : ErrorKind.OTHER
    }
}

new SqliteDialect()
