package liquibase.ext.cosmosdb.controlplane;

import com.azure.cosmos.CosmosDatabase;
import com.azure.cosmos.models.CosmosContainerProperties;
import com.azure.cosmos.models.CosmosStoredProcedureProperties;
import com.azure.cosmos.models.ThroughputProperties;
import liquibase.ext.cosmosdb.database.CosmosClientProxy;

import static java.util.Objects.nonNull;

/**
 * Control plane backed by the Cosmos SDK, i.e. what this extension has always done. Requires account key
 * authentication: Microsoft Entra identities are not allowed to do this through the Cosmos data plane.
 */
public class SdkControlPlane implements CosmosControlPlane {

    private final CosmosClientProxy client;
    private final String databaseName;

    public SdkControlPlane(final CosmosClientProxy client, final String databaseName) {
        this.client = client;
        this.databaseName = databaseName;
    }

    private CosmosDatabase database() {
        return client.getDatabase(databaseName);
    }

    @Override
    public void createDatabaseIfNotExists() {
        client.createDatabaseIfNotExists(databaseName);
    }

    @Override
    public void deleteDatabase() {
        database().delete();
    }

    @Override
    public void createContainer(final CosmosContainerProperties properties, final ThroughputProperties throughput,
                                final boolean skipExisting) {
        if (skipExisting) {
            database().createContainerIfNotExists(properties, throughput);
        } else {
            database().createContainer(properties, throughput);
        }
    }

    @Override
    public void replaceContainer(final String containerId, final CosmosContainerProperties properties,
                                 final ThroughputProperties throughput) {
        if (nonNull(properties)) {
            database().getContainer(containerId).replace(properties);
        }
        if (nonNull(throughput)) {
            database().getContainer(containerId).replaceThroughput(throughput);
        }
    }

    @Override
    public void deleteContainer(final String containerId) {
        database().getContainer(containerId).delete();
    }

    @Override
    public void createStoredProcedure(final String containerId, final CosmosStoredProcedureProperties properties,
                                      final boolean replaceExisting) {
        final var scripts = database().getContainer(containerId).getScripts();
        if (replaceExisting) {
            //TODO: Not working, not clear why
            scripts.getStoredProcedure(properties.getId()).replace(properties);
        } else {
            scripts.createStoredProcedure(properties);
        }
    }

    @Override
    public void deleteStoredProcedure(final String containerId, final String procedureId) {
        database().getContainer(containerId).getScripts().getStoredProcedure(procedureId).delete();
    }
}
