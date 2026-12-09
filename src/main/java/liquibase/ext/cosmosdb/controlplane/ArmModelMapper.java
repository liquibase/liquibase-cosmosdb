package liquibase.ext.cosmosdb.controlplane;

import com.azure.cosmos.models.CompositePath;
import com.azure.cosmos.models.CosmosContainerProperties;
import com.azure.cosmos.models.ThroughputProperties;
import com.azure.resourcemanager.cosmos.models.AutoscaleSettings;
import com.azure.resourcemanager.cosmos.models.AutoscaleSettingsResource;
import com.azure.resourcemanager.cosmos.models.CompositePathSortOrder;
import com.azure.resourcemanager.cosmos.models.ConflictResolutionMode;
import com.azure.resourcemanager.cosmos.models.ConflictResolutionPolicy;
import com.azure.resourcemanager.cosmos.models.ContainerPartitionKey;
import com.azure.resourcemanager.cosmos.models.CreateUpdateOptions;
import com.azure.resourcemanager.cosmos.models.ExcludedPath;
import com.azure.resourcemanager.cosmos.models.FullTextIndexPath;
import com.azure.resourcemanager.cosmos.models.IncludedPath;
import com.azure.resourcemanager.cosmos.models.IndexingMode;
import com.azure.resourcemanager.cosmos.models.IndexingPolicy;
import com.azure.resourcemanager.cosmos.models.PartitionKind;
import com.azure.resourcemanager.cosmos.models.SpatialSpec;
import com.azure.resourcemanager.cosmos.models.SpatialType;
import com.azure.resourcemanager.cosmos.models.SqlContainerResource;
import com.azure.resourcemanager.cosmos.models.ThroughputSettingsResource;
import com.azure.resourcemanager.cosmos.models.ThroughputSettingsUpdateParameters;
import com.azure.resourcemanager.cosmos.models.UniqueKey;
import com.azure.resourcemanager.cosmos.models.UniqueKeyPolicy;
import com.azure.resourcemanager.cosmos.models.VectorIndex;
import com.azure.resourcemanager.cosmos.models.VectorIndexType;
import liquibase.Scope;

import java.util.List;
import liquibase.logging.Logger;
import java.util.stream.Collectors;

import static java.util.Objects.nonNull;

/**
 * Maps the Cosmos SDK models, which is what changelogs are parsed into, onto the Azure Resource Manager models.
 * <p>
 * Covered: partition key, indexing policy (mode, included, excluded, composite, spatial, vector and full text
 * indexes), unique keys, default and analytical TTL, conflict resolution policy and throughput (manual and autoscale).
 * The few things left (see {@link #warnAboutUnmapped}) are not sent to ARM, and a warning is logged.
 */
final class ArmModelMapper {

    private static final Logger LOG = Scope.getCurrentScope().getLog(ArmModelMapper.class);

    private ArmModelMapper() {
    }

    static SqlContainerResource toContainerResource(final CosmosContainerProperties source) {
        final SqlContainerResource target = new SqlContainerResource().withId(source.getId());

        if (nonNull(source.getPartitionKeyDefinition())) {
            target.withPartitionKey(toPartitionKey(source.getPartitionKeyDefinition()));
        }
        if (nonNull(source.getIndexingPolicy())) {
            target.withIndexingPolicy(toIndexingPolicy(source.getIndexingPolicy()));
        }
        if (nonNull(source.getUniqueKeyPolicy()) && nonNull(source.getUniqueKeyPolicy().getUniqueKeys())) {
            target.withUniqueKeyPolicy(new UniqueKeyPolicy().withUniqueKeys(
                    source.getUniqueKeyPolicy().getUniqueKeys().stream()
                            .map(k -> new UniqueKey().withPaths(k.getPaths())).collect(Collectors.toList())));
        }
        if (nonNull(source.getDefaultTimeToLiveInSeconds())) {
            target.withDefaultTtl(source.getDefaultTimeToLiveInSeconds());
        }
        if (nonNull(source.getAnalyticalStoreTimeToLiveInSeconds())) {
            target.withAnalyticalStorageTtl(source.getAnalyticalStoreTimeToLiveInSeconds().longValue());
        }
        if (nonNull(source.getConflictResolutionPolicy())) {
            target.withConflictResolutionPolicy(toConflictResolution(source.getConflictResolutionPolicy()));
        }
        warnAboutUnmapped(source);
        return target;
    }

