package liquibase.ext.cosmosdb.controlplane;

import com.azure.core.credential.TokenCredential;
import com.azure.core.management.exception.ManagementException;
import com.azure.core.management.profile.AzureProfile;
import com.azure.cosmos.models.CosmosContainerProperties;
import com.azure.cosmos.models.CosmosStoredProcedureProperties;
import com.azure.cosmos.models.ThroughputProperties;
import com.azure.resourcemanager.cosmos.CosmosManager;
import com.azure.resourcemanager.cosmos.fluent.SqlResourcesClient;
import com.azure.resourcemanager.cosmos.models.SqlContainerCreateUpdateParameters;
import com.azure.resourcemanager.cosmos.models.SqlDatabaseCreateUpdateParameters;
import com.azure.resourcemanager.cosmos.models.SqlDatabaseResource;
import com.azure.resourcemanager.cosmos.models.SqlStoredProcedureCreateUpdateParameters;
import com.azure.resourcemanager.cosmos.models.SqlStoredProcedureResource;
import liquibase.ext.cosmosdb.database.CosmosConnectionString;

import java.util.function.Supplier;

import static java.util.Objects.nonNull;

/**
 * Control plane backed by Azure Resource Manager (provider {@code Microsoft.DocumentDB}). This is what a
 * Microsoft Entra identity has to use to create databases and containers.
 * <p>
 * The calls block until the long running ARM operation completes, so the data plane can use the result
 * straight away. The identity needs an Azure RBAC role on the account that allows writing and deleting
 * {@code sqlDatabases}, {@code sqlDatabases/containers} (and {@code throughputSettings} /
 * {@code storedProcedures} when those are used), as well as a Cosmos data plane role to read and write items.
 */
public class ArmControlPlane implements CosmosControlPlane {

    private final SqlResourcesClient sqlResources;
    private final String resourceGroup;
    private final String accountName;
    private final String databaseName;

    public ArmControlPlane(final SqlResourcesClient sqlResources, final String resourceGroup, final String accountName,
                           final String databaseName) {
        this.sqlResources = sqlResources;
        this.resourceGroup = resourceGroup;
        this.accountName = accountName;
        this.databaseName = databaseName;
    }

    public static ArmControlPlane create(final CosmosConnectionString connectionString, final TokenCredential credential) {
        final AzureProfile profile = new AzureProfile(
                connectionString.getTenantId().orElse(null),
                connectionString.getSubscriptionId().orElseThrow(),
                connectionString.getAzureEnvironment());
        final SqlResourcesClient sqlResources = CosmosManager.authenticate(credential, profile)
                .serviceClient().getSqlResources();
        return new ArmControlPlane(sqlResources,
                connectionString.getResourceGroup().orElseThrow(),
                connectionString.getAccountName().orElseThrow(),
                connectionString.getDatabaseName().orElseThrow());
    }

    @Override
    public void createDatabaseIfNotExists() {
        if (exists(() -> sqlResources.getSqlDatabase(resourceGroup, accountName, databaseName))) {
            return;
        }
        sqlResources.createUpdateSqlDatabase(resourceGroup, accountName, databaseName,
                new SqlDatabaseCreateUpdateParameters().withResource(new SqlDatabaseResource().withId(databaseName)));
    }

    @Override
    public void deleteDatabase() {
        sqlResources.deleteSqlDatabase(resourceGroup, accountName, databaseName);
    }

    @Override
    public void createContainer(final CosmosContainerProperties properties, final ThroughputProperties throughput,
                                final boolean skipExisting) {
        final String containerId = properties.getId();
        if (exists(() -> sqlResources.getSqlContainer(resourceGroup, accountName, databaseName, containerId))) {
            if (skipExisting) {
                return;
            }
            // ARM create is an upsert, the SDK's is not: keep the failure on an existing container
            throw new ControlPlaneException(String.format("Container '%s' already exists in database '%s'", containerId, databaseName));
        }
        sqlResources.createUpdateSqlContainer(resourceGroup, accountName, databaseName, containerId,
                new SqlContainerCreateUpdateParameters()
                        .withResource(ArmModelMapper.toContainerResource(properties))
                        .withOptions(ArmModelMapper.toOptions(throughput)));
    }

