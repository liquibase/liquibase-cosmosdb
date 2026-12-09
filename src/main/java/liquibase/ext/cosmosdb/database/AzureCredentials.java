package liquibase.ext.cosmosdb.database;

import com.azure.core.credential.TokenCredential;
import com.azure.identity.DefaultAzureCredentialBuilder;

/**
 * Builds the credential used for Azure Identity authentication, for both the Cosmos data plane client and
 * Azure Resource Manager.
 */
public final class AzureCredentials {

    private AzureCredentials() {
    }

    public static TokenCredential create(final CosmosConnectionString connectionString) {
        final DefaultAzureCredentialBuilder builder = new DefaultAzureCredentialBuilder();
        connectionString.getUserManagedIdentity().ifPresent(builder::managedIdentityClientId);
        connectionString.getTenantId().ifPresent(builder::tenantId);
        if (connectionString.getProperty(CosmosConnectionString.AZURE_ENVIRONMENT_PROPERTY).isPresent()) {
            builder.authorityHost(connectionString.getAzureEnvironment().getActiveDirectoryEndpoint());
        }
        return builder.build();
    }
}
