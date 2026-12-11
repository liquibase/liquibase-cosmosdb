package liquibase.ext.cosmosdb.controlplane;

import com.azure.core.http.HttpResponse;
import com.azure.core.management.exception.ManagementException;
import com.azure.cosmos.models.CosmosContainerProperties;
import com.azure.cosmos.models.CosmosStoredProcedureProperties;
import com.azure.cosmos.models.ThroughputProperties;
import com.azure.resourcemanager.cosmos.fluent.SqlResourcesClient;
import com.azure.resourcemanager.cosmos.models.SqlContainerCreateUpdateParameters;
import com.azure.resourcemanager.cosmos.models.SqlDatabaseCreateUpdateParameters;
import com.azure.resourcemanager.cosmos.models.SqlStoredProcedureCreateUpdateParameters;
import com.azure.resourcemanager.cosmos.models.ThroughputSettingsUpdateParameters;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ArmControlPlaneTest {

    private static final String RG = "rg1";
    private static final String ACCOUNT = "acct1";
    private static final String DB = "db1";

    @Mock
    private SqlResourcesClient sql;

    private ArmControlPlane controlPlane;

    @BeforeEach
    void setUp() {
        controlPlane = new ArmControlPlane(sql, RG, ACCOUNT, DB);
    }

    private static ManagementException notFound() {
        final HttpResponse response = org.mockito.Mockito.mock(HttpResponse.class);
        when(response.getStatusCode()).thenReturn(404);
        return new ManagementException("not found", response);
    }

    @Test
    void createDatabaseIsSkippedWhenItExists() {
        controlPlane.createDatabaseIfNotExists();

        verify(sql).getSqlDatabase(RG, ACCOUNT, DB);
        verify(sql, never()).createUpdateSqlDatabase(any(), any(), any(), any());
    }

    @Test
    void createDatabaseWhenMissing() {
        final ManagementException notFound = notFound();
        when(sql.getSqlDatabase(RG, ACCOUNT, DB)).thenThrow(notFound);

        controlPlane.createDatabaseIfNotExists();

        final ArgumentCaptor<SqlDatabaseCreateUpdateParameters> parameters = ArgumentCaptor.forClass(SqlDatabaseCreateUpdateParameters.class);
        verify(sql).createUpdateSqlDatabase(org.mockito.ArgumentMatchers.eq(RG), org.mockito.ArgumentMatchers.eq(ACCOUNT),
                org.mockito.ArgumentMatchers.eq(DB), parameters.capture());
        assertThat(parameters.getValue().resource().id()).isEqualTo(DB);
    }

    @Test
    void errorsOtherThanNotFoundArePropagated() {
        final HttpResponse response = org.mockito.Mockito.mock(HttpResponse.class);
        when(response.getStatusCode()).thenReturn(403);
        final ManagementException forbidden = new ManagementException("forbidden", response);
        when(sql.getSqlDatabase(RG, ACCOUNT, DB)).thenThrow(forbidden);

        assertThatThrownBy(controlPlane::createDatabaseIfNotExists).isInstanceOf(ManagementException.class);
    }

    @Test
    void createContainerSendsDefinitionAndThroughput() {
        final ManagementException notFound = notFound();
        when(sql.getSqlContainer(RG, ACCOUNT, DB, "c1")).thenThrow(notFound);

        controlPlane.createContainer(new CosmosContainerProperties("c1", "/pk"), ThroughputProperties.createManualThroughput(400), false);

        final ArgumentCaptor<SqlContainerCreateUpdateParameters> parameters = ArgumentCaptor.forClass(SqlContainerCreateUpdateParameters.class);
        verify(sql).createUpdateSqlContainer(org.mockito.ArgumentMatchers.eq(RG), org.mockito.ArgumentMatchers.eq(ACCOUNT),
                org.mockito.ArgumentMatchers.eq(DB), org.mockito.ArgumentMatchers.eq("c1"), parameters.capture());
        assertThat(parameters.getValue().resource().id()).isEqualTo("c1");
        assertThat(parameters.getValue().resource().partitionKey().paths()).containsExactly("/pk");
        assertThat(parameters.getValue().options().throughput()).isEqualTo(400);
    }

    @Test
    void createExistingContainerIsSkippedWhenSkipExisting() {
        controlPlane.createContainer(new CosmosContainerProperties("c1", "/pk"), null, true);

        verify(sql, never()).createUpdateSqlContainer(any(), any(), any(), any(), any());
    }

    @Test
    void createExistingContainerFailsWhenNotSkipExisting() {
        assertThatThrownBy(() -> controlPlane.createContainer(new CosmosContainerProperties("c1", "/pk"), null, false))
                .isInstanceOf(ControlPlaneException.class)
                .hasMessageContaining("already exists");

        verify(sql, never()).createUpdateSqlContainer(any(), any(), any(), any(), any());
    }

    @Test
    void replaceContainerFailsInsteadOfCreatingAMissingContainer() {
        final ManagementException notFound = notFound();
        when(sql.getSqlContainer(RG, ACCOUNT, DB, "typo")).thenThrow(notFound);

        assertThatThrownBy(() -> controlPlane.replaceContainer("typo", new CosmosContainerProperties("typo", "/pk"), null))
                .isInstanceOf(ControlPlaneException.class)
                .hasMessageContaining("Container 'typo' does not exist in database 'db1'");
        assertThatThrownBy(() -> controlPlane.replaceContainer("typo", null, ThroughputProperties.createManualThroughput(400)))
                .isInstanceOf(ControlPlaneException.class);

        verify(sql, never()).createUpdateSqlContainer(any(), any(), any(), any(), any());
        verify(sql, never()).updateSqlContainerThroughput(any(), any(), any(), any(), any());
    }

    @Test
    void replaceContainerThroughputOnlyDoesNotRewriteTheContainer() {
        controlPlane.replaceContainer("c1", null, ThroughputProperties.createAutoscaledThroughput(4000));

        final ArgumentCaptor<ThroughputSettingsUpdateParameters> parameters = ArgumentCaptor.forClass(ThroughputSettingsUpdateParameters.class);
        verify(sql).updateSqlContainerThroughput(org.mockito.ArgumentMatchers.eq(RG), org.mockito.ArgumentMatchers.eq(ACCOUNT),
                org.mockito.ArgumentMatchers.eq(DB), org.mockito.ArgumentMatchers.eq("c1"), parameters.capture());
        assertThat(parameters.getValue().resource().autoscaleSettings().maxThroughput()).isEqualTo(4000);
        verify(sql, never()).createUpdateSqlContainer(any(), any(), any(), any(), any());
    }

    @Test
    void deletes() {
        controlPlane.deleteContainer("c1");
        controlPlane.deleteDatabase();
        controlPlane.deleteStoredProcedure("c1", "p1");

        verify(sql).deleteSqlContainer(RG, ACCOUNT, DB, "c1");
        verify(sql).deleteSqlDatabase(RG, ACCOUNT, DB);
        verify(sql).deleteSqlStoredProcedure(RG, ACCOUNT, DB, "c1", "p1");
    }

    @Test
    void createStoredProcedureWithReplaceExistingUpserts() {
        controlPlane.createStoredProcedure("c1", new CosmosStoredProcedureProperties("p1", "function(){}"), true);

        final ArgumentCaptor<SqlStoredProcedureCreateUpdateParameters> parameters = ArgumentCaptor.forClass(SqlStoredProcedureCreateUpdateParameters.class);
        verify(sql).createUpdateSqlStoredProcedure(org.mockito.ArgumentMatchers.eq(RG), org.mockito.ArgumentMatchers.eq(ACCOUNT),
                org.mockito.ArgumentMatchers.eq(DB), org.mockito.ArgumentMatchers.eq("c1"), org.mockito.ArgumentMatchers.eq("p1"), parameters.capture());
        assertThat(parameters.getValue().resource().body()).isEqualTo("function(){}");
    }

    @Test
    void createExistingStoredProcedureFailsWithoutReplaceExisting() {
        assertThatThrownBy(() -> controlPlane.createStoredProcedure("c1", new CosmosStoredProcedureProperties("p1", "body"), false))
                .isInstanceOf(ControlPlaneException.class)
                .hasMessageContaining("already exists");
    }

    @Test
    void replacingAMissingStoredProcedureFailsInsteadOfCreatingIt() {
        final ManagementException notFound = notFound();
        when(sql.getSqlStoredProcedure(RG, ACCOUNT, DB, "c1", "ghost")).thenThrow(notFound);

        assertThatThrownBy(() -> controlPlane.createStoredProcedure("c1", new CosmosStoredProcedureProperties("ghost", "body"), true))
                .isInstanceOf(ControlPlaneException.class)
                .hasMessageContaining("Stored procedure 'ghost' does not exist in container 'c1'");

        verify(sql, never()).createUpdateSqlStoredProcedure(any(), any(), any(), any(), any(), any());
    }

    @Test
    void createStoredProcedureCreatesAMissingOneWithoutReplaceExisting() {
        final ManagementException notFound = notFound();
        when(sql.getSqlStoredProcedure(RG, ACCOUNT, DB, "c1", "p2")).thenThrow(notFound);

        controlPlane.createStoredProcedure("c1", new CosmosStoredProcedureProperties("p2", "body"), false);

        verify(sql).createUpdateSqlStoredProcedure(any(), any(), any(), any(), any(), any());
    }

    @Test
    void deletingAMissingStoredProcedureFails() {
        final ManagementException notFound = notFound();
        when(sql.getSqlStoredProcedure(RG, ACCOUNT, DB, "c1", "ghost")).thenThrow(notFound);

        assertThatThrownBy(() -> controlPlane.deleteStoredProcedure("c1", "ghost"))
                .isInstanceOf(ControlPlaneException.class)
                .hasMessageContaining("Stored procedure 'ghost' does not exist in container 'c1'");

        verify(sql, never()).deleteSqlStoredProcedure(any(), any(), any(), any(), any());
    }

    @Test
    void deletingAnExistingStoredProcedureDeletesIt() {
        controlPlane.deleteStoredProcedure("c1", "p1");

        verify(sql).deleteSqlStoredProcedure(RG, ACCOUNT, DB, "c1", "p1");
    }

    @Test
    void deletingAMissingContainerFails() {
        final ManagementException notFound = notFound();
        when(sql.getSqlContainer(RG, ACCOUNT, DB, "typo")).thenThrow(notFound);

        assertThatThrownBy(() -> controlPlane.deleteContainer("typo"))
                .isInstanceOf(ControlPlaneException.class)
                .hasMessageContaining("Container 'typo' does not exist in database 'db1'");

        verify(sql, never()).deleteSqlContainer(any(), any(), any(), any());
    }
}
