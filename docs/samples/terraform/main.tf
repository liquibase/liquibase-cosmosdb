# Sample: provision what Liquibase needs when the connection string sets skipControlPlane=true.
#
# NOT applied or validated by the extension's build. Adjust names, provider version and
# attributes to your azurerm version. Partition key and unique keys below must match what the
# extension uses, see the README ("Provisioning outside Liquibase").

variable "resource_group_name" { type = string }
variable "account_name"        { type = string }
variable "database_name"       { type = string }

# Object id of the identity Liquibase runs as (managed identity, service principal or user).
variable "liquibase_principal_id" { type = string }

# Liquibase defaults. Change them if you set databaseChangeLogTableName / databaseChangeLogLockTableName.
variable "changelog_container_name"      { default = "DATABASECHANGELOG" }
variable "changelog_lock_container_name" { default = "DATABASECHANGELOGLOCK" }

data "azurerm_cosmosdb_account" "this" {
  name                = var.account_name
  resource_group_name = var.resource_group_name
}

resource "azurerm_cosmosdb_sql_database" "this" {
  name                = var.database_name
  resource_group_name = var.resource_group_name
  account_name        = var.account_name
}

resource "azurerm_cosmosdb_sql_container" "changelog" {
  name                  = var.changelog_container_name
  resource_group_name   = var.resource_group_name
  account_name          = var.account_name
  database_name         = azurerm_cosmosdb_sql_database.this.name
  partition_key_paths   = ["/null"]

  unique_key {
    paths = ["/fileName", "/author", "/changeSetId"]
  }
}

resource "azurerm_cosmosdb_sql_container" "changelog_lock" {
  name                  = var.changelog_lock_container_name
  resource_group_name   = var.resource_group_name
  account_name          = var.account_name
  database_name         = azurerm_cosmosdb_sql_database.this.name
  partition_key_paths   = ["/null"]
}

# Data plane access (read/write items). This is a Cosmos DB SQL role, not an Azure RBAC role.
# 00000000-0000-0000-0000-000000000002 is the built-in "Cosmos DB Built-in Data Contributor".
resource "azurerm_cosmosdb_sql_role_assignment" "liquibase" {
  resource_group_name = var.resource_group_name
  account_name        = var.account_name
  role_definition_id  = "${data.azurerm_cosmosdb_account.this.id}/sqlRoleDefinitions/00000000-0000-0000-0000-000000000002"
  principal_id        = var.liquibase_principal_id
  scope               = data.azurerm_cosmosdb_account.this.id
}
