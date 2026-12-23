package liquibase.ext.cosmosdb.database;

import com.azure.cosmos.models.CosmosContainerProperties;
import liquibase.Liquibase;
import liquibase.database.DatabaseFactory;
import liquibase.exception.DatabaseException;
import liquibase.resource.ClassLoaderResourceAccessor;
import liquibase.ext.cosmosdb.AbstractCosmosIntegrationTest;
import liquibase.ext.cosmosdb.controlplane.ControlPlaneException;
import liquibase.ext.cosmosdb.controlplane.SdkControlPlane;
import liquibase.ext.cosmosdb.controlplane.SkippedControlPlane;
import lombok.SneakyThrows;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Runs the SDK and skipped control planes against the emulator. The ARM control plane cannot be run
 * against the emulator, it is covered by mocked unit tests only.
 */
class SkipControlPlaneIT extends AbstractCosmosIntegrationTest {

    private static final String DATABASE = "skipcp_it";
    private static final String CONTAINER = "provisioned";

    private String jsonConnectionString(final boolean skipControlPlane) {
        final CosmosConnectionString base = CosmosConnectionString.fromConnectionString(connectionString);
        final StringBuilder json = new StringBuilder("cosmosdb://{")
                .append("\"accountEndpoint\":\"").append(base.getAccountEndpoint().orElseThrow()).append("\",")
                .append("\"accountKey\":\"").append(base.getAccountKey().orElseThrow()).append("\",")
                .append("\"databaseName\":\"").append(DATABASE).append("\",");
        base.getConnectionMode().ifPresent(mode -> json.append("\"connectionMode\":\"").append(mode.name().toLowerCase()).append("\","));
        return json.append("\"skipControlPlane\":\"").append(skipControlPlane).append("\"}").toString();
    }

    @SneakyThrows
    @AfterEach
    void deleteDatabase() {
        final CosmosConnection connection = new CosmosConnection();
        connection.open(jsonConnectionString(false), driver, driverProperties);
        connection.getControlPlane().deleteDatabase();
        connection.close();
    }

    @SneakyThrows
    @Test
    void skippedControlPlaneNeedsTheDatabaseAndContainersToExist() {
        // nothing exists yet: a skipped control plane must not create the database
        assertThatThrownBy(() -> new CosmosConnection().open(jsonConnectionString(true), driver, driverProperties))
                .isInstanceOf(DatabaseException.class)
                .hasMessageContaining("Database '" + DATABASE + "' does not exist")
                .hasMessageContaining("skipControlPlane=true");

        // provision as an external tool would, here through the SDK control plane
        final CosmosConnection provisioner = new CosmosConnection();
        provisioner.open(jsonConnectionString(false), driver, driverProperties);
        assertThat(provisioner.getControlPlane()).isInstanceOf(SdkControlPlane.class);
        provisioner.getControlPlane().createContainer(new CosmosContainerProperties(CONTAINER, "/null"), null, false);
        provisioner.close();

        final CosmosConnection connection = new CosmosConnection();
        connection.open(jsonConnectionString(true), driver, driverProperties);
        assertThat(connection.getControlPlane()).isInstanceOf(SkippedControlPlane.class);

        // an existing container satisfies createContainer, a missing one does not
        connection.getControlPlane().createContainer(new CosmosContainerProperties(CONTAINER, "/null"), null, false);
        assertThatThrownBy(() -> connection.getControlPlane()
                .createContainer(new CosmosContainerProperties("missing", "/null"), null, false))
                .isInstanceOf(ControlPlaneException.class).hasMessageContaining("Container 'missing' does not exist");

        // everything else fails and changes nothing
        assertThatThrownBy(() -> connection.getControlPlane().deleteContainer(CONTAINER)).isInstanceOf(ControlPlaneException.class);
        assertThatThrownBy(() -> connection.getControlPlane().deleteDatabase()).isInstanceOf(ControlPlaneException.class);
        assertThat(connection.getCosmosDatabase().readAllContainers().stream().map(CosmosContainerProperties::getId))
                .containsExactly(CONTAINER);
        connection.close();
    }

    @SneakyThrows
    @Test
    void updateRunsAgainstDatabaseAndContainersProvisionedOutsideLiquibase() {
        // what the Terraform / az cli samples create: database, changelog (unique key) and lock containers, and the
        // container the changelog refers to
        final CosmosConnection provisioner = new CosmosConnection();
        provisioner.open(jsonConnectionString(false), driver, driverProperties);
        final CosmosContainerProperties changelog = new CosmosContainerProperties("DATABASECHANGELOG", "/null");
        changelog.setUniqueKeyPolicy(new com.azure.cosmos.models.UniqueKeyPolicy().setUniqueKeys(java.util.List.of(
                new com.azure.cosmos.models.UniqueKey(java.util.List.of("/fileName", "/author", "/changeSetId")))));
        provisioner.getControlPlane().createContainer(changelog, null, false);
        provisioner.getControlPlane().createContainer(new CosmosContainerProperties("DATABASECHANGELOGLOCK", "/null"), null, false);
        provisioner.getControlPlane().createContainer(new CosmosContainerProperties(CONTAINER, "/null"), null, false);
        provisioner.close();

        final liquibase.ext.cosmosdb.database.CosmosLiquibaseDatabase database = (liquibase.ext.cosmosdb.database.CosmosLiquibaseDatabase)
                DatabaseFactory.getInstance().openDatabase(jsonConnectionString(true), null, null, null, null);
        try {
            new Liquibase("liquibase/ext/changelog.skip-control-plane.test.xml", new ClassLoaderResourceAccessor(), database).update("");

            final var cosmosDatabase = ((CosmosConnection) database.getConnection()).getCosmosDatabase();
            assertThat(cosmosDatabase.readAllContainers().stream().map(CosmosContainerProperties::getId))
                    .containsExactlyInAnyOrder("DATABASECHANGELOG", "DATABASECHANGELOGLOCK", CONTAINER);
            assertThat(cosmosDatabase.getContainer("DATABASECHANGELOG")
                    .queryItems("SELECT * FROM c", null, java.util.Map.class).stream().count()).isEqualTo(1);
        } finally {
            database.close();
        }
    }
}
