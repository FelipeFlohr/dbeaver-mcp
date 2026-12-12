import com.mysql.cj.jdbc.JdbcConnection
import dev.felipeflohr.dbeavermcp.dialect.GenericDialectScript
import dev.felipeflohr.dbpeek.api.Column
import dev.felipeflohr.dbpeek.api.ErrorKind

import java.sql.Connection
import java.sql.SQLException
import java.time.LocalDate

class MySqlDialect extends GenericDialectScript {

    private static final Set<Integer> UNKNOWN_IDENTIFIER_CODES = [1054, 1146] as Set
    private static final Set<Integer> PERMISSION_CODES = [1044, 1142, 1143] as Set
    private static final int QUERY_TIMEOUT_CODE = 3024

    Set<String> forbiddenFunctions() {
        ['get_lock', 'release_lock', 'release_all_locks', 'load_file'] as Set
    }

    Object normalizeValue(Object value, Column column, Connection connection) {
        if (connection instanceof JdbcConnection && column.typeName() == 'YEAR' && value instanceof LocalDate) {
            return value.year
        }
        value
    }

    ErrorKind classify(SQLException exception) {
        int code = exception.errorCode
        if (code in UNKNOWN_IDENTIFIER_CODES) {
            return ErrorKind.UNKNOWN_IDENTIFIER
        }
        if (code in PERMISSION_CODES) {
            return ErrorKind.PERMISSION
        }
        code == QUERY_TIMEOUT_CODE ? ErrorKind.TIMEOUT : ErrorKind.OTHER
    }
}

new MySqlDialect()