    private static ContainerPartitionKey toPartitionKey(final com.azure.cosmos.models.PartitionKeyDefinition source) {
        final ContainerPartitionKey target = new ContainerPartitionKey().withPaths(source.getPaths());
        if (nonNull(source.getKind())) {
            switch (source.getKind()) {
                case HASH -> target.withKind(PartitionKind.HASH);
                case MULTI_HASH -> target.withKind(PartitionKind.MULTI_HASH);
                case RANGE -> target.withKind(PartitionKind.RANGE);
            }
        } else if (nonNull(source.getPaths()) && source.getPaths().size() > 1) {
            target.withKind(PartitionKind.MULTI_HASH);
        }
        if (nonNull(source.getVersion())) {
            target.withVersion(switch (source.getVersion()) {
                case V1 -> 1;
                case V2 -> 2;
            });
        }
        return target;
    }

    private static IndexingPolicy toIndexingPolicy(final com.azure.cosmos.models.IndexingPolicy source) {
        final IndexingPolicy target = new IndexingPolicy().withAutomatic(source.isAutomatic());
        if (nonNull(source.getIndexingMode())) {
            target.withIndexingMode(switch (source.getIndexingMode()) {
                case CONSISTENT -> IndexingMode.CONSISTENT;
                case LAZY -> IndexingMode.LAZY;
                case NONE -> IndexingMode.NONE;
            });
        }
        if (nonNull(source.getIncludedPaths())) {
            target.withIncludedPaths(source.getIncludedPaths().stream()
                    .map(p -> new IncludedPath().withPath(p.getPath())).collect(Collectors.toList()));
        }
        if (nonNull(source.getExcludedPaths())) {
            target.withExcludedPaths(source.getExcludedPaths().stream()
                    .map(p -> new ExcludedPath().withPath(p.getPath())).collect(Collectors.toList()));
        }
        if (nonNull(source.getCompositeIndexes())) {
            target.withCompositeIndexes(source.getCompositeIndexes().stream()
                    .map(ArmModelMapper::toCompositeIndex).collect(Collectors.toList()));
        }
        if (nonNull(source.getSpatialIndexes()) && !source.getSpatialIndexes().isEmpty()) {
            target.withSpatialIndexes(source.getSpatialIndexes().stream()
                    .map(ArmModelMapper::toSpatialSpec).collect(Collectors.toList()));
        }
        if (nonNull(source.getVectorIndexes()) && !source.getVectorIndexes().isEmpty()) {
            target.withVectorIndexes(source.getVectorIndexes().stream()
                    .map(ArmModelMapper::toVectorIndex).collect(Collectors.toList()));
        }
        if (nonNull(source.getCosmosFullTextIndexes()) && !source.getCosmosFullTextIndexes().isEmpty()) {
            target.withFullTextIndexes(source.getCosmosFullTextIndexes().stream()
                    .map(i -> new FullTextIndexPath().withPath(i.getPath())).collect(Collectors.toList()));
        }
        return target;
    }

    private static SpatialSpec toSpatialSpec(final com.azure.cosmos.models.SpatialSpec source) {
        final SpatialSpec target = new SpatialSpec().withPath(source.getPath());
        if (nonNull(source.getSpatialTypes())) {
            target.withTypes(source.getSpatialTypes().stream().map(type -> switch (type) {
                case POINT -> SpatialType.POINT;
                case LINE_STRING -> SpatialType.LINE_STRING;
                case POLYGON -> SpatialType.POLYGON;
                case MULTI_POLYGON -> SpatialType.MULTI_POLYGON;
            }).collect(Collectors.toList()));
        }
        return target;
    }

