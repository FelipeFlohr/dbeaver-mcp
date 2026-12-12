package dev.felipeflohr.dbeavermcp.e2e;

class Oracle11E2EIT extends OfficialDatabaseE2EIT {

    @Override
    protected E2EDatabase database() {
        return OracleE2EDatabase.oracle11();
    }
}
