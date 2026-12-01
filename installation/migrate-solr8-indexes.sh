#!/usr/bin/env bash
# Migrate standalone Solr indexes first created by Lucene 8 to Solr 10.1.
# Run as the Solr service account with the application and Solr service stopped.
set -Eeuo pipefail

usage() {
  echo "Usage: $0 SOLR_HOME SOLR_9_11_DIR SOLR_10_1_DIR JDK_17_HOME JDK_21_HOME [core ...]" >&2
  echo "Default cores: catalog users" >&2
  exit 2
}
(( $# >= 5 )) || usage
for required in curl jq awk realpath stat find; do
  command -v "$required" >/dev/null || { echo "Missing command: $required" >&2; exit 2; }
done
[[ $(uname -s) == Linux ]] || { echo 'This script runs on the Linux Solr host.' >&2; exit 2; }

solr_home=$(realpath -- "$1")
solr9_dir=$(realpath -- "$2")
solr10_dir=$(realpath -- "$3")
jdk17_home=$(realpath -- "$4")
jdk21_home=$(realpath -- "$5")
shift 5
if (( $# )); then cores=("$@"); else cores=(catalog users); fi
[[ -f $solr_home/solr.xml && -w $solr_home/solr.xml && -w $solr_home ]] || usage
for path in "$solr9_dir/bin/solr" "$solr10_dir/bin/solr" \
  "$jdk17_home/bin/java" "$jdk17_home/bin/javac" "$jdk21_home/bin/java"; do
  [[ -x $path ]] || { echo "Missing executable: $path" >&2; exit 2; }
done
for core in "${cores[@]}"; do
  [[ $core =~ ^[a-zA-Z0-9_-]+$ ]] || { echo "Invalid core name: $core" >&2; exit 2; }
  [[ -f $solr_home/$core/core.properties && -d $solr_home/$core/data/index ]] || {
    echo "Missing core or index: $core" >&2; exit 2;
  }
  [[ $(stat -c '%u' "$solr_home/$core/data/index") == "$(id -u)" ]] || {
    echo "Run as the owner of $core/data/index (the Solr service account)." >&2; exit 2;
  }
done
grep -q '<solrcloud>' "$solr_home/solr.xml" || {
  echo 'solr.xml has no <solrcloud> section for the Solr 9 compatibility overlay.' >&2; exit 2;
}
if grep -Eq 'name="(hostContext|genericCoreNodeNames|shardsWhitelist)"' "$solr_home/solr.xml"; then
  echo 'solr.xml contains a setting rejected by Solr 10; update it first.' >&2
  exit 2
fi
if command -v pgrep >/dev/null && pgrep -af -- "-Dsolr.solr.home=$solr_home" >/dev/null; then
  echo "A Solr process appears to be using $solr_home. Stop it first." >&2
  exit 2
fi

shopt -s nullglob
lucene_jars=("$solr9_dir"/server/solr-webapp/webapp/WEB-INF/lib/lucene-core-*.jar)
(( ${#lucene_jars[@]} == 1 )) || { echo 'Expected one Lucene core JAR in Solr 9.11.' >&2; exit 2; }
port=${MIGRATION_PORT:-18983}
[[ $port =~ ^[0-9]+$ ]] && (( port >= 1024 && port <= 55535 )) || {
  echo 'MIGRATION_PORT must be an unprivileged port at most 55535.' >&2; exit 2;
}
base_url=${SOLR_BASE_URL:-http://127.0.0.1:$port/solr}
curl_args=(-fsS --max-time 20)
if [[ -n ${SOLR_CURL_CONFIG:-} ]]; then
  [[ -r $SOLR_CURL_CONFIG ]] || { echo 'SOLR_CURL_CONFIG is not readable.' >&2; exit 2; }
  curl_args+=(--config "$SOLR_CURL_CONFIG")
fi
if curl -sS --connect-timeout 2 "$base_url/admin/info/system" >/dev/null 2>&1; then
  echo "A Solr service already responds at $base_url. Stop it first." >&2
  exit 2
fi

work_dir=$(mktemp -d)
cp -p -- "$solr_home/solr.xml" "$work_dir/original-solr.xml"
xml_overlaid=0
running_version=0
upgrade_active=0
success=0

restore_xml() {
  (( xml_overlaid )) || return 0
  cp -p -- "$work_dir/original-solr.xml" "$solr_home/.solr.xml.restore.$$"
  mv -f -- "$solr_home/.solr.xml.restore.$$" "$solr_home/solr.xml"
  xml_overlaid=0
}
stop_test_solr() {
  case $running_version in
    9) JAVA_HOME="$jdk17_home" SOLR_JAVA_HOME="$jdk17_home" "$solr9_dir/bin/solr" stop -p "$port" >/dev/null ;;
    10) JAVA_HOME="$jdk21_home" SOLR_JAVA_HOME="$jdk21_home" "$solr10_dir/bin/solr" stop -p "$port" >/dev/null ;;
  esac
  running_version=0
}
cleanup() {
  local result=$?
  if (( upgrade_active )); then
    echo "Upgrade interrupted. Solr 9 on port $port was left running; inspect the task before stopping it." >&2
  else
    stop_test_solr || echo "Check whether temporary Solr on port $port is still running." >&2
    restore_xml || echo "Restore $work_dir/original-solr.xml to $solr_home/solr.xml manually." >&2
  fi
  if (( success )); then
    rm -rf -- "$work_dir"
  else
    echo "Migration stopped (exit $result). Temporary files: $work_dir" >&2
  fi
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

awk '
  { print }
  /<solrcloud>/ {
    print "    <str name=\"hostContext\">${hostContext:solr}</str>"
    inserted=1
  }
  END { if (!inserted) exit 1 }
' "$work_dir/original-solr.xml" > "$solr_home/.solr.xml.migration.$$"
chmod --reference="$work_dir/original-solr.xml" "$solr_home/.solr.xml.migration.$$"
mv -f -- "$solr_home/.solr.xml.migration.$$" "$solr_home/solr.xml"
xml_overlaid=1

api() { curl "${curl_args[@]}" "$base_url/$1"; }
wait_for_cores() {
  local version=$1 expected=$2 response i core ready loaded failures
  for ((i=0; i<120; i++)); do
    if response=$(api 'admin/cores?action=STATUS&wt=json' 2>/dev/null); then
      if (( version == 9 )); then
        ready=1
        for core in "${cores[@]}"; do
          jq -e --arg core "$core" '.status[$core].index.numDocs | type == "number"' \
            <<< "$response" >/dev/null || ready=0
          if jq -e --arg core "$core" '(.initFailures // {})[$core] != null' \
            <<< "$response" >/dev/null; then
            echo "$response" | jq --arg core "$core" '.initFailures[$core]' >&2
            return 1
          fi
        done
        (( ready )) && { printf '%s' "$response"; return 0; }
      else
        loaded=$(jq '.status | length' <<< "$response")
        failures=$(jq '(.initFailures // {}) | length' <<< "$response")
        if (( failures )); then
          jq '.initFailures' <<< "$response" >&2
          return 1
        fi
        (( loaded == expected )) && { printf '%s' "$response"; return 0; }
      fi
    fi
    sleep 2
  done
  echo "Timed out waiting for Solr $version cores. Check Solr logs." >&2
  return 1
}
start_solr() {
  local version=$1 dir java_home
  if (( version == 9 )); then dir=$solr9_dir; java_home=$jdk17_home
  else dir=$solr10_dir; java_home=$jdk21_home; fi
  JAVA_HOME="$java_home" SOLR_JAVA_HOME="$java_home" SOLR_MODULES="${SOLR_MODULES:-analysis-extras}" \
    SOLR_JAVA_MEM="${SOLR_JAVA_MEM:--Xms2g -Xmx16g}" SOLR_HOST_BIND=127.0.0.1 \
    "$dir/bin/solr" start --user-managed --solr-home "$solr_home" -p "$port"
  running_version=$version
}

declare -A before
expected_cores=$(find "$solr_home" -mindepth 2 -maxdepth 2 -name core.properties | wc -l)
echo "Starting Solr 9.11 from $solr9_dir on port $port."
start_solr 9
status=$(wait_for_cores 9 0)
for core in "${cores[@]}"; do
  before[$core]=$(jq -er --arg core "$core" '.status[$core].index.numDocs' <<< "$status")
  echo "$core: ${before[$core]} documents before upgrade"
done
for core in "${cores[@]}"; do
  request_id="lucene9_${core}_$$"
  echo "Upgrading $core with Solr 9.11 UPGRADEINDEX (this can take hours)."
  upgrade_active=1
  api "admin/cores?action=UPGRADEINDEX&core=$core&async=$request_id&wt=json" \
    | jq -e '.responseHeader.status == 0' >/dev/null
  failed_polls=0
  poll_count=0
  while :; do
    if result=$(api "admin/cores?action=REQUESTSTATUS&requestid=$request_id&wt=json" 2>/dev/null); then
      failed_polls=0
      state=$(jq -r '.STATUS // "unknown"' <<< "$result")
      case "$state" in
        completed)
          jq -e '.response.upgradeStatus == "UPGRADE_SUCCESSFUL" or .response.upgradeStatus == "NO_UPGRADE_NEEDED"' \
            <<< "$result" >/dev/null || { echo "$result" | jq . >&2; exit 1; }
          echo "$core: $(jq -r '.response.upgradeStatus' <<< "$result")"
          break ;;
        failed) echo "$result" | jq . >&2; exit 1 ;;
        running|submitted)
          (( ++poll_count ))
          if (( poll_count % 10 == 0 )); then
            echo "$core: still upgrading ($(date '+%Y-%m-%d %H:%M:%S'))"
          fi
          sleep 30 ;;
        *) echo "Unexpected upgrade state: $state" >&2; exit 1 ;;
      esac
    else
      (( ++failed_polls < 20 )) || { echo 'Solr 9 stopped responding for ten minutes.' >&2; exit 1; }
      echo 'Waiting for Solr 9 to respond...' >&2
      sleep 30
    fi
  done
  status=$(api 'admin/cores?action=STATUS&wt=json')
  after=$(jq -er --arg core "$core" '.status[$core].index.numDocs' <<< "$status")
  [[ $after == "${before[$core]}" ]] || { echo "$core count changed: ${before[$core]} -> $after" >&2; exit 1; }
  upgrade_active=0
done

stop_test_solr
restore_xml

# UPGRADEINDEX rewrites segments, but the Lucene 8 creation marker remains.
# Check every segment before writing a fresh Lucene 9 commit.
cat > "$work_dir/RefreshIndexCreationVersion.java" <<'JAVA'
import java.nio.file.Path;
import org.apache.lucene.index.SegmentCommitInfo;
import org.apache.lucene.index.SegmentInfos;
import org.apache.lucene.store.FSDirectory;

public class RefreshIndexCreationVersion {
  public static void main(String[] args) throws Exception {
    if (args.length != 1) throw new IllegalArgumentException("index path required");
    try (FSDirectory directory = FSDirectory.open(Path.of(args[0]))) {
      SegmentInfos old = SegmentInfos.readLatestCommit(directory);
      if (old.getIndexCreatedVersionMajor() < 8 || old.getIndexCreatedVersionMajor() > 9)
        throw new IllegalStateException("Unexpected creation major: " + old.getIndexCreatedVersionMajor());
      for (SegmentCommitInfo segment : old) {
        if (segment.info.getMinVersion() == null || segment.info.getMinVersion().major < 9)
          throw new IllegalStateException("Lucene 8 segment remains: " + segment.info.name);
      }
      if (old.getIndexCreatedVersionMajor() == 9) {
        System.out.println("Creation major already 9; " + old.size() + " segments checked");
        return;
      }
      SegmentInfos refreshed = new SegmentInfos(9);
      refreshed.addAll(old);
      refreshed.counter = old.counter;
      refreshed.version = old.version;
      refreshed.userData = old.userData;
      refreshed.updateGeneration(old);
      refreshed.commit(directory);
      SegmentInfos check = SegmentInfos.readLatestCommit(directory);
      if (check.getIndexCreatedVersionMajor() != 9 || check.size() != old.size()
          || check.totalMaxDoc() != old.totalMaxDoc())
        throw new IllegalStateException("Index metadata verification failed");
      System.out.println("Creation major 8 -> 9; " + check.size() + " segments checked");
    }
  }
}
JAVA
"$jdk17_home/bin/javac" -cp "${lucene_jars[0]}" "$work_dir/RefreshIndexCreationVersion.java"
for core in "${cores[@]}"; do
  "$jdk17_home/bin/java" -cp "$work_dir:${lucene_jars[0]}" \
    RefreshIndexCreationVersion "$solr_home/$core/data/index"
done

echo "Starting Solr 10.1 from $solr10_dir for final validation."
start_solr 10
status=$(wait_for_cores 10 "$expected_cores")
for core in "${cores[@]}"; do
  count=$(jq -er --arg core "$core" '.status[$core].index.numDocs' <<< "$status")
  [[ $count == "${before[$core]}" ]] || { echo "$core count changed: ${before[$core]} -> $count" >&2; exit 1; }
  query=$(api "$core/select?q=*:*&rows=0&wt=json")
  found=$(jq -er '.response.numFound' <<< "$query")
  [[ $found == "$count" ]] || { echo "$core query count differs: $found != $count" >&2; exit 1; }
  echo "$core: $count documents verified in Solr 10"
done
stop_test_solr
echo "All $expected_cores cores loaded in Solr 10 with zero initialization failures."
echo 'Migration verified. Start the normal Solr service and application deployment.'
success=1