    private static VectorIndex toVectorIndex(final com.azure.cosmos.models.CosmosVectorIndexSpec source) {
        final VectorIndex target = new VectorIndex().withPath(source.getPath());
        if (nonNull(source.getType())) {
            // the SDK keeps the API value ("flat", "quantizedFlat", "diskANN"), which is what ARM parses
            target.withType(VectorIndexType.fromString(source.getType()));
        }
        if (nonNull(source.getQuantizationSizeInBytes())) {
            target.withQuantizationByteSize(source.getQuantizationSizeInBytes().longValue());
        }
        if (nonNull(source.getIndexingSearchListSize())) {
            target.withIndexingSearchListSize(source.getIndexingSearchListSize().longValue());
        }
        if (nonNull(source.getVectorIndexShardKeys())) {
            target.withVectorIndexShardKey(source.getVectorIndexShardKeys());
        }
        if (nonNull(source.getQuantizerType())) {
            LOG.warning(String.format("Vector index '%s' sets quantizerType, which Azure Resource Manager has no field for. "
                    + "It is not sent.", source.getPath()));
        }
        return target;
    }

    private static List<com.azure.resourcemanager.cosmos.models.CompositePath> toCompositeIndex(final List<CompositePath> source) {
        return source.stream().map(p -> new com.azure.resourcemanager.cosmos.models.CompositePath()
                        .withPath(p.getPath())
                        .withOrder(p.getOrder() == com.azure.cosmos.models.CompositePathSortOrder.DESCENDING
                                ? CompositePathSortOrder.DESCENDING : CompositePathSortOrder.ASCENDING))
                .collect(Collectors.toList());
    }

    private static ConflictResolutionPolicy toConflictResolution(final com.azure.cosmos.models.ConflictResolutionPolicy source) {
        final ConflictResolutionPolicy target = new ConflictResolutionPolicy()
                .withConflictResolutionPath(source.getConflictResolutionPath())
                .withConflictResolutionProcedure(source.getConflictResolutionProcedure());
        if (nonNull(source.getMode())) {
            target.withMode(switch (source.getMode()) {
                case LAST_WRITER_WINS -> ConflictResolutionMode.LAST_WRITER_WINS;
                case CUSTOM -> ConflictResolutionMode.CUSTOM;
                default -> null;
            });
        }
        return target;
    }

    /**
     * Throughput as ARM create options, {@code null} when none is set (shared database throughput or serverless).
     */
    static CreateUpdateOptions toOptions(final ThroughputProperties source) {
        if (source == null) {
            return null;
        }
        if (isAutoscale(source)) {
            return new CreateUpdateOptions().withAutoscaleSettings(
                    new AutoscaleSettings().withMaxThroughput(source.getAutoscaleMaxThroughput()));
        }
        return new CreateUpdateOptions().withThroughput(source.getManualThroughput());
    }

    static ThroughputSettingsUpdateParameters toThroughputUpdate(final ThroughputProperties source) {
        final ThroughputSettingsResource resource = new ThroughputSettingsResource();
        if (isAutoscale(source)) {
            resource.withAutoscaleSettings(new AutoscaleSettingsResource().withMaxThroughput(source.getAutoscaleMaxThroughput()));
        } else {
            resource.withThroughput(source.getManualThroughput());
        }
        return new ThroughputSettingsUpdateParameters().withResource(resource);
    }

    /**
     * Autoscale has to be checked first: the SDK's {@code getManualThroughput()} throws a
     * {@link NullPointerException} for autoscale throughput.
     */
    private static boolean isAutoscale(final ThroughputProperties source) {
        try {
            return source.getAutoscaleMaxThroughput() > 0;
        } catch (final RuntimeException e) {
            return false;
        }
    }

    /**
     * These cannot be set from a changelog today (see {@code JsonUtils.toContainerProperties}), so this only fires
     * if a container definition is built another way.
     */
    private static void warnAboutUnmapped(final CosmosContainerProperties source) {
        if (hasUnmappedSettings(source)) {
            LOG.warning(String.format("Container '%s' sets client encryption, vector embedding or full text policies, or "
                    + "computed properties. These are not sent to Azure Resource Manager.", source.getId()));
        }
    }

    static boolean hasUnmappedSettings(final CosmosContainerProperties source) {
        // getChangeFeedPolicy() is never null (the SDK creates a default), so it cannot signal "was set"
        return nonNull(source.getClientEncryptionPolicy()) || nonNull(source.getVectorEmbeddingPolicy())
                || nonNull(source.getFullTextPolicy())
                || (nonNull(source.getComputedProperties()) && !source.getComputedProperties().isEmpty());
    }
}
