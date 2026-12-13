import dev.felipeflohr.dbeavermcp.dialect.GenericDialectScript

class BrokenDialect extends GenericDialectScript {

    Set<String> forbiddenFunctions() {
        ['get_lock'
    }
}

new BrokenDialect()
