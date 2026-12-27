# TruvaPaper çalışma raporu

## Kararlar
- Taban Leaf 26.3 (`dde98e9`). Paper kıyası yapıldı, tekrar edilmeyecek: Leaf tabanı mob testinde ~%21 hızlı.
- Genel amaçlı jar: box, skyblock, lobi, minigame. Moda özel davranış yalnızca ayarla.
- Bukkit API'si ve ana thread korunur; paralel işler yalnızca okur, sonucu ana thread uygular.
- Paralel işler tek havuzda, thread sınırı ayarlanabilir. CPU/tick da ölçülür.
- Canlı sunuculara bağlanılmaz, push yapılmaz.

## Ölçüm
`bench/mob-bench.sh <etiket> <jar> [JVM ayarları]` (TERRAIN=1 doğruluk, JFR=1 profil). Koşular sırayla yapılır, aynı anda değil.
Makinenin hızı koşular arasında %25'e kadar oynadı: her zaman açık/kapalı çiftlerini art arda karşılaştır.

## Yamalar
| Yama | Durum | Sonuç |
|---|---|---|
| Duran mob çarpışma kısa yolu | commit 6a422aa | Düz zeminde tick ~%5, CPU %2-5, çöp ~%25-50 az. Arazide 1.644.260 kontrol, 0 fark; orada mob tick'lerinin ~%20'sinde devreye girdi |

## Sırada
1. Mod senaryoları: box, skyblock, lobi (çok dünya), bot oyuncular
2. Bölüm başına sıkıştırılmış kutu listesi (`ChunkEntitySlices.EntityCollectionBySection.forEachEntity`), doğrulama moduyla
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
