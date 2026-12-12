package dev.felipeflohr.dbeavermcp.catalog;

import org.junit.jupiter.api.Test;

import java.util.List;

import static dev.felipeflohr.dbeavermcp.testsupport.CatalogEntries.entry;
import static dev.felipeflohr.dbeavermcp.testsupport.CatalogEntries.withId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConnectionNamesTest {

    private final CatalogEntry generalErp = entry("General", "erp");
    private final CatalogEntry clientsErp = entry("Clients", "erp");
    private final CatalogEntry generalBilling = entry("General", "billing");

    @Test
    void uniqueNameResolvesAlone() throws UnknownConnectionException {
        assertThat(ConnectionNames.resolve("billing", List.of(generalErp, generalBilling))).isEqualTo(generalBilling);
    }

    @Test
    void duplicatedNameRequiresProject() {
        assertThatThrownBy(() -> ConnectionNames.resolve("erp", List.of(generalErp, clientsErp)))
                .isInstanceOf(UnknownConnectionException.class)
                .hasMessageContaining("ambiguous")
                .hasMessageContaining("General/erp")
                .hasMessageContaining("Clients/erp");
    }

    @Test
    void qualifiedNameAlwaysResolves() throws UnknownConnectionException {
        List<CatalogEntry> entries = List.of(generalErp, clientsErp, generalBilling);

        assertThat(ConnectionNames.resolve("Clients/erp", entries)).isEqualTo(clientsErp);
        assertThat(ConnectionNames.resolve("General/billing", entries)).isEqualTo(generalBilling);
    }

    @Test
    void qualifiedNameWinsOverAConnectionNameContainingSlash() throws UnknownConnectionException {
        CatalogEntry slashed = entry("General", "prod/erp");
        CatalogEntry prodProject = entry("prod", "erp");
        List<CatalogEntry> entries = List.of(slashed, prodProject);

        assertThat(ConnectionNames.resolve("prod/erp", entries)).isEqualTo(prodProject);
        assertThat(ConnectionNames.resolve("General/prod/erp", entries)).isEqualTo(slashed);
        assertThat(ConnectionNames.displayNames(entries))
                .containsEntry(slashed, "General/prod/erp")
                .containsEntry(prodProject, "erp");
    }

    @Test
    void connectionNameContainingSlashResolvesWhenNothingElseClaimsIt() throws UnknownConnectionException {
        CatalogEntry slashed = entry("General", "prod/erp");

        assertThat(ConnectionNames.resolve("prod/erp", List.of(slashed, generalBilling))).isEqualTo(slashed);
        assertThat(ConnectionNames.displayNames(List.of(slashed, generalBilling))).containsEntry(slashed, "prod/erp");
    }

    @Test
    void displayNameNeverCollidesWithAnotherConnectionsQualifiedName() throws UnknownConnectionException {
        CatalogEntry slashed = entry("General", "prod/erp");
        CatalogEntry prodErp = entry("prod", "erp");
        CatalogEntry stagingErp = entry("staging", "erp");
        List<CatalogEntry> entries = List.of(slashed, prodErp, stagingErp);

        assertThat(ConnectionNames.displayNames(entries))
                .containsEntry(slashed, "General/prod/erp")
                .containsEntry(prodErp, "prod/erp")
                .containsEntry(stagingErp, "staging/erp");
        assertThat(ConnectionNames.resolve("prod/erp", entries)).isEqualTo(prodErp);
        assertThat(ConnectionNames.resolve("General/prod/erp", entries)).isEqualTo(slashed);
    }

    @Test
    void sameNameTwiceInOneProjectIsReachableThroughTheConnectionId() throws UnknownConnectionException {
        CatalogEntry first = withId("General", "pg-1", "x");
        CatalogEntry second = withId("General", "pg-2", "x");
        List<CatalogEntry> entries = List.of(first, second);

        assertThat(ConnectionNames.displayNames(entries))
                .containsEntry(first, "General/x [pg-1]")
                .containsEntry(second, "General/x [pg-2]");
        assertThat(ConnectionNames.resolve("General/x [pg-2]", entries)).isEqualTo(second);
        assertThatThrownBy(() -> ConnectionNames.resolve("x", entries))
                .isInstanceOf(UnknownConnectionException.class)
                .hasMessageContaining("General/x [pg-1], General/x [pg-2]");
    }

    @Test
    void unknownNameListsAvailableConnections() {
        assertThatThrownBy(() -> ConnectionNames.resolve("missing", List.of(generalErp, clientsErp, generalBilling)))
                .isInstanceOf(UnknownConnectionException.class)
                .hasMessageContaining("missing")
                .hasMessageContaining("General/erp")
                .hasMessageContaining("Clients/erp")
                .hasMessageContaining("billing");
    }

    @Test
    void unknownNameWithoutConnectionsSaysThereAreNone() {
        assertThatThrownBy(() -> ConnectionNames.resolve("erp", List.of()))
                .isInstanceOf(UnknownConnectionException.class)
                .hasMessageContaining("no connections");
    }

    @Test
    void displayNamesQualifyOnlyDuplicates() {
        assertThat(ConnectionNames.displayNames(List.of(generalErp, clientsErp, generalBilling)))
                .containsEntry(generalErp, "General/erp")
                .containsEntry(clientsErp, "Clients/erp")
                .containsEntry(generalBilling, "billing");
    }
}
