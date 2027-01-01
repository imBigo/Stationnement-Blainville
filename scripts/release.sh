#!/usr/bin/env bash
# Executed in three separate steps so the signer has no release token.
set -euo pipefail
die() { echo "::error::$*" >&2; exit 1; }
: "${RUNNER_TEMP:?}" "${GITHUB_REPOSITORY:?}"
tools=$(find "${ANDROID_HOME:?}/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)
[[ -x "$tools/apksigner" && -x "$tools/aapt" ]] || die "Outils de compilation Android absents."
asset=Stationnement-Blainville.apk
unsigned="$RUNNER_TEMP/unsigned/app-release-unsigned.apk"
out="$RUNNER_TEMP/$asset"
previous="$RUNNER_TEMP/previous.apk"
package=com.aistudio.blainvilleparking.k7m2x9

metadata() {
  local info
  info=$("$tools/aapt" dump badging "$1")
  [[ "$info" == "package: name='$package' "* ]] || die "Identifiant Android inattendu."
  code=$(sed -n "1s/.*versionCode='\([0-9]*\)'.*/\1/p" <<< "$info")
  version=$(sed -n "1s/.*versionName='\([^']*\)'.*/\1/p" <<< "$info")
  [[ "$code" =~ ^[1-9][0-9]*$ && "$version" =~ ^[0-9]+(\.[0-9]+)+$ ]] || die "Version APK invalide."
  if [[ "$1" != "$previous" && "$info" == *application-debuggable* ]]; then
    die "Refus de publier une version de débogage."
  fi
}

fingerprint() {
  # The display label for a signer differs by Android Build Tools version.
  # Verify first, then compare the DER bytes of the actual X.509 certificates.
  local report
  report=$("$tools/apksigner" verify --print-certs-pem "$1") || die "Échec de la vérification de l’APK."
  python3 -c '
import hashlib, re, ssl, sys
report = sys.stdin.read()
blocks = re.findall(r"-----BEGIN CERTIFICATE-----.*?-----END CERTIFICATE-----", report, re.S)
digests = {hashlib.sha256(ssl.PEM_cert_to_DER_cert(pem)).hexdigest() for pem in blocks}
if len(digests) != 1:
    sys.exit(f"Nombre de certificats APK distincts inattendu : {len(digests)}")
print(digests.pop())
' <<< "$report"
}

case "${1:-}" in
  check)
    metadata "$unsigned"
    tag="v$version"
    if [[ "$GITHUB_REF" == refs/tags/* && "$GITHUB_REF" != "refs/tags/$tag" ]]; then
      die "Le tag doit être $tag."
    fi
    latest=$(gh api "repos/$GITHUB_REPOSITORY/releases/latest" --jq .tag_name)
    [[ "$latest" =~ ^v[0-9]+(\.[0-9]+)+$ ]] || die "Dernière publication introuvable."
    if [[ "$tag" == "$latest" ]]; then
      echo "La version $tag est déjà publiée. Son APK est conservé."
      echo "publish=false" >> "$GITHUB_OUTPUT"
      exit 0
    fi
    [[ "$(printf '%s\n' "$latest" "$tag" | sort -V | tail -1)" == "$tag" ]] || die "Version plus ancienne que $latest."
    new_code=$code
    gh release download "$latest" --repo "$GITHUB_REPOSITORY" --pattern "$asset" --output "$previous"
    metadata "$previous"
    [[ "v$version" == "$latest" ]] || die "La version de l'APK précédent ne correspond pas au tag."
    (( new_code > code )) || die "Le versionCode doit dépasser $code."
    old_cert=$(fingerprint "$previous")
    # One transition from the last ephemeral key. Never exempt future releases.
    if [[ "$latest" == v2.1 && "$code" == 3 && "$old_cert" == 94aa750c531094a906ac360b3af2cbcdfcccacdd38fe6dbeeff47799a408ae49 ]]; then
      old_cert=initial
    fi
    printf '%s\n' "$old_cert" > "$RUNNER_TEMP/expected-cert"
    echo "publish=true" >> "$GITHUB_OUTPUT"
    ;;

  sign)
    if [[ -z "${ANDROID_KEYSTORE_BASE64:-}" || -z "${ANDROID_KEYSTORE_PASSWORD:-}" ]]; then
      die "Signature non configurée. Lancez scripts/setup-signing.sh sur votre appareil puis relancez la publication."
    fi
    umask 077
    key=$(mktemp "$RUNNER_TEMP/signing.XXXXXX")
    trap 'rm -f "$key"' EXIT
    printf '%s' "$ANDROID_KEYSTORE_BASE64" | base64 --decode > "$key"
    unset ANDROID_KEYSTORE_BASE64
    "$tools/apksigner" sign --ks "$key" --ks-key-alias upload \
      --ks-pass env:ANDROID_KEYSTORE_PASSWORD --key-pass env:ANDROID_KEYSTORE_PASSWORD \
      --out "$out" "$unsigned"
    unset ANDROID_KEYSTORE_PASSWORD
    current=$(fingerprint "$out")
    expected=$(cat "$RUNNER_TEMP/expected-cert")
    [[ "$expected" == initial || "$current" == "$expected" ]] || die "Le certificat a changé. Restaurez la clé permanente."
    echo "Certificat de signature SHA-256 : $current"
    ;;

  publish)
    metadata "$out"
    tag="v$version"
    current=$(fingerprint "$out")
    expected=$(cat "$RUNNER_TEMP/expected-cert")
    notes="$RUNNER_TEMP/release-notes.md"
    {
      echo "Repères Blainville $tag (versionCode: $code)"
      echo
      if [[ "$expected" == initial ]]; then
        echo "### Première version avec signature permanente"
        echo "Les anciennes versions utilisaient des clés temporaires. Pour migrer, notez vos réglages et assurez-vous de pouvoir reconfigurer Bark avant de désinstaller l'ancienne version. La désinstallation efface les données locales."
        echo
      else
        [[ "$expected" == "$current" ]] || die "Certificat incompatible."
      fi
      if [[ -s "app/src/main/assets/releases/$version.txt" ]]; then
        cat "app/src/main/assets/releases/$version.txt"
        echo
        echo "Pour installer la mise à jour, ouvrez Réglages → À propos → Vérifier les mises à jour dans l’application."
      elif [[ "$tag" == v2.2 ]]; then
        echo "### Mises à jour dans l’application"
        echo "À partir de cette version, les prochaines mises à jour pourront être installées depuis l’application. Le téléchargement affiche sa progression et ne laisse aucun APK dans le dossier Téléchargements. Android vous demandera de confirmer."
        echo
        echo "Vous avez la 2.1.1 ? Ouvrez le fichier **$asset** ci-dessous et choisissez **Mettre à jour** sans désinstaller l’application."
        echo
        echo "Vous avez la 2.1 ou une version antérieure ? Consultez le [guide de migration](https://github.com/imBigo/Stationnement-Blainville#passer-à-la-signature-permanente) avant de désinstaller quoi que ce soit."
      elif [[ "$tag" == v2.2.1 ]]; then
        echo "### Affichage en mode portrait"
        echo "Sur téléphone, l’application reste à la verticale quand vous tournez l’appareil. Dans les fenêtres de faible hauteur, vous pouvez saisir l’heure de vérification au clavier."
        echo
        echo "Depuis la version 2.2, ouvrez **Paramètres → À propos → Vérifier les mises à jour**, puis touchez **Mettre à jour**."
      else
        echo "Téléchargez **$asset** ci-dessous."
      fi
      echo
      echo "Certificat de signature SHA-256 : \`$current\`"
    } > "$notes"
    # 'create' fails on an existing release. Never overwrite the installed version's APK.
    gh release create "$tag" "$out" --repo "$GITHUB_REPOSITORY" --target "$GITHUB_SHA" \
      --title "Repères Blainville $tag" --notes-file "$notes" --latest
    # Check the same stable feed and APK digest used by the Android updater.
    digest="sha256:$(sha256sum "$out" | cut -d' ' -f1)"
    for delay in 0 3 8 15 30; do
      sleep "$delay"
      if gh api "repos/$GITHUB_REPOSITORY/releases/latest" > "$RUNNER_TEMP/latest.json" &&
          jq -e --arg tag "$tag" --arg asset "$asset" --arg digest "$digest" \
            '.tag_name == $tag and (.draft == false) and (.prerelease == false) and
             any(.assets[]; .name == $asset and .state == "uploaded" and .digest == $digest)' \
            "$RUNNER_TEMP/latest.json" > /dev/null; then
        echo "Version stable vérifiée : $tag · $asset · $digest"
        exit 0
      fi
    done
    die "Version créée, mais le flux des mises à jour ne confirme pas encore l’APK signé."
    ;;
  *) die "Utilisation : release.sh check|sign|publish" ;;
esac
