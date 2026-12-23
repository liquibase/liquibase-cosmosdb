package liquibase.ext.cosmosdb.database;

import com.azure.core.util.UrlBuilder;
import com.azure.core.management.AzureEnvironment;
import com.azure.cosmos.ConnectionMode;
import com.fasterxml.jackson.core.JsonProcessingException;
import liquibase.util.StringUtil;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static liquibase.ext.cosmosdb.statement.JsonUtils.OBJECT_MAPPER;

@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class CosmosConnectionString {

    public static final String ACCOUNT_ENDPOINT_PROPERTY = "accountEndpoint";
    public static final String ACCOUNT_KEY_PROPERTY = "accountKey";
    public static final String DATABASE_NAME_PROPERTY = "databaseName";
    public static final String CONNECTION_MODE_PROPERTY = "connectionMode";
    public static final String USE_AZURE_IDENTITY_PROPERTY = "useAzureIdentity";
    public static final String AZURE_USER_IDENTITY_PROPERTY = "user";
    public static final String SKIP_CONTROL_PLANE_PROPERTY = "skipControlPlane";
    public static final String SUBSCRIPTION_ID_PROPERTY = "subscriptionId";
    public static final String RESOURCE_GROUP_PROPERTY = "resourceGroup";
    public static final String ACCOUNT_NAME_PROPERTY = "accountName";
    public static final String TENANT_ID_PROPERTY = "tenantId";
    public static final String AZURE_ENVIRONMENT_PROPERTY = "azureEnvironment";

    private static final Pattern ACCOUNT_NAME_FROM_ENDPOINT = Pattern.compile("^https?://([^./:]+)\\.documents\\.");

    public static final String COSMOSDB_PREFIX = "cosmosdb://";
    public static final String COSMOSDB_JSON_PREFIX = COSMOSDB_PREFIX + "{";
    public static final String HTTPS_PREFIX = "https://";

    @Getter
    private final String connectionString;

    @Getter
    private final Map<String, String> properties;

    public String toUrl() {
        try {
            Map<String, String> editedProperties = new HashMap<>(properties);
            editedProperties.computeIfPresent(ACCOUNT_KEY_PROPERTY, (key, value) -> {
                return "*****";
            });
            return COSMOSDB_PREFIX + OBJECT_MAPPER.writer().writeValueAsString(editedProperties);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Could not parse connection Json String: ", e);
        }
    }

    public static CosmosConnectionString fromConnectionString(final String connectionString) {
        if (StringUtil.isEmpty(StringUtil.trimToNull(connectionString)) || !connectionString.startsWith(COSMOSDB_PREFIX)) {
            throw new IllegalArgumentException("connectionString should not be empty and has to start with: " + COSMOSDB_PREFIX);
        }
        if (connectionString.startsWith(COSMOSDB_JSON_PREFIX)) {
            return fromJsonConnectionString(connectionString);
        } else {
            return fromUrlConnectionString(connectionString);
        }
    }

    public static CosmosConnectionString fromValues(final String accountEndpoint, final String accountKey, final String databaseName) {
        final Map<String, String> properties = new HashMap<>();
        properties.put(ACCOUNT_ENDPOINT_PROPERTY, accountEndpoint);
        properties.put(ACCOUNT_KEY_PROPERTY, accountKey);
        properties.put(DATABASE_NAME_PROPERTY, databaseName);
        return new CosmosConnectionString(null, properties);
    }

    public static CosmosConnectionString fromJsonConnectionString(final String jsonConnectionString) {
        if (StringUtil.isEmpty(StringUtil.trimToNull(jsonConnectionString)) || !jsonConnectionString.startsWith(COSMOSDB_JSON_PREFIX)) {
            throw new IllegalArgumentException("jsonConnectionString should not be empty and has to start with: " + COSMOSDB_JSON_PREFIX);
        }

        try {
            final String json = jsonConnectionString.replaceFirst(COSMOSDB_PREFIX, "");

            @SuppressWarnings("unchecked")
            final Map<String, String> properties = OBJECT_MAPPER.readValue(json, Map.class);

            return new CosmosConnectionString(jsonConnectionString, Optional.ofNullable(properties).orElse(Collections.emptyMap()));
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Could not parse connection Json String: ", e);
        }
    }

    public static CosmosConnectionString fromUrlConnectionString(final String url) {
        if (StringUtil.isEmpty(StringUtil.trimToNull(url)) || !url.startsWith(COSMOSDB_PREFIX)) {
            throw new IllegalArgumentException("Url should not be empty and has to start with: " + COSMOSDB_PREFIX);
        }

        try {
            int beginIndex = url.indexOf(':', COSMOSDB_PREFIX.length());
            int endIndex = url.indexOf('@', beginIndex + 1);
            final String accountKey = url.substring(beginIndex + 1, endIndex);

            final String httpsUrl = HTTPS_PREFIX + url.substring(endIndex +1 );

            final UrlBuilder urlBuilder = UrlBuilder.parse(httpsUrl);
            final Map<String, String> properties = new HashMap<>(urlBuilder.getQuery());
            urlBuilder.setQuery(null);

            final String databaseName = urlBuilder.getPath().replace("/", "");
            urlBuilder.setPath(null);

            properties.put(ACCOUNT_ENDPOINT_PROPERTY, urlBuilder.toString());
            properties.put(ACCOUNT_KEY_PROPERTY, accountKey);
            properties.put(DATABASE_NAME_PROPERTY, databaseName);

            return new CosmosConnectionString(url, properties);
        } catch (Exception e) {
            throw new IllegalArgumentException("Could not parse connection Url String: ", e);
        }
    }

    public Optional<String> getProperty(final String propertyName) {
        return Optional.ofNullable(properties.get(propertyName));
    }

    public Optional<String> getAccountEndpoint() {
        return getProperty(ACCOUNT_ENDPOINT_PROPERTY);
    }

    public Optional<String> getAccountKey() {
        return getProperty(ACCOUNT_KEY_PROPERTY);
    }

    public Optional<String> getDatabaseName() {
        return getProperty(DATABASE_NAME_PROPERTY);
    }

    public Optional<ConnectionMode> getConnectionMode() {
        return getProperty(CONNECTION_MODE_PROPERTY)
                .map(StringUtil::trimToNull)
                .map(value -> {
                    try {
                        return ConnectionMode.valueOf(value.toUpperCase(Locale.ROOT));
                    } catch (IllegalArgumentException e) {
                        throw new IllegalArgumentException("Invalid connectionMode: '" + value + "'. Valid values are: gateway, direct.", e);
                    }
                });
    }

    public Optional<Boolean> getUseAzureIdentity() {
        return getProperty(USE_AZURE_IDENTITY_PROPERTY)
                .map(Boolean::valueOf);
    }

    public boolean isUseAzureIdentity() {
        return getUseAzureIdentity().orElse(false);
    }

    public Optional<String> getUserManagedIdentity() {
        return getProperty(AZURE_USER_IDENTITY_PROPERTY);
    }

    /**
     * {@code true} when databases and containers are created outside Liquibase (Terraform, Bicep, az cli ...)
     * and no control plane operation must be performed. Defaults to {@code false}.
     */
    public boolean isSkipControlPlane() {
        return getProperty(SKIP_CONTROL_PLANE_PROPERTY).map(StringUtil::trimToNull).map(Boolean::parseBoolean).orElse(false);
    }

    /**
     * Azure Resource Manager parameters, needed to create databases and containers with Azure Identity.
     */
    public Optional<String> getSubscriptionId() {
        return getProperty(SUBSCRIPTION_ID_PROPERTY).map(StringUtil::trimToNull);
    }

    public Optional<String> getResourceGroup() {
        return getProperty(RESOURCE_GROUP_PROPERTY).map(StringUtil::trimToNull);
    }

    /**
     * The Cosmos account name: the {@code accountName} property, otherwise taken from a standard
     * {@code https://<account>.documents.azure.com} endpoint.
     */
    public Optional<String> getAccountName() {
        final Optional<String> explicit = getProperty(ACCOUNT_NAME_PROPERTY).map(StringUtil::trimToNull);
        if (explicit.isPresent()) {
            return explicit;
        }
        return getAccountEndpoint().map(ACCOUNT_NAME_FROM_ENDPOINT::matcher).filter(Matcher::find).map(m -> m.group(1));
    }

    public Optional<String> getTenantId() {
        return getProperty(TENANT_ID_PROPERTY).map(StringUtil::trimToNull);
    }

    /**
     * The Azure cloud: public ({@code azureCloud}, the default), {@code azureUSGovernment} or {@code azureChinaCloud}.
     */
    public AzureEnvironment getAzureEnvironment() {
        final String value = getProperty(AZURE_ENVIRONMENT_PROPERTY).map(StringUtil::trimToNull)
                .map(v -> v.toLowerCase(Locale.ROOT)).orElse("azurecloud");
        return switch (value) {
            case "azurecloud", "azure", "public" -> AzureEnvironment.AZURE;
            case "azureusgovernment", "usgovernment" -> AzureEnvironment.AZURE_US_GOVERNMENT;
            case "azurechinacloud", "china" -> AzureEnvironment.AZURE_CHINA;
            default -> throw new IllegalArgumentException("Invalid " + AZURE_ENVIRONMENT_PROPERTY + ": '" + value
                    + "'. Valid values are: azureCloud, azureUSGovernment, azureChinaCloud.");
        };
    }

}
