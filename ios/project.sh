# Makes ios/Mivo.xcodeproj on the build Mac. XcodeGen comes ready made from its own releases: Homebrew compiles it for a quarter of an hour.
set -e
cd "$(dirname "$0")"
T=$(mktemp -d)
curl -fsSL -o "$T/x.zip" "$XCODEGEN"
echo "$XCODEGEN_SHA  $T/x.zip" | shasum -a 256 -c -
unzip -q "$T/x.zip" -d "$T"
"$T/xcodegen/bin/xcodegen" generate
