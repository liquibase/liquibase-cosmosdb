package liquibase.ext.cosmosdb.controlplane;

import liquibase.ext.cosmosdb.database.CosmosClientProxy;
import liquibase.ext.cosmosdb.database.CosmosConnectionString;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static liquibase.ext.cosmosdb.database.CosmosConnectionString.fromJsonConnectionString;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class ControlPlaneFactoryTest {

    private static final String ENDPOINT = "\"accountEndpoint\":\"https://acct1.documents.azure.com:443/\",\"databaseName\":\"db1\"";
    private static final String ARM = "\"subscriptionId\":\"sub1\",\"resourceGroup\":\"rg1\"";

    private final CosmosClientProxy client = Mockito.mock(CosmosClientProxy.class);

    private static CosmosConnectionString cs(final String properties) {
        return fromJsonConnectionString("cosmosdb://{" + properties + "}");
    }

    @Test
    void keyAuthenticationUsesTheSdk() {
        final CosmosConnectionString cs = cs(ENDPOINT + ",\"accountKey\":\"k\"");

        assertThat(ControlPlaneFactory.create(cs, client)).isInstanceOf(SdkControlPlane.class);
    }

    @Test
    void skipControlPlaneWinsOverEverythingElse() {
        assertThat(ControlPlaneFactory.create(cs(ENDPOINT + ",\"accountKey\":\"k\",\"skipControlPlane\":\"true\""), client))
                .isInstanceOf(SkippedControlPlane.class);
        assertThat(ControlPlaneFactory.create(cs(ENDPOINT + ",\"useAzureIdentity\":\"true\",\"skipControlPlane\":\"true\""), client))
                .isInstanceOf(SkippedControlPlane.class);
    }

    @Test
    void identityWithArmParametersUsesArm() {
        final CosmosConnectionString cs = cs(ENDPOINT + ",\"useAzureIdentity\":\"true\"," + ARM);

        assertThat(ControlPlaneFactory.create(cs, client)).isInstanceOf(ArmControlPlane.class);
    }

    @Test
    void identityWithoutArmParametersIsRejectedWithAHelpfulMessage() {
        final CosmosConnectionString cs = cs("\"accountEndpoint\":\"https://custom.example.com\",\"databaseName\":\"db1\",\"useAzureIdentity\":\"true\"");

        assertThatIllegalArgumentException().isThrownBy(() -> ControlPlaneFactory.validate(cs))
                .withMessageContaining("subscriptionId")
                .withMessageContaining("resourceGroup")
                .withMessageContaining("accountName")
                .withMessageContaining("skipControlPlane");
    }

    @Test
    void accountNameIsTakenFromAStandardEndpoint() {
        assertThatCode(() -> ControlPlaneFactory.validate(cs(ENDPOINT + ",\"useAzureIdentity\":\"true\"," + ARM))).doesNotThrowAnyException();
    }

    @Test
    void anUnknownAzureEnvironmentIsRejected() {
        final CosmosConnectionString cs = cs(ENDPOINT + ",\"useAzureIdentity\":\"true\"," + ARM + ",\"azureEnvironment\":\"mars\"");

        assertThatIllegalArgumentException().isThrownBy(() -> ControlPlaneFactory.validate(cs)).withMessageContaining("azureEnvironment");
    }

    @Test
    void identityDoesNotNeedArmParametersWhenTheControlPlaneIsSkipped() {
        assertThatCode(() -> ControlPlaneFactory.validate(cs(ENDPOINT + ",\"useAzureIdentity\":\"true\",\"skipControlPlane\":\"true\""))).doesNotThrowAnyException();
    }
}
