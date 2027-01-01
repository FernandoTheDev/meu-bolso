#!/usr/bin/env bash
# Testes headless da lógica pura (sem Android, sem emulador).
set -euo pipefail
APP="$(cd "$(dirname "$0")/.." && pwd)"
JAVA_HOME="${JAVA_HOME:-$HOME/workspace/tools/jdk}"
export PATH="$JAVA_HOME/bin:$PATH"
OUT="$APP/build/tests"
rm -rf "$OUT"
mkdir -p "$OUT"
SRC="$APP/src/br/com/fernandothedev/exemplo"
javac -encoding UTF-8 -d "$OUT" \
  "$SRC/Types.java" \
  "$SRC/CaixaImport.java" \
  "$APP/tests/CaixaImportTest.java"
java -cp "$OUT" br.com.fernandothedev.exemplo.CaixaImportTest

# Formatação de dinheiro pura, sem double.
javac -encoding UTF-8 -d "$OUT" "$SRC/Money.java" "$APP/tests/MoneyTest.java"
java -cp "$OUT" br.com.fernandothedev.exemplo.MoneyTest
javac -encoding UTF-8 -d "$OUT" "$SRC/PinHash.java" "$APP/tests/PinHashTest.java"
java -cp "$OUT" br.com.fernandothedev.exemplo.PinHashTest

# Animação do Bibo: máquina de estados pura, sem salto entre poses.
javac -encoding UTF-8 -d "$OUT" "$SRC/BiboAnimator.java" "$APP/tests/BiboAnimatorTest.java"
java -cp "$OUT" br.com.fernandothedev.exemplo.BiboAnimatorTest

# Backup precisa guardar a configuração da integração e as marcas dos
# lançamentos gerados, para restaurar não duplicar importação antiga.
grep -q '"caixa_integration"' "$SRC/BolsoFeatures.java"
grep -q 'optJSONObject("caixa_integration")' "$SRC/BolsoFeatures.java"
grep -q 'ENVIAR_RESUMO' "$APP/AndroidManifest.xml"
echo "backup/integração: bloco presente na escrita e na leitura"

# Open Finance pessoal: lógica pura com JSON fictício.
javac -encoding UTF-8 -d "$OUT" \
  "$SRC/Types.java" \
  "$SRC/Categorizer.java" \
  "$SRC/PluggyImport.java" \
  "$APP/tests/PluggyImportTest.java" \
  "$APP/tests/CategorizerTest.java"
java -cp "$OUT" br.com.fernandothedev.exemplo.PluggyImportTest
java -cp "$OUT" br.com.fernandothedev.exemplo.CategorizerTest

# Aprendizado de categorização entra no backup; segredo continua fora.
grep -q '"cat_learning"' "$SRC/BolsoFeatures.java"
grep -q 'optJSONArray("cat_learning")' "$SRC/BolsoFeatures.java"
echo "categorização: aprendizado presente na escrita e na leitura do backup"

# Segredo fora de backup/CSV e criptografado no aparelho.
if grep -n "clientSecret\|SECRET_PREFIX\|openfinance_secret" "$SRC/BolsoFeatures.java" | grep -v "OpenFinance.clearAll"; then
  echo "credencial do Open Finance vazou para BolsoFeatures" >&2
  exit 1
fi
grep -q 'openfinance_tombstones' "$SRC/BolsoFeatures.java"
grep -q 'AndroidKeyStore' "$SRC/OpenFinance.java"
grep -q 'AES/GCM/NoPadding' "$SRC/OpenFinance.java"
grep -q 'android.permission.INTERNET' "$APP/AndroidManifest.xml"
echo "open finance: segredo fora do backup, Keystore e permissão presentes"

# Expansao do Bibo: modelo novo, poderes e calculadoras (dezembro exato).
ANDROID_JAR="${ANDROID_JAR:-$HOME/workspace/tools/android-sdk/platforms/android-34/android.jar}"
javac -encoding UTF-8 -cp "$ANDROID_JAR" -d "$OUT" \
  "$SRC/Types.java" \
  "$SRC/Money.java" \
  "$SRC/AssistantBrain.java" \
  "$SRC/BiboIntentEngine.java" \
  "$SRC/BiboCalc.java" \
  "$SRC/Categorizer.java" \
  "$SRC/PluggyImport.java" \
  "$SRC/BiboPowers.java" \
  "$APP/tests/BiboExpansionTest.java"
