package dev.felipeflohr.dbeavermcp.e2e;

class PostgresLatestE2EIT extends PostgresE2EIT {

    @Override
    protected E2EDatabase database() {
        return new PostgresE2EDatabase("latest");
    }
}
