#!/bin/bash
# بناء حديث بأدوات أندرويد الجاهزة على GitHub. الاستخدام: bash build.sh 33  أو  bash build.sh 28
set -e
cd "$(dirname "$0")"
T=${1:-33}
SDK=${ANDROID_HOME:-$ANDROID_SDK_ROOT}
BT=$(ls -d $SDK/build-tools/* | sort -V | tail -1)
JAR=$(ls -d $SDK/platforms/android-* | sort -V | tail -1)/android.jar
echo "build-tools: $BT"; echo "jar: $JAR"
rm -rf work res && mkdir -p work/gen work/classes res/drawable && cp icon.png res/drawable/
$BT/aapt2 compile --dir res -o work/res.zip
$BT/aapt2 link -o work/u.apk -I $JAR --manifest AndroidManifest.xml --min-sdk-version 23 --target-sdk-version $T --version-code 2 --version-name 2.0 --java work/gen work/res.zip
javac -encoding utf-8 -source 8 -target 8 -bootclasspath $JAR -d work/classes *.java $(find work/gen -name R.java)
$BT/d8 --release --min-api 23 --lib $JAR --output work $(find work/classes -name '*.class')
(cd work && zip -q u.apk classes.dex)
$BT/zipalign -f -p 4 work/u.apk work/a.apk
$BT/apksigner sign --ks key.jks --ks-pass pass:walow123 --out naghm-walow-t$T.apk work/a.apk
$BT/apksigner verify --print-certs naghm-walow-t$T.apk | head -2
