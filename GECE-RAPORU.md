# TruvaPaper çalışma raporu

## Kararlar
- Taban Leaf 26.3 (`dde98e9`). Paper kıyası yapıldı, tekrar edilmeyecek: Leaf tabanı mob testinde ~%21 hızlı.
- Genel amaçlı jar: box, skyblock, lobi, minigame. Moda özel davranış yalnızca ayarla.
- Bukkit API'si ve ana thread korunur; paralel işler yalnızca okur, sonucu ana thread uygular.
- Paralel işler tek havuzda, thread sınırı ayarlanabilir. CPU/tick da ölçülür.
- Canlı sunuculara bağlanılmaz, push yapılmaz.

## Ölçüm
- `S=<senaryo> [JFR=1] bench/bench.sh <etiket> <jar> [JVM ayarları]`: tek koşu (mob, terrain, farm, skyblock, box, worlds, decor)
- `bench/verify.sh <jar> [senaryolar]`: bütün doğrulama modları; fark veya sıfır kontrol başarısızlıktır
- `bench/ab.sh "senaryolar" A.jar B.jar`: art arda çiftler. `bench/prof.py rec.jfr`: profil özeti. `bench/build.sh <ad>`: derleme
- Koşular sırayla yapılır, aynı anda değil. Önce ölç, sonra commit et.

Makinenin hızı koşular arasında %25'e kadar oynadı: her zaman açık/kapalı çiftlerini art arda karşılaştır.

## Yamalar
| Yama | Durum | Sonuç |
|---|---|---|
| Duran mob çarpışma kısa yolu | commit 6a422aa | Düz zeminde tick ~%5, CPU %2-5, çöp ~%25-50 az. Arazide 1.644.260 kontrol, 0 fark; orada mob tick'lerinin ~%20'sinde devreye girdi |

| Yalnızca havaya dokunan entity'de blok aramasını atla (`insideAir`), boş etki listesini gezme (`skipEmptyEffects`), itişmede kendini bir kez kontrol et (`pushSelfOnce`), kutuyu kopyalama (`reuseBox`) | commit 3b36884 | Hepsi birlikte: box %16-20, farm %7-10, mob %5-6, çok dünya %3-7 daha kısa tick. Altı senaryoda 0 fark |
| Duran zırh askısı uykusu (`restingArmorStand`) | commit 7951cd1 | 1513 askı + 1000 çerçevede tick %46 ve %55, CPU %41 ve %46 az. 1.753.952 kontrol, 0 fark; 14 askı sürekli rahatsız ediliyor (zemin, su, piston, yerçekimi, ateş, vagon...) |
| Yerde duran eşyada boş aramaları atla (`restingItem`) | bu commit | box'ta tick %11 ve %15, CPU %6 ve %15 az; skyblock'ta ~%2. box'ta 3.289.282 kontrol, 0 fark; 14 eşyanın çevresi sürekli değişiyor (su, lav, çit, tekne...) |

Hepsi `-Dtruvapaper.<ad>=false` ile kapanır.

Geri alınanlar (ölçülebilir kazanç yok):
- Bölüm başına sıkıştırılmış kutu listesi: farm +%0,1 / -%2,5, mob -%1,2 / -%2,0, box +%1,9 / -%0,4
- `insideAir`'i çimen gibi etkisiz bloklara genişletme: arazide -%2,4 / +%1,6. Yanlışlıkla ölçümden önce 3b36884'e girdi, sonraki commit'te çıkarıldı

Zırh askısı uykusunun sınırları: gövdesi blok içinde olan (halı, yarım blok, çim) ve blok kenarına basıp merkezi boşta kalan askılar uyumaz.
Test oyuncusuz: eşya çerçevesi ve askıların oyuncuya paket maliyeti henüz ölçülmedi, bot senaryosu gerekiyor.

## Sırada
1. Bot oyuncular (paket/tracker yükü): `BOTS=n bench/bench.sh`
2. Hopper, olay dinleyen eklentiyle hopper testi
3. Ortak iş havuzu + ayar dosyası, sonra paralel mob AI
4. Bağımsız dünya TPS prototipi

## Hedef mimari: çeviri katmanı (kullanıcının kararı)
Ana thread oyunu işleten yer olmaktan çıkar, Bukkit eklentileri ile dünya thread'leri arasında çeviri katmanı olur.
- Her dünyanın sahibi kendi thread'idir ve kendi TPS'inde döner.
- Okuma (`getBlock`, `getHealth`...): eklenti cevabı hemen bekler. Güvenliyse doğrudan/kopyadan okunur, değilse dünya güvenli noktada kısa süre durdurulur.
- Sonuç döndürmeyen yazma (ses, parçacık, mesaj...): kuyruğa alınıp dünyaya toplu iletilebilir. Aynı eklenti yazdığını hemen okursa yeni değeri görmeli.
- Sonuç döndüren/sırası önemli yazma (envanter, para, `setType`): kuyruklanmaz, dünya sahipliği alınarak hemen yapılır.
- Event'ler: iptal edilebildiği için dünya thread'i cevabı bekler. Eklenti kodu tek kilitle sıraya girer; dinleyicisi olmayan event katmana hiç uğramaz.
- Kilitlenme riski: dünya eklenti kilidini, eklenti dünyayı beklerse ikisi de donar. Prototipin ilk testi bu olmalı.
- NMS kullanan eklentiler katmanı atlar; onlar için dünya bazında kapatma ayarı şart.

Prototip sırası: 2 dünya + test eklentisi -> kilitlenme testi -> bağımsız TPS ölçümü -> envanter/dupe testi.
