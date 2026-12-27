#!/usr/bin/env bash
# Kullanim: bench/config.sh <jar>. config/truvapaper.yml testi: ilk acilista olusuyor mu, kapatilan yama kapaniyor mu, hatali satir uyari veriyor mu, -D dosyayi eziyor mu.
cd "$(dirname "$0")/.."; J=$1; F=config/truvapaper.yml
run() { S=worlds WARM=20 TICKS=40 HEAP=1G PORT=$2 bench/bench.sh $1 "$J" "${@:3}" > /dev/null 2>&1; grep -a 'TruvaPaper\] ' run/bench-$1/out.log | sed 's/^\[[0-9: A-Z]*\]: //' > run/bench-$1/cfg.txt; }
rm -rf run/bench-cfg{1,2}/config; mkdir -p run/bench-cfg2/config; printf 'trackerSkip: false\n# benim notum\ninsideAir: belki\nyokBoyle: 1\ncoalesceFrames: "FALSE" # not\nminimalItems.keep: item_model, custom_data/BuyukHarf\n' > run/bench-cfg2/$F
run cfg1 25641 & run cfg2 25642 -Dtruvapaper.despawnSkip=false -Dtruvapaper.trackerSkip.verify=true -Dtruvapaper.insideAir.verify=true & wait
r=0; ok() { if eval "$2"; then echo "tamam  $1"; else echo "HATA   $1"; r=1; fi; }; A=run/bench-cfg1 B=run/bench-cfg2
ok "dosya olustu, varsayilanlar dolu" '[ $(grep -c "^[a-zA-Z.]*: " $A/$F) -ge 17 ]'
ok "varsayilanda degisiklik satiri yok" '! grep -q Varsayilandan $A/cfg.txt'
ok "farklar yazildi, -D dosyayi ezdi" 'grep -q "despawnSkip=false" $B/cfg.txt && grep -q "trackerSkip=false" $B/cfg.txt && grep -q "coalesceFrames=false" $B/cfg.txt'
ok "bilinmeyen ve gecersiz ayar uyarisi" 'grep -q yokBoyle $B/cfg.txt && grep -q "insideAir.*gecersiz" $B/cfg.txt'
ok "kapali yama calismadi, gecersiz olan varsayilanla calisti" 'grep -q "tracker skip verify: checked=0 " $B/cfg.txt && grep -q "inside air verify: checked=[1-9][0-9]* mismatched=0" $B/cfg.txt'
ok "kullanici satirlari duruyor, eksikler eklendi" 'grep -q "benim notum" $B/$F && grep -q "^encodeOnce: true" $B/$F && [ $(grep -c "^trackerSkip" $B/$F) = 1 ]'
ok "liste ayari buyuk harfiyle okundu" 'grep -q "minimalItems.keep=item_model, custom_data/BuyukHarf" $B/cfg.txt'
missing=; for n in $( (grep -rhoE '"truvapaper\.[A-Za-z]+(\.patience)?"' truvapaper-server/src/main/java truvapaper-server/src/minecraft/java/net | sed 's/"truvapaper\.//;s/"//'; grep -oE 'on\("[A-Za-z]+' truvapaper-server/src/main/java/net/truva/truvapaper/util/Flags.java | sed 's/.*"//') | sort -u); do grep -q "^$n: " $A/$F || missing="$missing $n"; done
ok "koddaki butun ayarlar dosyada var:$missing" '[ -z "$missing" ]'
[ $r = 0 ] || head -20 $B/cfg.txt; exit $r