java -cp "$OUT" br.com.fernandothedev.exemplo.BiboExpansionTest \
  "$APP/assets/model/bibo_intents.bin"

# Multi-intenção + texto rico do Bibo + fluxo genérico x Pix (1.7.0).
javac -encoding UTF-8 -cp "$ANDROID_JAR" -d "$OUT" \
  "$SRC/Types.java" \
  "$SRC/Money.java" \
  "$SRC/AssistantBrain.java" \
  "$SRC/BiboIntentEngine.java" \
  "$SRC/BiboCalc.java" \
  "$SRC/Categorizer.java" \
  "$SRC/PluggyImport.java" \
  "$SRC/BiboPowers.java" \
  "$SRC/BiboRichText.java" \
  "$SRC/MultiIntent.java" \
  "$APP/tests/MultiIntentTest.java" \
  "$APP/tests/BiboRichTextTest.java"
java -cp "$OUT" br.com.fernandothedev.exemplo.MultiIntentTest "$APP/assets/model/"
java -cp "$OUT" br.com.fernandothedev.exemplo.BiboRichTextTest

# Linguagem informal brasileira (1.8.0): ações sem conector, verbo
# implícito, abreviações, cortesia e ambiguidade que pergunta.
javac -encoding UTF-8 -d "$OUT" \
  "$SRC/Types.java" \
  "$SRC/Money.java" \
  "$SRC/FinanceTime.java" \
  "$SRC/FinanceProjection.java" \
  "$SRC/InformalFinance.java" \
  "$APP/tests/InformalFinanceTest.java" \
  "$APP/tests/FinanceLanguageTest.java"
java -cp "$OUT" br.com.fernandothedev.exemplo.InformalFinanceTest
java -cp "$OUT" br.com.fernandothedev.exemplo.FinanceLanguageTest

# Refatoração string -> enum com índice numérico: dado antigo, código
# desconhecido, mês como número (dezembro = 12), tags/operação em bits.
javac -encoding UTF-8 -d "$OUT" \
  "$SRC/Types.java" \
  "$SRC/Categorizer.java" \
  "$SRC/PluggyImport.java" \
  "$APP/tests/TypesTest.java"
java -cp "$OUT" br.com.fernandothedev.exemplo.TypesTest

# Regressão 1.8.3: conciliação Caixa x banco (sintético) e baterias
# de fuzz reproduzíveis com seeds fixas (tests/FuzzBatteries.java).
javac -encoding UTF-8 -d "$OUT" \
  "$SRC/Types.java" \
  "$SRC/Categorizer.java" \
  "$SRC/PluggyImport.java" \
  "$SRC/Reconcile.java" \
  "$APP/tests/ReconcileTest.java"
java -cp "$OUT" br.com.fernandothedev.exemplo.ReconcileTest
javac -encoding UTF-8 -d "$OUT" \
  "$SRC/Types.java" \
  "$SRC/Money.java" \
  "$SRC/FinanceTime.java" \
  "$SRC/FinanceProjection.java" \
  "$SRC/InformalFinance.java" \
  "$APP/tests/FuzzBatteries.java"
java -cp "$OUT" br.com.fernandothedev.exemplo.FuzzBatteries

# 1.9.0: classificador unificado, frame, fatos e protótipos.
javac -encoding UTF-8 -cp "$ANDROID_JAR" -d "$OUT" \
  "$SRC/Types.java" \
  "$SRC/AssistantBrain.java" \
  "$SRC/BiboNormalize.java" \
  "$SRC/BiboUnified.java" \
  "$SRC/BiboFrame.java" \
  "$SRC/BiboFactCheck.java" \
  "$SRC/BiboPrototypes.java" \
  "$APP/tests/BiboUnifiedTest.java"
java -cp "$OUT" br.com.fernandothedev.exemplo.BiboUnifiedTest \
  "$APP/assets/model/bibo_unified.bin"
