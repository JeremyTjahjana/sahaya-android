#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
cache="$PWD/.gradle-user/caches/modules-2/files-2.1"
mkdir -p app/build/domain-check
compiler=$(find "$cache/org.jetbrains.kotlin/kotlin-compiler-embeddable/2.3.10" "$cache/org.jetbrains.kotlin/kotlin-stdlib/2.3.10" "$cache/org.jetbrains.kotlin/kotlin-script-runtime/2.3.10" "$cache/org.jetbrains.kotlin/kotlin-reflect/1.6.10" "$cache/org.jetbrains/annotations" "$cache/org.jetbrains.kotlinx/kotlinx-coroutines-core-jvm" -name '*.jar' -print | paste -sd:)
stdlib=$(find "$cache/org.jetbrains.kotlin/kotlin-stdlib/2.3.10" -name '*.jar' -print | head -1)
junit=$(find "$cache/junit/junit/4.13.2" "$cache/org.hamcrest/hamcrest-core" -name '*.jar' -print | paste -sd:)
java -cp "$compiler" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 -classpath "$stdlib:$junit" -d app/build/domain-check/domain.jar \
 app/src/main/java/id/sahaya/app/{Session,PlaceRanking,TripCapturePolicy,ShiftWindow,TrackingPolicy,PrepPolicy,DevClock,ProviderPolicy,BmkgPolicy,SimulationState,StopWindow,ProfileDraft,BogorCoordinates}.kt \
 app/src/test/java/id/sahaya/app/{PlaceRankingTest,TripCapturePolicyTest,MigrationPolicyTest,DevSimulationTest,StopWindowTest,SessionTest,RedesignTest}.kt
java -cp "app/build/domain-check/domain.jar:$stdlib:$junit" org.junit.runner.JUnitCore id.sahaya.app.PlaceRankingTest id.sahaya.app.TripCapturePolicyTest id.sahaya.app.MigrationPolicyTest id.sahaya.app.DevSimulationTest id.sahaya.app.StopWindowTest id.sahaya.app.SessionTest id.sahaya.app.RedesignTest
