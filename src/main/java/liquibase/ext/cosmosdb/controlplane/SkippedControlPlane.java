package liquibase.ext.cosmosdb.controlplane;

import com.azure.cosmos.models.CosmosContainerProperties;
import com.azure.cosmos.models.CosmosStoredProcedureProperties;
import com.azure.cosmos.models.ThroughputProperties;
import liquibase.Scope;
import liquibase.ext.cosmosdb.database.CosmosClientProxy;

import liquibase.logging.Logger;

/**
 * Used when {@code skipControlPlane} is {@code true}: the database and containers are provisioned outside
 * Liquibase (Terraform, Bicep, az cli ...) and Liquibase only works with the items in them.
 * <p>
 * No management operation is performed. What the extension needs in order to run is verified instead, and
 * a clear error is raised when it is missing:
 * <ul>
 *     <li>{@link #createDatabaseIfNotExists()} checks the database exists</li>
 *     <li>{@link #createContainer} is satisfied by the container already existing (this covers the changelog
 *     and lock containers, and {@code createContainer} changes whose container was provisioned externally)</li>
 *     <li>everything else (replace, delete, stored procedures) fails rather than being silently marked as
 *     applied without having done anything</li>
 * </ul>
 */
public class SkippedControlPlane implements CosmosControlPlane {

    private static final String HINT = "The control plane is skipped (skipControlPlane=true): databases and containers "
            + "must be provisioned outside Liquibase. See the README for sample Terraform and az cli definitions.";

    private final Logger log = Scope.getCurrentScope().getLog(getClass());
    private final CosmosClientProxy client;
    private final String databaseName;

    public SkippedControlPlane(final CosmosClientProxy client, final String databaseName) {
        this.client = client;
        this.databaseName = databaseName;
    }

    @Override
    public void createDatabaseIfNotExists() {
        try {
            client.getDatabase(databaseName).read();
        } catch (final Exception e) {
            throw new ControlPlaneException(String.format(
                    "Database '%s' does not exist or is not accessible. %s", databaseName, HINT), e);
        }
        log.fine("Control plane skipped, using existing database " + databaseName);
    }

    @Override
    public void createContainer(final CosmosContainerProperties properties, final ThroughputProperties throughput,
                                final boolean skipExisting) {
        final String containerId = properties.getId();
        final boolean exists = client.getDatabase(databaseName).readAllContainers().stream()
                .anyMatch(c -> containerId.equals(c.getId()));
        if (!exists) {
            throw new ControlPlaneException(String.format(
                    "Container '%s' does not exist in database '%s'. %s", containerId, databaseName, HINT));
        }
        log.info(String.format("Control plane skipped, using existing container '%s'. Its definition is not verified.", containerId));
    }

    @Override
    public void deleteDatabase() {
        throw unsupported("delete database " + databaseName);
    }

    @Override
    public void replaceContainer(final String containerId, final CosmosContainerProperties properties,
                                 final ThroughputProperties throughput) {
        throw unsupported("replace container " + containerId);
    }

    @Override
    public void deleteContainer(final String containerId) {
        throw unsupported("delete container " + containerId);
    }

    @Override
    public void createStoredProcedure(final String containerId, final CosmosStoredProcedureProperties properties,
                                      final boolean replaceExisting) {
        throw unsupported("create stored procedure " + properties.getId() + " in container " + containerId);
    }

    @Override
    public void deleteStoredProcedure(final String containerId, final String procedureId) {
        throw unsupported("delete stored procedure " + procedureId + " in container " + containerId);
    }

    private static ControlPlaneException unsupported(final String operation) {
        return new ControlPlaneException("Cannot " + operation + ". " + HINT);
    }
}
