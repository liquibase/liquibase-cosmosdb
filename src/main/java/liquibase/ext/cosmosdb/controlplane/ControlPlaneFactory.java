package liquibase.ext.cosmosdb.controlplane;

import liquibase.ext.cosmosdb.database.AzureCredentials;
import liquibase.ext.cosmosdb.database.CosmosClientProxy;
import liquibase.ext.cosmosdb.database.CosmosConnectionString;

import java.util.ArrayList;
import java.util.List;

import static liquibase.ext.cosmosdb.database.CosmosConnectionString.*;

/**
 * Chooses the {@link CosmosControlPlane} from the connection string:
 * <ol>
 *     <li>{@code skipControlPlane=true}: {@link SkippedControlPlane}</li>
 *     <li>{@code useAzureIdentity=true}: {@link ArmControlPlane}, needs {@code subscriptionId},
 *     {@code resourceGroup} and {@code accountName} (the latter is taken from the endpoint if it is a standard
 *     {@code *.documents.azure.com} one)</li>
 *     <li>otherwise: {@link SdkControlPlane}</li>
 * </ol>
 */
public final class ControlPlaneFactory {

    private ControlPlaneFactory() {
    }

    /**
     * Fails fast, before any connection is made, when the connection string cannot be used to manage
     * databases and containers.
     *
     * @throws IllegalArgumentException when Azure Identity is used and ARM parameters are missing
     */
    public static void validate(final CosmosConnectionString connectionString) {
        if (connectionString.isSkipControlPlane() || !connectionString.isUseAzureIdentity()) {
            return;
        }
        final List<String> missing = new ArrayList<>();
        if (connectionString.getSubscriptionId().isEmpty()) {
            missing.add(SUBSCRIPTION_ID_PROPERTY);
        }
        if (connectionString.getResourceGroup().isEmpty()) {
            missing.add(RESOURCE_GROUP_PROPERTY);
        }
        if (connectionString.getAccountName().isEmpty()) {
            missing.add(ACCOUNT_NAME_PROPERTY);
        }
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException(String.format(
                    "%s=true creates databases and containers through Azure Resource Manager, which needs %s. "
                            + "Add them to the connection string, or set %s=true if the database and containers "
                            + "are created outside Liquibase.",
                    USE_AZURE_IDENTITY_PROPERTY, missing, SKIP_CONTROL_PLANE_PROPERTY));
        }
        connectionString.getAzureEnvironment(); // rejects an unknown azureEnvironment
    }

    public static CosmosControlPlane create(final CosmosConnectionString connectionString, final CosmosClientProxy client) {
        final String databaseName = connectionString.getDatabaseName().orElseThrow();
        if (connectionString.isSkipControlPlane()) {
            return new SkippedControlPlane(client, databaseName);
        }
        if (connectionString.isUseAzureIdentity()) {
            validate(connectionString);
            return ArmControlPlane.create(connectionString, AzureCredentials.create(connectionString));
        }
        return new SdkControlPlane(client, databaseName);
    }
}
