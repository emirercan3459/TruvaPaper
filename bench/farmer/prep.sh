#!/usr/bin/env bash
# bench.sh PREP=bench/farmer/prep.sh ile cagirir: gercek Farmer, PistonHarvest ve ada eklentisini (ISLANDS=superior: SuperiorSkyblock2, yoksa BentoBox + BSkyBlock) test klasorune kurar, istatistik gondermeyi kapatir.
set -e; R=$(cd "$(dirname "$0")/../.." && pwd); D=$1; F=${FARMER:-$R/../truva-farmer}; J=/usr/lib/jvm/java-25-openjdk/bin
case $D in "$R"/run/bench-*) ;; *) echo "beklenmeyen klasor: $D"; exit 1;; esac
rm -rf "$D"/plugins/{BentoBox,SuperiorSkyblock2,Farmer,bStats,FarmerTest.jar} "$D"/{bskyblock_world,SuperiorWorld}*
mkdir -p "$D"/plugins/{BentoBox/addons,Farmer/modules,bStats}
printf 'enabled: false\nserverUuid: 00000000-0000-0000-0000-000000000000\nlogFailedRequests: false\n' > "$D/plugins/bStats/config.yml"
cp "$R"/run/eklenti-ada/{PlaceholderAPI,Vault}.jar "$F"/Farmer-v6-6-b110/target/Farmer-v6-b113-26.3.jar "$D/plugins/"
if [ "${ISLANDS:-}" = superior ]; then cp "$R"/run/eklenti-ada/SuperiorSkyblock2.jar "$D/plugins/"; else cp "$R"/run/eklenti-ada/BentoBox-*.jar "$D/plugins/"; cp "$R"/run/eklenti-ada/BSkyBlock-*.jar "$D/plugins/BentoBox/addons/"; fi
cp "$F"/Farmer-PistonHarvest/target/Farmer-PistonHarvest-1.0.0.jar "$D/plugins/Farmer/modules/"
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
# Test iki ada eklentisine karsi da derlenir
CP=$(ls "$R"/truvapaper-api/build/libs/truvapaper-api-*.jar | grep -v sources | head -1):$(find -L "$R/run/shared/libraries" -name '*.jar' | tr '\n' ':'):$(ls "$D"/plugins/*.jar "$R"/run/eklenti-ada/*.jar | tr '\n' ':')
"$J/javac" -nowarn -proc:none -cp "$CP" -d "$T" "$R/bench/farmer/FarmerTest.java" 2>&1 | grep -v '^Note\|warning' || true
"$J/jar" cf "$D/plugins/FarmerTest.jar" -C "$T" bench -C "$R/bench/farmer" plugin.yml
