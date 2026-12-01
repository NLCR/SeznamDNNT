# Migrating existing Solr indexes to Solr 10.1

Use this procedure when `catalog` and `users` are the only complete copies of their data and their indexes were originally created by Lucene 8. This repository's `REINDEX` endpoint reads from and writes to the existing `catalog` core; running it in place does **not** replace the old index creation marker. It does not rebuild `users`.

The tested migration path is Solr 9.11 `UPGRADEINDEX`, followed by a new Lucene 9 index commit once all old segments have been rewritten. The second step uses a small custom Lucene helper because `UPGRADEINDEX` does not replace the original Lucene 8 creation marker. This marker change is not a documented Solr migration command; rehearse the whole procedure on a production data copy. The script performs both steps and tests the resulting indexes in Solr 10.1. The initial local `catalog` migration of 9,057,428 documents took about 90 minutes. Plan a maintenance window based on production index size and hardware.

## Requirements

The script runs on the Linux Solr host as the Solr service account. It expects standalone cores with `solr.xml`, `catalog`, and `users` under the Solr home, with indexes at `CORE/data/index`. It needs unpacked Solr 9.11.0 and Solr 10.1.0 distributions, a JDK 17 for Solr 9 and the helper, a JDK 21 for Solr 10, and `bash`, `curl`, `jq`, `awk`, and `realpath`. Install `lsof` as recommended by Solr's launcher. The account must be able to write to the Solr home and index directories. Ensure enough free disk space for rewritten segments. SolrCloud needs a different procedure.

The script temporarily replaces `solr.xml` with a Solr 9-compatible copy, then restores the original file before starting Solr 10. It starts temporary Solr instances on loopback port 18983 by default and stops them when validation finishes. It does not start the production service. If the deployment uses a Solr include file, set `SOLR_INCLUDE` to the appropriate path and check that its settings, including writable PID and log directories, work for both distributions and the migration port. For secured Solr, set `SOLR_CURL_CONFIG` to a curl configuration file with the needed credentials and, if needed, `SOLR_BASE_URL` for HTTPS.

## Operator steps

1. Stop the application, background indexers, and the production Solr service. Prevent the service manager from restarting them until the script completes. Run the migration under the Solr service account.
2. Provide the absolute paths to the Solr home, both Solr distributions, and both JDKs:

   ```bash
   bash installation/migrate-solr8-indexes.sh \
     /var/solr/data \
     /opt/solr-9.11.0 \
     /opt/solr-10.1.0 \
     /usr/lib/jvm/jdk-17 \
     /usr/lib/jvm/jdk-21
   ```

   These paths are examples; use the actual paths on the host. The default core list is `catalog users`; pass additional or different affected core names after the JDK paths. Set `MIGRATION_PORT`, `SOLR_MODULES`, and `SOLR_JAVA_MEM` in the environment if the defaults (18983, `analysis-extras`, and `-Xms2g -Xmx16g`) do not fit production.

3. Require the final message `All ... cores loaded in Solr 10 with zero initialization failures`, and compare the reported document counts with the pre-migration counts. Then start the normal Solr 10.1 service and application. Exercise login, user management, and representative catalog searches before reopening traffic.

## Failure and rollback

If the script fails, do **not** start the production Solr 10 service against a partly migrated index. Inspect the error and the printed temporary directory. If interrupted during `UPGRADEINDEX`, the script leaves temporary Solr 9 running and prints its port; inspect that task before stopping it. Its temporary `solr.xml` is still in place until the script is resumed or the original is restored manually from the printed directory. Restore the backed-up Solr home if a clean retry is needed.

`UPGRADEINDEX` reconstructs documents from stored fields and docValues. Equal document counts prove that the migration retained the same number of live documents, but they do not prove every field or query behaves identically. Check representative records and application flows against the backup before production cutover.

References: [Solr reindexing guide](https://solr.apache.org/guide/solr/10_1/indexing-guide/reindexing.html), [Solr control script reference](https://solr.apache.org/guide/solr/10_1/deployment-guide/solr-control-script-reference.html), [Solr 9.11 UPGRADEINDEX API](https://solr.apache.org/docs/9_11_0/core/org/apache/solr/handler/admin/api/UpgradeCoreIndex.html).

## Validation performed

The script was run end to end using native Solr 9.11 and Solr 10.1 launchers on an isolated copy of the original Lucene 8 `users` index. It completed the upgrade and Solr 10 returned all 33 documents with no core initialization failures. The 9,057,428-document `catalog` upgrade was verified in the local deployment using the same Solr API and Lucene helper, but the complete host script has not been run on a production-sized catalog copy.
