package liquibase.ext.cosmosdb.database;

import com.azure.cosmos.ConnectionMode;
import com.azure.cosmos.ConsistencyLevel;
import com.azure.cosmos.CosmosClient;
import com.azure.cosmos.CosmosClientBuilder;
import liquibase.Scope;
import liquibase.exception.DatabaseException;
import liquibase.util.StringUtil;

import java.sql.Connection;
import java.sql.Driver;
import java.sql.DriverPropertyInfo;
import java.util.Optional;
import java.util.Properties;
import java.util.logging.Logger;

import static liquibase.ext.cosmosdb.database.CosmosConnection.LIQUIBASE_EXTENSION_USER_AGENT_SUFFIX;
import static liquibase.ext.cosmosdb.database.CosmosConnectionString.COSMOSDB_PREFIX;

public class CosmosClientDriver implements Driver {

    @Override
    public Connection connect(final String url, final Properties info) {
        //Not applicable for non JDBC DBs
        throw new UnsupportedOperationException("Cannot initiate a SQL Connection for a NoSql DB");
    }

    public CosmosClientProxy connect(final CosmosConnectionString cosmosConnectionString) throws DatabaseException {
        final Optional<ConnectionMode> connectionMode = cosmosConnectionString.getConnectionMode();
        final CosmosClient client;
        try {
            final CosmosClientBuilder builder = new CosmosClientBuilder()
                    .endpoint(cosmosConnectionString.getAccountEndpoint().orElse(""))
                    .consistencyLevel(ConsistencyLevel.EVENTUAL)
                    .userAgentSuffix(LIQUIBASE_EXTENSION_USER_AGENT_SUFFIX);

            if (cosmosConnectionString.isUseAzureIdentity()) {
                builder.credential(AzureCredentials.create(cosmosConnectionString));
            } else {
                builder.key(cosmosConnectionString.getAccountKey().orElse(""));
            }

            connectionMode.ifPresent(mode -> {
                switch (mode) {
                    case DIRECT -> builder.directMode();
                    case GATEWAY -> builder.gatewayMode();
                }
            });

            client = builder.buildClient();
        } catch (final Exception e) {
            final String message = String.format(
                    "Connection could not be established to endpoint: %s, database: %s",
                    cosmosConnectionString.getAccountEndpoint(),
                    cosmosConnectionString.getDatabaseName()
            );

            throw new DatabaseException(message, e);
        }
        return CosmosClientProxy.builder().cosmosClient(client).build();
    }

    @Override
    public boolean acceptsURL(final String url) {
        final String trimmedUrl = StringUtil.trimToEmpty(url);
        return trimmedUrl.startsWith(COSMOSDB_PREFIX);
    }

    @Override
    public DriverPropertyInfo[] getPropertyInfo(final String url, final Properties info) {
        return new DriverPropertyInfo[0];
    }

    @Override
    public int getMajorVersion() {
        return 0;
    }

    @Override
    public int getMinorVersion() {
        return 0;
    }

    @Override
    public boolean jdbcCompliant() {
        return false;
    }

    @Override
    public Logger getParentLogger() {
        return (Logger) Scope.getCurrentScope().getLog(getClass());
    }
}
