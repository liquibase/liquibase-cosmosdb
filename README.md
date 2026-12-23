# Liquibase Cosmos DB Core (SQL) API Extension

[![Build Status]()]()

## Table of contents

1. [Introduction](#introduction)
1. [Implemented Changes](#implemented-changes)
1. [Getting Started](#getting-started)
1. [Configuration](#configuration)
1. [Azure Identity and the control plane](#azure-identity)
1. [Running tests](#running-tests)
1. [Integration](#integration)
1. [Contributing](#contributing)
1. [License](#license)

<a name="introduction"></a>
## Introduction
<p>
Azure Cosmos DB is a globally distributed multi-model database. 
One of the supported APIs is the SQL API, which provides a JSON document model with SQL querying and JavaScript procedural logic.
</p>
<p>

This is a Liquibase extension for [Azure Cosmos DB Core (SQL) API](https://docs.microsoft.com/en-us/rest/api/cosmos-db/)  support. 
It uses internally [Azure Cosmos DB Java SDK v4 for Core (SQL)](https://docs.microsoft.com/en-us/azure/cosmos-db/sql-api-sdk-java-v4).
It is an alternative to existing evolution tools.  

</p>

<p>

In order to call specific Java SDK specific methods, 
Liquibase turned to be the most feasible tool to extend as it allows defining change sets to fit driver methods arguments.
Parameters are usually sent as Attributes ans JSON Payloads.
While implementing we tried to stay as close as possible to respective Rest Endpoint API Payload structure and Java SDK method naming. 

</p>


<a name="implemented-changes"></a>
## Implemented Changes:

The available changes implemented are:

* createDatabase [REST](https://docs.microsoft.com/en-us/rest/api/cosmos-db/create-a-database) [SDK]()
<p>
This is implicit change not available for use and it is called when Connection is initialised. 
A database (with provided DatabaseName in JSON connection string) is crested if not exists. 
All subsequent changes are applied to the created DB.
</p>

* createContainer [REST](https://docs.microsoft.com/en-us/rest/api/cosmos-db/create-a-collection) [SDK](https://docs.microsoft.com/en-us/java/api/com.azure.cosmos.cosmosdatabase.createcontainer?view=azure-java-stable)
<p> 
Creates a Cosmos container while passing additional request properties.
There is a possibility to pass throughput properties either manual as a number or auto as a json.
There is a flag to skip if exists and do not fail.
If no properties are specified then a ``/null`` partition key path is the default one.
</p>

* replaceContainer [REST](https://docs.microsoft.com/en-us/rest/api/cosmos-db/replace-a-collection) [SDK](https://docs.microsoft.com/en-us/java/api/com.azure.cosmos.cosmoscontainer.replace?view=azure-java-stable)
<p>
Replaces the container properties by container id.
There is a possibility to pass throughput properties either manual as a number or auto as a json.
If only properties specified no throughput properties will be amended and viceversa.
</p>

* deleteContainer [REST](https://docs.microsoft.com/en-us/rest/api/cosmos-db/delete-a-collection) [SDK](https://docs.microsoft.com/en-us/java/api/com.azure.cosmos.cosmoscontainer.delete?view=azure-java-stable)
<p>
Deletes the Cosmos container by id.
There is a flag to skip if missing and do not fail.
</p>

* createStoredProcedure [REST](https://docs.microsoft.com/en-us/rest/api/cosmos-db/create-a-stored-procedure) [SDK](https://docs.microsoft.com/en-us/java/api/com.azure.cosmos.cosmosscripts.createstoredprocedure?view=azure-java-stable)
<p> 
The Create Stored Procedure operation creates a new stored procedure in a collection.
There is a flag to replace if exists and do not fail.
</p>

* deleteStoredProcedure [REST](https://docs.microsoft.com/en-us/rest/api/cosmos-db/delete-a-stored-procedure) [SDK](https://docs.microsoft.com/en-us/java/api/com.azure.cosmos.cosmosstoredprocedure.delete?view=azure-java-stable)
<p> 
The Delete Stored Procedure operation deletes a stored procedure in a collection.
There is a flag to skip if missing and do not fail.
</p>

* createItem [REST](https://docs.microsoft.com/en-us/rest/api/cosmos-db/create-a-document) [SDK](https://docs.microsoft.com/en-us/java/api/com.azure.cosmos.cosmoscontainer.createitem?view=azure-java-stable)
<p>
Creates a new item(Document) synchronously in the container specified name.
</p>

* upsertItem [REST](https://docs.microsoft.com/en-us/rest/api/cosmos-db/replace-a-document) [SDK](https://docs.microsoft.com/en-us/java/api/com.azure.cosmos.cosmoscontainer.upsertitem?view=azure-java-stable)
<p>
Upserts an Cosmos item in the current container. If item is not found by id it will be created otherwise will be updated.
</p>

* updateEachItem [REST](https://docs.microsoft.com/en-us/rest/api/cosmos-db/query-documents) [SDK](https://docs.microsoft.com/en-us/java/api/com.azure.cosmos.cosmoscontainer.upsertitem?view=azure-java-stable)
<p>
This is a custom operation not provided by API that updates each item in the query. 
Was implemented by exposing Query Option document and the fields to be merged(updated).
Firstly the items are selected by query parameters, 
then for each item the fields are added from the update document, 
lastly the obtained item is upserted back.
</p>

* deleteEachItem [REST](https://docs.microsoft.com/en-us/rest/api/cosmos-db/delete-a-document) [SDK](https://docs.microsoft.com/en-us/java/api/com.azure.cosmos.cosmoscontainer.deleteitem?view=azure-java-stable)
<p>
This is a custom operation not provided by API that deletes each item in the query. 
Was implemented by exposing Query Option document. 
Recommended to make projections in the query as deletion is done by id field, thus is not require to fetch all fields.
Firstly the items are selected by query parameters, 
then for each item a delete by id is performed. 
</p>

<a name="getting-started"></a>
## Getting Started

These instructions will get you a copy of the project up and running on your local machine for development and testing purposes. 

### Prerequisites


#### Install [Azure Cosmos DB Emulator](https://docs.microsoft.com/en-us/azure/cosmos-db/local-emulator?tabs=cli%2Cssl-netstd21)
<p>
If is required to test locally or install in On-Prem server, one can use the Emulator which is quite limited however enough for some initial testing.
</p>
<p>
Otherwise can be fallowed the [Java Application Quickstart Prerequisites](https://docs.microsoft.com/en-us/azure/cosmos-db/create-sql-api-java?tabs=sync)
</p>

#### Import keys to Trust Store
<p>
You need to export the emulator certificate to successfully use the emulator endpoint from languages and runtime environments that do not integrate with the Windows Certificate Store.

[Export the Azure Cosmos DB TLS/SSL certificate](https://docs.microsoft.com/en-us/azure/cosmos-db/local-emulator-export-ssl-certificates)
```shell script
sudo $JAVA_HOME/bin/keytool -delete -alias cosmos_emulator
# import the cert
sudo $JAVA_HOME/bin/keytool -importcert -keystore cacerts.jks -alias cosmos_emulator -file cosmos_emulator.cer
```
</p>

<p>
After certificate is imported should be passed as system parameters:

```shell script
mvn -Djavax.net.ssl.trustStore="<path_to_certs>\cacerts.jks" -Djavax.net.ssl.trustStorePassword=changeit
```
### Installing

* Clone the project
* [Run tests](#running-tests)

<a name="configuration"></a>
## Configuration

This extension reads the following [Liquibase
configuration](https://docs.liquibase.com/concepts/connections/creating-config-properties.html)
option. Like any Liquibase setting it can be supplied as an environment
variable, a JVM system property, a CLI argument, or an entry in
`liquibase.properties`.

| Key                                        | Environment variable                          | Default | Description                                                 |
|--------------------------------------------|-----------------------------------------------|---------|-------------------------------------------------------------|
| `liquibase.cosmosdb.inferPartitionKeyKind` | `LIQUIBASE_COSMOSDB_INFER_PARTITION_KEY_KIND` | `false` | Infer `Hash`/`MultiHash` for an omitted partition key kind. |

### Why `inferPartitionKeyKind` exists

It defaults to `false` to preserve the behavior of prior releases.

The Cosmos DB vNext emulator does not supply a default `kind`, so a container
created from a `kind`-less partition key is left with a null `kind` that faults
on later interactions. Set `inferPartitionKeyKind` to `true` against the vNext
emulator so the `kind` is inferred client-side before the container is created.
An explicitly declared `kind` is always respected, regardless of this setting.

<a name="azure-identity"></a>
## Azure Identity and the control plane

Operations fall into two groups:

* **Data plane**: reading and writing items, including the changelog and lock documents.
* **Control plane**: creating, replacing and deleting databases, containers and stored procedures.

With an account key the extension does both through the Cosmos SDK. A Microsoft Entra identity
(`useAzureIdentity`) is **not allowed** to do control plane operations through the Cosmos data plane, so there are
two ways to use one:

| Mode | Connection string | Who creates the database and containers |
|------|-------------------|------------------------------------------|
| Account key (default) | `accountKey` | The extension, through the Cosmos SDK |
| Identity + ARM | `useAzureIdentity`, `subscriptionId`, `resourceGroup`, `accountName` | The extension, through Azure Resource Manager |
| Identity, control plane skipped | `useAzureIdentity`, `skipControlPlane` | You: Terraform, Bicep, az cli... |

### Connection string properties

| Property | Used for | Description |
|----------|----------|-------------|
| `useAzureIdentity` | identity | `true` authenticates with `DefaultAzureCredential` instead of `accountKey` |
| `user` | identity | Client id of a user assigned managed identity (optional) |
| `skipControlPlane` | all | `true` makes the extension perform **no** control plane operation. Default `false` |
| `subscriptionId` | ARM | Subscription of the Cosmos account |
| `resourceGroup` | ARM | Resource group of the Cosmos account |
| `accountName` | ARM | Cosmos account name. Optional when `accountEndpoint` is a standard `https://<account>.documents.azure.com` |
| `tenantId` | ARM, optional | Tenant used to get tokens, if it cannot be resolved from the environment |
| `azureEnvironment` | ARM, optional | `azureCloud` (default), `azureUSGovernment` or `azureChinaCloud` |

`accountKey` is not required with `useAzureIdentity`. Use the JSON connection string format: the URL format always
expects a key.

Identity with Azure Resource Manager:

```json
cosmosdb://{
  "accountEndpoint" : "https://myaccount.documents.azure.com:443/",
  "databaseName" : "mydb",
  "useAzureIdentity" : "true",
  "subscriptionId" : "00000000-0000-0000-0000-000000000000",
  "resourceGroup" : "my-rg"
}
```

Identity, with everything created outside Liquibase:

```json
cosmosdb://{
  "accountEndpoint" : "https://myaccount.documents.azure.com:443/",
  "databaseName" : "mydb",
  "useAzureIdentity" : "true",
  "skipControlPlane" : "true"
}
```

Using `useAzureIdentity` without the ARM properties and without `skipControlPlane` fails immediately, naming the
missing properties.

### Permissions the identity needs

* **Data plane (always)**: a Cosmos DB SQL role assignment, for example the built-in
  *Cosmos DB Built-in Data Contributor*. This is a Cosmos role (`sqlRoleAssignments`), not an Azure RBAC role.
* **Identity + ARM**: additionally an Azure RBAC role on the account that allows writing and deleting
  `Microsoft.DocumentDB/databaseAccounts/sqlDatabases` and `.../sqlDatabases/containers`, plus
  `.../throughputSettings` and `.../storedProcedures` if your changelogs use them.

### What `skipControlPlane` does

Nothing is created, changed or deleted. What the extension needs is checked instead, and a clear error is raised
when it is missing:

* the database must exist (checked when the connection opens)
* the changelog and lock containers must exist: the extension finds them and carries on
* a `createContainer` change succeeds if the container already exists, and fails if it does not. **Its
  definition is not compared** with the container that exists.
* `replaceContainer`, `deleteContainer`, `createStoredProcedure`, `deleteStoredProcedure`, deleting the database
  and `drop-all` **fail** instead of being recorded as applied without having done anything.

### Identities with data plane access only

If the identity only has a Cosmos data plane role and your changelogs only change items (`createItem`, `upsertItem`,
`updateEachItem`, `deleteEachItem`), use `useAzureIdentity` with `skipControlPlane`. `subscriptionId`,
`resourceGroup` and `accountName` are not needed: they are only used to call Azure Resource Manager, which
`skipControlPlane` never does. Use the "everything created outside Liquibase" connection string above.

The identity needs:

* a data plane role that can read and write items and read metadata. The built-in
  *Cosmos DB Built-in Data Contributor* does. A custom role has to allow reading metadata too, because the extension
  reads the database and its containers when it connects.
* the database, the `DATABASECHANGELOG` container and the `DATABASECHANGELOGLOCK` container to exist already, see
  [Provisioning outside Liquibase](#provisioning-outside-liquibase).

No Azure RBAC role is needed. A changelog that also contains `createContainer` changes only works for containers that
already exist, and one with `replaceContainer`, `deleteContainer` or stored procedure changes fails, see above.

### Provisioning outside Liquibase

With `skipControlPlane` you need to create the following. These samples are not run by the build, adjust them to
your environment:

| Object | Name | Partition key | Other |
|--------|------|---------------|-------|
| Database | `databaseName` from the connection string | | |
| Changelog container | `DATABASECHANGELOG` | `/null` | unique key on `/fileName`, `/author`, `/changeSetId` |
| Lock container | `DATABASECHANGELOGLOCK` | `/null` | |
| Data plane role assignment | | | for the identity Liquibase runs as |

The container names are Liquibase's defaults, change them if you set `databaseChangeLogTableName` and
`databaseChangeLogLockTableName`.

* Terraform: [`docs/samples/terraform/main.tf`](./docs/samples/terraform/main.tf)
* Azure CLI: [`docs/samples/azure-cli/provision.sh`](./docs/samples/azure-cli/provision.sh)

### Limitations of the ARM mode

* Container definitions are converted to the ARM model: partition key, indexing policy (mode, included, excluded,
  composite, spatial, vector and full text indexes), unique keys, default and analytical TTL, conflict resolution
  policy and throughput.
* A vector index's `quantizerType` is **not** sent: Azure Resource Manager has no field for it, and a warning is
  logged. Client encryption, vector embedding and full text policies, and computed properties, cannot be set from a
  changelog today, so they are not part of this conversion.
* With ARM, creating a container that already exists fails like it does with the SDK, unless `skipExisting` is set.
  Likewise `replaceContainer` fails if the container does not exist, instead of creating it as the underlying ARM
  call would. `deleteContainer` fails if the container does not exist, instead of silently doing nothing. The same
  goes for stored procedures: `createStoredProcedure` with `replaceExisting` and `deleteStoredProcedure` fail if the
  procedure does not exist.

<a name="running-tests"></a>
## Running tests

### Adjust connection string
 
Connection url can be adjusted here: [`db.connection.uri`](./src/test/resources/application-test.properties)

Connection String Format has to be prefixed with ```cosmosdb://```
Can understand two formats:

#### Json Format after the prefix

```json
    {
      "accountEndpoint" : "https://[host]:[port]",
      "accountKey" : "[Account Key]", 
      "databaseName" : "[Database Name]",
      "connectionMode" : "[gateway|direct]"
    }
```
so a json url looks like:
```url
cosmosdb://{"accountEndpoint" : "https://localhost:8080", 
            "accountKey" : "C2y6yDjf5/R+ob0N8A7Cgv30VRDJIWEHLM+4QDU5DE2nQ9nDuVTqobD4b8mGGyPMbIZnqyMsEcaGQy67XIw/Jw==", 
            "databaseName" : "testdb1",
            "connectionMode" : "gateway"}
```

#### CosmosDB URL like after the prefix 

```url
cosmosdb://[host]:[accountKey]@[host]:[port]/[databaseName]?[Query Parameters]
```
so a CosmosDB like url looks like:
```url
cosmosdb://localhost:C2y6yDjf5/R+ob0N8A7Cgv30VRDJIWEHLM+4QDU5DE2nQ9nDuVTqobD4b8mGGyPMbIZnqyMsEcaGQy67XIw/Jw==@localhost:8080/testdb1?connectionMode=gateway
```

<p>
Connection string for now doesn't conform to any standard was just too convenient to parse from a JSON.
Field names are case-sensitive and kept as upper camel case as in Cosmos documentation.
Both formats accept other properties either as Json fields and respectively query parameters for future flexibility
(the only meaningful for nou is ```ssl=true/false```)
</p>

<p>
<code>connectionMode</code> is optional and controls whether the underlying
Cosmos Java SDK client is built with <code>gatewayMode()</code> or
<code>directMode()</code>. Accepted values are <code>gateway</code> and
<code>direct</code> (case-insensitive). When omitted, no explicit mode is set
and the SDK default applies, preserving prior behavior. Use
<code>gateway</code> when connecting to the newer "vNext" Azure Cosmos DB
Emulator, which only supports Gateway mode.
</p>

### Run integration tests

Integration tests can be run by enabling `run-its` profile 

```shell script
mvn clean install -Prun-its
```

<a name="integration"></a>
## Integration

### Add dependency: 

```xml
        <dependency>
            <groupId>com.mastercard.mcob</groupId>
            <artifactId>liquibase-cosmosdb</artifactId>
            <version>4.0.1-SNAPSHOT</version>
        </dependency>
```
### Java call:
You can initialise Liquibase and run from java in your application: 
See examples in [Integration Tests](/src/test/java/liquibase/ext/cosmosdb/CosmosLiquibaseIT.java) 

### Run using maven plugin

```xml
    <build>
        <plugins>
            <plugin>
                <groupId>org.liquibase</groupId>
                <artifactId>liquibase-maven-plugin</artifactId>
                <version>4.0.0</version>
                <configuration>
                    <changeLogFile>[path_to_scripts]\scripts\changelog.main.xml</changeLogFile>
                    <url>cosmosdb://{"AccountEndpoint" : "https://ech-0a9d975b:8081, "AccountKey" : "C2y6yDjf5/R+ob0N8A7Cgv30VRDJIWEHLM+4QDU5DE2nQ9nDuVTqobD4b8mGGyPMbIZnqyMsEcaGQy67XIw/Jw==", "DatabaseName" : "testdb1"}</url>
                    <!-- TODO: required to be false as if true database.getConnection() throws NPE-->
                    <promptOnNonLocalDatabase>false</promptOnNonLocalDatabase>
                </configuration>
                <dependencies>
                    <dependency>
                        <groupId>com.mastercard.mcob</groupId>
                        <artifactId>liquibase-cosmosdb</artifactId>
                        <version>4.0.1-SNAPSHOT</version>
                    </dependency>

                    <dependency>
                        <groupId>org.liquibase</groupId>
                        <artifactId>liquibase-core</artifactId>
                        <version>4.0.0</version>
                    </dependency>

                </dependencies>
            </plugin>
        </plugins>
    </build>

```

See [Demo Application](/src/test/liquibase-cosmosdb-example)
Working/tested plugin features: 
* liquibase:update - evolve
* liquibase:dropAll - cleanup database the created db will not be dropped
* liquibase:history - shows applied changesets
* liquibase:status - shows the pending changesets and invalid checksums
* liquibase:listLocks - lists the list of acquired locks
* liquibase:releaseLocks - releases the existing acquired locks

<a name="contributing"></a>
## Contributing

Please read [CONTRIBUTING.md](./CONTRIBUTING.md) for details on our code of conduct, and the process for submitting pull requests to us.

<a name="license"></a>
## License

This project is licensed under the Functional Source License, Version 1.1, ALv2 Future License (FSL-1.1-ALv2) - see the [LICENSE.txt](LICENSE.txt) file for details