    @Override
    public void replaceContainer(final String containerId, final CosmosContainerProperties properties,
                                 final ThroughputProperties throughput) {
        // ARM create/update is an upsert, the SDK's replace is not: without this check a typo in the container id, or
        // a container that was dropped, would silently create a new container and record the change set as applied
        if (!exists(() -> sqlResources.getSqlContainer(resourceGroup, accountName, databaseName, containerId))) {
            throw new ControlPlaneException(String.format("Container '%s' does not exist in database '%s'", containerId, databaseName));
        }
        if (nonNull(properties)) {
            // no options: leaves the current throughput untouched
            sqlResources.createUpdateSqlContainer(resourceGroup, accountName, databaseName, containerId,
                    new SqlContainerCreateUpdateParameters().withResource(ArmModelMapper.toContainerResource(properties)));
        }
        if (nonNull(throughput)) {
            sqlResources.updateSqlContainerThroughput(resourceGroup, accountName, databaseName, containerId,
                    ArmModelMapper.toThroughputUpdate(throughput));
        }
    }

    @Override
    public void deleteContainer(final String containerId) {
        // ARM deletes are idempotent, the SDK's are not: deleting a missing container must fail so the change set is
        // not recorded as applied without having done anything
        if (!exists(() -> sqlResources.getSqlContainer(resourceGroup, accountName, databaseName, containerId))) {
            throw new ControlPlaneException(String.format("Container '%s' does not exist in database '%s'", containerId, databaseName));
        }
        sqlResources.deleteSqlContainer(resourceGroup, accountName, databaseName, containerId);
    }

    @Override
    public void createStoredProcedure(final String containerId, final CosmosStoredProcedureProperties properties,
                                      final boolean replaceExisting) {
        final String procedureId = properties.getId();
        final boolean present = exists(() -> sqlResources.getSqlStoredProcedure(resourceGroup, accountName, databaseName, containerId, procedureId));
        if (!replaceExisting && present) {
            throw new ControlPlaneException(String.format("Stored procedure '%s' already exists in container '%s'", procedureId, containerId));
        }
        // ARM create/update is an upsert, the SDK's replace is not: replacing a procedure that is not there must fail
        // instead of quietly creating it
        if (replaceExisting && !present) {
            throw new ControlPlaneException(String.format("Stored procedure '%s' does not exist in container '%s'", procedureId, containerId));
        }
        sqlResources.createUpdateSqlStoredProcedure(resourceGroup, accountName, databaseName, containerId, procedureId,
                new SqlStoredProcedureCreateUpdateParameters().withResource(
                        new SqlStoredProcedureResource().withId(procedureId).withBody(properties.getBody())));
    }

    @Override
    public void deleteStoredProcedure(final String containerId, final String procedureId) {
        // ARM deletes are idempotent, the SDK's are not: deleting a missing procedure must fail so the change set is
        // not recorded as applied without having done anything
        if (!exists(() -> sqlResources.getSqlStoredProcedure(resourceGroup, accountName, databaseName, containerId, procedureId))) {
            throw new ControlPlaneException(String.format("Stored procedure '%s' does not exist in container '%s'", procedureId, containerId));
        }
        sqlResources.deleteSqlStoredProcedure(resourceGroup, accountName, databaseName, containerId, procedureId);
    }

    private static boolean exists(final Supplier<?> read) {
        try {
            read.get();
            return true;
        } catch (final ManagementException e) {
            if (e.getResponse() != null && e.getResponse().getStatusCode() == 404) {
                return false;
            }
            throw e;
        }
    }
}
