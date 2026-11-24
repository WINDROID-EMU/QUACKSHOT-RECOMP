#!/bin/bash
set -e
PROJECT_ROOT="$(pwd)"
BUILD_DIR="/tmp/gh_action_build"

echo "Configurando ferramentas do Android SDK..."
BUILD_TOOLS_DIR=$(ls -d $ANDROID_HOME/build-tools/* | sort -V | tail -n 1)
export PATH="$BUILD_TOOLS_DIR:$PATH"
ANDROID_JAR=$(ls -d $ANDROID_HOME/platforms/android-*/android.jar | sort -V | tail -n 1)

echo "Usando Build Tools: $BUILD_TOOLS_DIR"
echo "Usando Android JAR: $ANDROID_JAR"

rm -rf "$BUILD_DIR"
mkdir -p "$BUILD_DIR/gen" "$BUILD_DIR/classes" "$BUILD_DIR/apk/lib/arm64-v8a" "$BUILD_DIR/src_all"

echo "=== 1. Copiando bibliotecas nativas ==="
cp -r "$PROJECT_ROOT/app/src/main/jniLibs/"* "$BUILD_DIR/apk/lib/"

echo "=== 2. Gerando R.java via aapt ==="
aapt package -f -m \
    -J "$BUILD_DIR/gen" \
    -M "$PROJECT_ROOT/app/src/main/AndroidManifest.xml" \
    -S "$PROJECT_ROOT/app/src/main/res" \
    -I "$ANDROID_JAR"

echo "=== 3. Compilando classes Java ==="
cp -r "$PROJECT_ROOT/app/src/main/java/"* "$BUILD_DIR/src_all/"
cp -r "$BUILD_DIR/gen/"* "$BUILD_DIR/src_all/"

cd "$BUILD_DIR"
find src_all -name "*.java" > sources.txt
javac -source 8 -target 8 -cp "$ANDROID_JAR" -d classes @sources.txt

echo "=== 4. Gerando classes.dex ==="
if command -v d8 &> /dev/null; then
    d8 --output apk/ $(find classes -name "*.class")
elif command -v dx &> /dev/null; then
    dx --dex --output=apk/classes.dex classes
fi

echo "=== 5. Empacotando APK ==="
aapt package -f \
    -M "$PROJECT_ROOT/app/src/main/AndroidManifest.xml" \
    -S "$PROJECT_ROOT/app/src/main/res" \
    -A "$PROJECT_ROOT/app/src/main/assets" \
    -I "$ANDROID_JAR" \
    -F Quackshot_unaligned.apk

cd "$BUILD_DIR/apk"
aapt add ../Quackshot_unaligned.apk classes.dex lib/arm64-v8a/libquackshot_native.so
cd "$BUILD_DIR"

echo "=== 6. Alinhando e assinando APK ==="
zipalign -f -p 4 Quackshot_unaligned.apk Quackshot_aligned.apk
apksigner sign --ks "$PROJECT_ROOT/release.keystore" --ks-pass pass:quackshot123 --ks-key-alias release \
    --out "$PROJECT_ROOT/QuackshotRecomp-release.apk" Quackshot_aligned.apk

echo "=== APK gerado com sucesso em QuackshotRecomp-release.apk! ==="
