package liquibase.ext.cosmosdb.controlplane;

import com.azure.cosmos.models.CosmosContainerProperties;
import com.azure.cosmos.models.ThroughputProperties;
import com.azure.resourcemanager.cosmos.models.CompositePathSortOrder;
import com.azure.resourcemanager.cosmos.models.IndexingMode;
import com.azure.resourcemanager.cosmos.models.PartitionKind;
import com.azure.resourcemanager.cosmos.models.SqlContainerResource;
import org.junit.jupiter.api.Test;

import static liquibase.ext.cosmosdb.statement.JsonUtils.toContainerProperties;
import static org.assertj.core.api.Assertions.assertThat;

class ArmModelMapperTest {

    private static final String CHANGELOG_LIKE = "{"
            + "\"indexingPolicy\":{\"automatic\":true,\"indexingMode\":\"Consistent\","
            + "  \"includedPaths\":[{\"path\":\"/*\"}],\"excludedPaths\":[{\"path\":\"/\\\"_etag\\\"/?\"}],"
            + "  \"compositeIndexes\":[[{\"path\":\"/a\",\"order\":\"ascending\"},{\"path\":\"/b\",\"order\":\"descending\"}]]},"
            + "\"partitionKey\":{\"paths\":[\"/null\"],\"kind\":\"Hash\"},"
            + "\"uniqueKeyPolicy\":{\"uniqueKeys\":[{\"paths\":[\"/fileName\",\"/author\",\"/changeSetId\"]}]},"
            + "\"defaultTtl\":3600}";

    @Test
    void mapsContainerDefinition() {
        final CosmosContainerProperties source = toContainerProperties("DATABASECHANGELOG", CHANGELOG_LIKE, false);

        final SqlContainerResource target = ArmModelMapper.toContainerResource(source);

        assertThat(target.id()).isEqualTo("DATABASECHANGELOG");
        assertThat(target.partitionKey().paths()).containsExactly("/null");
        assertThat(target.partitionKey().kind()).isEqualTo(PartitionKind.HASH);
        assertThat(target.uniqueKeyPolicy().uniqueKeys()).hasSize(1);
        assertThat(target.uniqueKeyPolicy().uniqueKeys().get(0).paths()).containsExactly("/fileName", "/author", "/changeSetId");
        assertThat(target.defaultTtl()).isEqualTo(3600);
        assertThat(target.indexingPolicy().automatic()).isTrue();
        assertThat(target.indexingPolicy().indexingMode()).isEqualTo(IndexingMode.CONSISTENT);
        assertThat(target.indexingPolicy().includedPaths()).hasSize(1);
        assertThat(target.indexingPolicy().includedPaths().get(0).path()).isEqualTo("/*");
        assertThat(target.indexingPolicy().excludedPaths().get(0).path()).isEqualTo("/\"_etag\"/?");
        assertThat(target.indexingPolicy().compositeIndexes().get(0)).extracting("order")
                .containsExactly(CompositePathSortOrder.ASCENDING, CompositePathSortOrder.DESCENDING);
    }

    @Test
    void mapsSpatialVectorAndFullTextIndexes() {
        final CosmosContainerProperties source = toContainerProperties("c1", "{"
                + "\"partitionKey\":{\"paths\":[\"/pk\"],\"kind\":\"Hash\"},"
                + "\"indexingPolicy\":{\"indexingMode\":\"consistent\",\"automatic\":true,"
                + "  \"includedPaths\":[{\"path\":\"/*\"}],"
                + "  \"spatialIndexes\":[{\"path\":\"/location/?\",\"types\":[\"Point\",\"Polygon\"]}],"
                + "  \"vectorIndexes\":[{\"path\":\"/embedding\",\"type\":\"diskANN\",\"quantizationByteSize\":64,\"indexingSearchListSize\":100}],"
                + "  \"fullTextIndexes\":[{\"path\":\"/description\"}]}"
                + "}", false);

        final var policy = ArmModelMapper.toContainerResource(source).indexingPolicy();

        assertThat(policy.spatialIndexes()).hasSize(1);
        assertThat(policy.spatialIndexes().get(0).path()).isEqualTo("/location/?");
        assertThat(policy.spatialIndexes().get(0).types())
                .containsExactly(com.azure.resourcemanager.cosmos.models.SpatialType.POINT, com.azure.resourcemanager.cosmos.models.SpatialType.POLYGON);
        assertThat(policy.vectorIndexes()).hasSize(1);
        assertThat(policy.vectorIndexes().get(0).path()).isEqualTo("/embedding");
        assertThat(policy.vectorIndexes().get(0).type()).isEqualTo(com.azure.resourcemanager.cosmos.models.VectorIndexType.DISK_ANN);
        assertThat(policy.vectorIndexes().get(0).quantizationByteSize()).isEqualTo(64L);
        assertThat(policy.vectorIndexes().get(0).indexingSearchListSize()).isEqualTo(100L);
        assertThat(policy.fullTextIndexes()).hasSize(1);
        assertThat(policy.fullTextIndexes().get(0).path()).isEqualTo("/description");
    }

    @Test
    void indexesAreLeftUnsetWhenTheChangelogHasNone() {
        final var policy = ArmModelMapper.toContainerResource(toContainerProperties("c1", CHANGELOG_LIKE, false)).indexingPolicy();

        assertThat(policy.spatialIndexes()).isNullOrEmpty();
        assertThat(policy.vectorIndexes()).isNullOrEmpty();
        assertThat(policy.fullTextIndexes()).isNullOrEmpty();
    }

    @Test
    void hierarchicalPartitionKeyWithoutKindIsMultiHash() {
        final CosmosContainerProperties source = toContainerProperties("c1", "{\"partitionKey\":{\"paths\":[\"/a\",\"/b\"]}}", false);
        assertThat(source.getPartitionKeyDefinition().getKind()).isNull();

        assertThat(ArmModelMapper.toContainerResource(source).partitionKey().kind()).isEqualTo(PartitionKind.MULTI_HASH);
    }

    @Test
    void mapsThroughput() {
        assertThat(ArmModelMapper.toOptions(null)).isNull();
        assertThat(ArmModelMapper.toOptions(ThroughputProperties.createManualThroughput(400)).throughput()).isEqualTo(400);
        assertThat(ArmModelMapper.toOptions(ThroughputProperties.createAutoscaledThroughput(4000)).autoscaleSettings().maxThroughput()).isEqualTo(4000);
        assertThat(ArmModelMapper.toThroughputUpdate(ThroughputProperties.createManualThroughput(800)).resource().throughput()).isEqualTo(800);
    }

    @Test
    void aPlainDefinitionHasNoUnmappedSettings() {
        // the SDK always creates a default change feed policy: it must not count as "set"
        assertThat(ArmModelMapper.hasUnmappedSettings(new CosmosContainerProperties("c1", "/pk"))).isFalse();
        assertThat(ArmModelMapper.hasUnmappedSettings(toContainerProperties("c1", CHANGELOG_LIKE, false))).isFalse();
    }

    @Test
    void computedPropertiesAreReportedAsUnmapped() {
        final CosmosContainerProperties source = new CosmosContainerProperties("c1", "/pk");
        source.setComputedProperties(java.util.List.of(new com.azure.cosmos.models.ComputedProperty("lower", "SELECT VALUE LOWER(c.name) FROM c")));

        assertThat(ArmModelMapper.hasUnmappedSettings(source)).isTrue();
    }
}
