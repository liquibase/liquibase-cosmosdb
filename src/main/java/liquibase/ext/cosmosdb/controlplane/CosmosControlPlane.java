package liquibase.ext.cosmosdb.controlplane;

import com.azure.cosmos.models.CosmosContainerProperties;
import com.azure.cosmos.models.CosmosStoredProcedureProperties;
import com.azure.cosmos.models.ThroughputProperties;

/**
 * Management ("control plane") operations: creating, replacing and deleting databases, containers and stored
 * procedures. Reading and writing items, and reading metadata, is data plane and stays on the Cosmos SDK client.
 * <p>
 * Microsoft Entra identities cannot perform these operations through the Cosmos data plane, so there are three
 * implementations, chosen from the connection string by {@link ControlPlaneFactory}:
 * <ul>
 *     <li>{@link SdkControlPlane}: Cosmos SDK, used with account key authentication</li>
 *     <li>{@link ArmControlPlane}: Azure Resource Manager, used with Azure Identity</li>
 *     <li>{@link SkippedControlPlane}: performs no management operation, for when the objects are
 *     provisioned elsewhere (Terraform, Bicep, az cli)</li>
 * </ul>
 * The database all operations apply to is the one named in the connection string.
 */
public interface CosmosControlPlane {

    /**
     * Makes sure the connection string database exists.
     */
    void createDatabaseIfNotExists();

    void deleteDatabase();

    /**
     * @param properties   container definition
     * @param throughput   container throughput, may be {@code null}
     * @param skipExisting do not fail if the container already exists
     */
    void createContainer(CosmosContainerProperties properties, ThroughputProperties throughput, boolean skipExisting);

    /**
     * @param properties new container definition, {@code null} to leave it unchanged
     * @param throughput new throughput, {@code null} to leave it unchanged
     */
    void replaceContainer(String containerId, CosmosContainerProperties properties, ThroughputProperties throughput);

    void deleteContainer(String containerId);

    void createStoredProcedure(String containerId, CosmosStoredProcedureProperties properties, boolean replaceExisting);

    void deleteStoredProcedure(String containerId, String procedureId);
}
