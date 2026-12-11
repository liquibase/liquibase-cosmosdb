package liquibase.ext.cosmosdb.controlplane;

import com.azure.cosmos.CosmosDatabase;
import com.azure.cosmos.models.CosmosContainerProperties;
import com.azure.cosmos.models.CosmosStoredProcedureProperties;
import com.azure.cosmos.util.CosmosPagedIterable;
import liquibase.ext.cosmosdb.database.CosmosClientProxy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doThrow;

@ExtendWith(MockitoExtension.class)
class SkippedControlPlaneTest {

    @Mock
    private CosmosClientProxy client;
    @Mock
    private CosmosDatabase database;
    @Mock
    private CosmosPagedIterable<CosmosContainerProperties> containers;

    private SkippedControlPlane controlPlane;

    @BeforeEach
    void setUp() {
        controlPlane = new SkippedControlPlane(client, "db1");
        lenient().when(client.getDatabase("db1")).thenReturn(database);
    }

    @Test
    void createDatabaseIfNotExistsOnlyChecksTheDatabaseExists() {
        assertThatCode(controlPlane::createDatabaseIfNotExists).doesNotThrowAnyException();

        verify(database).read();
        verifyNoMoreInteractions(database);
    }

    @Test
    void createDatabaseIfNotExistsFailsWithClearMessageWhenDatabaseIsMissing() {
        doThrow(new IllegalStateException("404")).when(database).read();

        assertThatThrownBy(controlPlane::createDatabaseIfNotExists)
                .isInstanceOf(ControlPlaneException.class)
                .hasMessageContaining("Database 'db1' does not exist")
                .hasMessageContaining("skipControlPlane=true");
    }

    @Test
    void createContainerIsSatisfiedByAnExistingContainer() {
        when(database.readAllContainers()).thenReturn(containers);
        when(containers.stream()).thenReturn(Stream.of(new CosmosContainerProperties("c1", "/pk")));

        assertThatCode(() -> controlPlane.createContainer(new CosmosContainerProperties("c1", "/pk"), null, false))
                .doesNotThrowAnyException();
    }

    @Test
    void createContainerFailsWhenTheContainerWasNotProvisioned() {
        when(database.readAllContainers()).thenReturn(containers);
        when(containers.stream()).thenReturn(Stream.of(new CosmosContainerProperties("other", "/pk")));

        assertThatThrownBy(() -> controlPlane.createContainer(new CosmosContainerProperties("c1", "/pk"), null, true))
                .isInstanceOf(ControlPlaneException.class)
                .hasMessageContaining("Container 'c1' does not exist in database 'db1'");
    }

    @Test
    void everythingElseIsRefusedInsteadOfSilentlyDoingNothing() {
        assertThatThrownBy(controlPlane::deleteDatabase).isInstanceOf(ControlPlaneException.class);
        assertThatThrownBy(() -> controlPlane.deleteContainer("c1")).isInstanceOf(ControlPlaneException.class);
        assertThatThrownBy(() -> controlPlane.replaceContainer("c1", null, null)).isInstanceOf(ControlPlaneException.class);
        assertThatThrownBy(() -> controlPlane.deleteStoredProcedure("c1", "p1")).isInstanceOf(ControlPlaneException.class);
        assertThatThrownBy(() -> controlPlane.createStoredProcedure("c1", new CosmosStoredProcedureProperties("p1", "body"), false))
                .isInstanceOf(ControlPlaneException.class);
    }
}
