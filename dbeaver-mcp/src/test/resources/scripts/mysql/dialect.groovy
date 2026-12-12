import com.mysql.cj.jdbc.JdbcConnection
import dev.felipeflohr.dbeavermcp.dialect.GenericDialectScript
import dev.felipeflohr.dbpeek.api.Column

import java.sql.Connection
import java.time.LocalDate

class MySqlDialect extends GenericDialectScript {

    Set<String> forbiddenFunctions() {
        ['get_lock', 'release_lock', 'release_all_locks'] as Set
    }

    Object normalizeValue(Object value, Column column, Connection connection) {
        if (connection instanceof JdbcConnection && column.typeName() == 'YEAR' && value instanceof LocalDate) {
            return value.year
        }
        value
    }
}

new MySqlDialect()
