#!/usr/bin/env bash
# Lancez ce script uniquement sur l'appareil personnel du propriétaire du dépôt.
set -euo pipefail
set +x
umask 077
repo=imBigo/Stationnement-Blainville
dir="$HOME/.local/share/Stationnement-Blainville/signature"
key="$dir/upload.p12"
pw="$dir/password.txt"
die() { echo "Erreur : $*" >&2; exit 1; }

for cmd in gh keytool base64; do
  command -v "$cmd" >/dev/null || die "Commande manquante : $cmd."
done
export GH_HOST=github.com
[[ "$(gh api user --jq .login)" == imBigo ]] || die "Connectez le compte imBigo à GitHub CLI."
[[ "$(gh api "repos/$repo" --jq .permissions.admin)" == true ]] || die "Accès administrateur au dépôt requis."

names=$(gh secret list --repo "$repo" --json name --jq '.[].name')
has_secret() { grep -qx "$1" <<< "$names"; }

if has_secret ANDROID_KEYSTORE_BASE64 && has_secret ANDROID_KEYSTORE_PASSWORD; then
  echo "Les deux secrets Actions existent déjà. Aucune modification."
  exit 0
fi
if has_secret ANDROID_KEYSTORE_BASE64 || has_secret ANDROID_KEYSTORE_PASSWORD; then
  [[ -f "$dir/setup-pending" ]] || die "Configuration partielle déjà présente. Aucun secret ne sera remplacé."
fi

if [[ -e "$dir" ]]; then
  [[ -s "$key" && -s "$pw" ]] || die "Dossier de signature incomplet. Restaurez votre sauvegarde."
  echo "Réutilisation de la clé locale."
else
  # Never create another key for an app that already has a stable signing identity.
  latest=$(gh api "repos/$repo/releases/latest" --jq .tag_name)
  [[ "$latest" == v2.1 ]] || die "Dernière version $latest. Restaurez la clé d'origine avant de continuer."
  mkdir -p "$dir"
  head -c 36 /dev/urandom | base64 | tr -d '\r\n' > "$pw"
  keytool -genkeypair -keystore "$key" -storetype PKCS12 -alias upload \
    -storepass:file "$pw" -keyalg RSA -keysize 3072 -validity 15000 \
    -dname "CN=Stationnement Blainville,O=imBigo,C=CA"
fi
keytool -list -keystore "$key" -alias upload -storepass:file "$pw"
echo "Sauvegardez le dossier $dir dans un endroit privé, hors du dépôt."
echo "Le fichier upload.p12 et son mot de passe sont indispensables aux futures mises à jour."
touch "$dir/setup-pending"
if ! has_secret ANDROID_KEYSTORE_PASSWORD; then
  gh secret set ANDROID_KEYSTORE_PASSWORD --repo "$repo" < "$pw"
fi
if ! has_secret ANDROID_KEYSTORE_BASE64; then
  base64 < "$key" | tr -d '\r\n' | gh secret set ANDROID_KEYSTORE_BASE64 --repo "$repo"
fi
rm -f "$dir/setup-pending"
echo "Signature permanente configurée pour $repo."
