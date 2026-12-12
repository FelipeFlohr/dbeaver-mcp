import dev.felipeflohr.dbeavermcp.dialect.GenericDialectScript

class SqliteDialect extends GenericDialectScript {

    Map<String, String> connectionProperties() {
        ['open_mode': '1']
    }
}

new SqliteDialect()
