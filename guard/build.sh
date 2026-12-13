#!/usr/bin/env bash
# ============================================================================
#  build.sh — compila o NOMH Guard sem Gradle: aapt2 -> javac -> d8 -> zipalign -> apksigner
#
#  Requer: JDK 17+, Android SDK (build-tools 34, platform android-34) e python3.
#     export ANDROID_HOME=/c/Users/<voce>/android-sdk      # ou JAVA_HOME + SDK no PATH
#     bash guard/build.sh                                  # -> guard/NomhGuard.apk
#
#  A chave fica em guard/nomh.keystore (nao versionada). Atualizacoes precisam da MESMA chave.
# ============================================================================
set -euo pipefail
cd "$(dirname "$0")"

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK" ]; then
  for d in "$HOME/android-sdk" "$HOME/AppData/Local/Android/Sdk" "$HOME/Library/Android/sdk" \
           "$HOME/Android/Sdk" /usr/lib/android-sdk; do
    [ -d "$d/build-tools" ] && SDK="$d" && break
  done
fi
[ -n "$SDK" ] && [ -d "$SDK/build-tools" ] || { echo "Android SDK nao encontrado (defina ANDROID_HOME)"; exit 1; }
BT="$SDK/build-tools/$(ls "$SDK/build-tools" | sort -V | tail -1)"
AJ="$SDK/platforms/android-34/android.jar"
[ -f "$AJ" ] || AJ="$(ls -d "$SDK"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -1 || true)"
[ -f "${AJ:-}" ] || { echo "instale: sdkmanager \"platforms;android-34\""; exit 1; }
JAVA_HOME="${JAVA_HOME:-/c/Program Files/Java/jdk-17}"
JAVAC="$JAVA_HOME/bin/javac"; JAVA="$JAVA_HOME/bin/java"; KEYTOOL="$JAVA_HOME/bin/keytool"
[ -x "$JAVAC" ] || { echo "JDK 17 nao encontrado (defina JAVA_HOME)"; exit 1; }
# python 3 de verdade (no Windows "python3" pode ser o atalho da Microsoft Store, que falha)
PY=""
for cand in python python3 py; do
  if command -v "$cand" >/dev/null 2>&1 && "$cand" -c 'import sys; sys.exit(0 if sys.version_info[0]==3 else 1)' >/dev/null 2>&1; then PY="$cand"; break; fi
done
[ -n "$PY" ] || { echo "python 3 necessario"; exit 1; }

# no Windows os .bat precisam ser chamados pelo java
BAT=""
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) BAT=1 ;; esac
d8()      { if [ -n "$BAT" ]; then "$JAVA" -Xmx1024M -cp "$BT/lib/d8.jar" com.android.tools.r8.D8 "$@"; else "$BT/d8" "$@"; fi; }
apksigner() { if [ -n "$BAT" ]; then "$JAVA" -jar "$BT/lib/apksigner.jar" "$@"; else "$BT/apksigner" "$@"; fi; }

rm -rf build && mkdir -p build/classes
echo "== aapt2 (manifest)"
"$BT/aapt2" link -o build/base.apk -I "$AJ" --manifest AndroidManifest.xml \
  --min-sdk-version 26 --target-sdk-version 29 --version-code 1 --version-name 1.0

echo "== javac"
find src -name '*.java' > build/sources.txt
"$JAVAC" -source 8 -target 8 -Xlint:-options -bootclasspath "$AJ" -d build/classes @build/sources.txt

echo "== d8"
d8 --release --min-api 26 --lib "$AJ" --output build $(find build/classes -name '*.class')

echo "== empacotando classes.dex no apk"
"$PY" - <<'PY'
import zipfile, shutil, os
src = 'build/base.apk'; dst = 'build/unaligned.apk'
with zipfile.ZipFile(src) as zin, zipfile.ZipFile(dst, 'w', zipfile.ZIP_DEFLATED) as zout:
    for item in zin.infolist():
        zout.writestr(item, zin.read(item.filename))
    zout.write('build/classes.dex', 'classes.dex')
print('   classes.dex adicionado')
PY

echo "== zipalign"
"$BT/zipalign" -f -p 4 build/unaligned.apk build/aligned.apk

if [ ! -f nomh.keystore ]; then
  echo "== gerando chave (guard/nomh.keystore) — GUARDE, atualizacoes precisam dela"
  "$KEYTOOL" -genkeypair -keystore nomh.keystore -alias nomh -keyalg RSA -keysize 2048 \
    -validity 10000 -storepass nomhguard -keypass nomhguard -dname "CN=NOMH Guard, O=no-on-my-home" 2>/dev/null
fi

echo "== apksigner"
apksigner sign --ks nomh.keystore --ks-pass pass:nomhguard --key-pass pass:nomhguard \
  --min-sdk-version 26 --out NomhGuard.apk build/aligned.apk
apksigner verify --print-certs NomhGuard.apk | head -3
echo
echo "pronto: $(pwd)/NomhGuard.apk"
ls -l NomhGuard.apk
