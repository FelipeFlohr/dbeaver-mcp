package dev.felipeflohr.dbeavermcp.e2e;

class FirebirdLatestE2EIT extends OfficialDatabaseE2EIT {

    @Override
    protected E2EDatabase database() {
        return FirebirdE2EDatabase.latest();
    }
}
