#!/usr/bin/env bash
# Sample: provision what Liquibase needs when the connection string sets skipControlPlane=true.
#
# NOT run or validated by the extension's build. Partition key and unique keys must match what the
# extension uses, see the README ("Provisioning outside Liquibase").
set -euo pipefail

: "${RESOURCE_GROUP:?}" "${ACCOUNT:?}" "${DATABASE:?}"
# Object id of the identity Liquibase runs as (managed identity, service principal or user).
: "${LIQUIBASE_PRINCIPAL_ID:?}"
# Liquibase defaults. Change them if you set databaseChangeLogTableName / databaseChangeLogLockTableName.
CHANGELOG="${CHANGELOG:-DATABASECHANGELOG}"
CHANGELOG_LOCK="${CHANGELOG_LOCK:-DATABASECHANGELOGLOCK}"

az cosmosdb sql database create -g "$RESOURCE_GROUP" -a "$ACCOUNT" -n "$DATABASE"

az cosmosdb sql container create -g "$RESOURCE_GROUP" -a "$ACCOUNT" -d "$DATABASE" -n "$CHANGELOG" \
  --partition-key-path "/null" \
  --unique-key-policy '{"uniqueKeys":[{"paths":["/fileName","/author","/changeSetId"]}]}'

az cosmosdb sql container create -g "$RESOURCE_GROUP" -a "$ACCOUNT" -d "$DATABASE" -n "$CHANGELOG_LOCK" \
  --partition-key-path "/null"

# Data plane access (read/write items). This is a Cosmos DB SQL role, not an Azure RBAC role.
# 00000000-0000-0000-0000-000000000002 is the built-in "Cosmos DB Built-in Data Contributor".
az cosmosdb sql role assignment create -g "$RESOURCE_GROUP" -a "$ACCOUNT" \
  --scope "/" \
  --principal-id "$LIQUIBASE_PRINCIPAL_ID" \
  --role-definition-id 00000000-0000-0000-0000-000000000002
