#!/usr/bin/env bash
set -euo pipefail
set +x
umask 077
repo=W0rd3r566/Axon-IDE
cd "${1:-$(dirname "$0")}"
for f in Axon-signing.p12 Axon-signing.pass; do
    [[ -s "$f" ]] || { echo "Не найден $f. Положи оба файла рядом со скриптом."; exit 1; }
done
command -v gh >/dev/null || { echo "Нужен GitHub CLI (gh). В Termux — pkg install gh"; exit 1; }
gh auth status -h github.com >/dev/null 2>&1 || gh auth login --hostname github.com --web --git-protocol https
[[ "$(gh api user --jq .login)" == "W0rd3r566" ]] || { echo "Нужен вход в W0rd3r566"; exit 1; }
[[ "$(gh api "repos/$repo" --jq .id)" == 1518765024 ]] || exit 1
if command -v keytool >/dev/null; then
    digest=$(keytool -exportcert -alias axon -keystore Axon-signing.p12 -storepass:file Axon-signing.pass | sha256sum | cut -d' ' -f1)
    [[ "$digest" == a34719c697d91024ed814acd5d45768cdc2609b2b272dca99a5c3f9f386970d9 ]] || { echo "Неверный сертификат"; exit 1; }
fi
base64 < Axon-signing.p12 | tr -d '\r\n' | gh secret set AXON_KEY_B64 -R "$repo"
tr -d '\r\n' < Axon-signing.pass | gh secret set AXON_STORE_PASS -R "$repo"
gh secret list -R "$repo" --json name --jq '.[].name | select(startswith("AXON_"))'
echo 'Готово. Следующий релиз можно выпустить в Actions → Axon Android → Run workflow.'
