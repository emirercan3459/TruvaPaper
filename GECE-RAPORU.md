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
- `BOTS=50`: gerçek bağlantılı oyuncular (`bench/Bots.java`). `PLUGIN=1`: test eklentisi (`bench/plugin`)
- Koşular sırayla yapılır, aynı anda değil. Önce ölç, sonra commit et.

Makinenin hızı koşular arasında %25'e kadar oynadı: her zaman açık/kapalı çiftlerini art arda karşılaştır.

## Yamalar
| Yama | Durum | Sonuç |
|---|---|---|
| Duran mob çarpışma kısa yolu | commit e40d4f0 | Düz zeminde tick ~%5, CPU %2-5, çöp %38 az (düzeltilmiş araçla, tek tur). Arazide 1.644.260 kontrol, 0 fark; orada mob tick'lerinin ~%20'sinde devreye girdi |

| Yalnızca havaya dokunan entity'de blok aramasını atla (`insideAir`), boş etki listesini gezme (`skipEmptyEffects`), itişmede kendini bir kez kontrol et (`pushSelfOnce`), kutuyu kopyalama (`reuseBox`) | commit ad4b9ac | Hepsi birlikte: box %16-20, farm %7-10, mob %5-6, çok dünya %3-7 daha kısa tick. Altı senaryoda 0 fark |
| Duran zırh askısı uykusu (`restingArmorStand`) | commit 8c49272 | 1513 askı + 1000 çerçevede tick %46 ve %55, CPU %41 ve %46 az. 1.753.952 kontrol, 0 fark; 14 askı sürekli rahatsız ediliyor (zemin, su, piston, yerçekimi, ateş, vagon...) |
| Yerde duran eşyada boş aramaları atla (`restingItem`) | commit dc749ac | box'ta tick %11 ve %15, CPU %6 ve %15 az; skyblock'ta ~%2. box'ta 3.289.282 kontrol, 0 fark; 14 eşyanın çevresi sürekli değişiyor (su, lav, çit, tekne...) |
| Görüş sınırına uzaklığı hatırla, sonuç değişemeyecekse oyuncu-entity kontrolünü atla (`trackerSkip`) | commit 4666d2d | 50 botla tick: decor %39 ve %40, box %24 ve %26, mob %13 ve %16 az. Görünürlük eklentiyle sürekli bozulurken ~8,8 milyon kontrol, 0 fark. Leaf'in async tracker'ı açıksa kullanılmaz |
| Entity uyandırmada her entity'yi bir kez gez (`fastActivation`) | commit e22d073 | 50 botla tick: decor %39 ve %41, mob %14 ve %14 az. ~18 milyon karşılaştırma, 0 fark (6,7 milyonu gerçekçi mesafelerle). Leaf'in `optimize-entity-activation` seçeneğiyle aynı hızda, ama sonuç orijinalle aynı; o seçenek açıksa Leaf'inki çalışır |
| Flush bekleyen paketleri oyuncu başına tek tamponda topla (`coalesceFrames`) | commit 37597e0 | 50 botla toplam CPU: mob %36 ve %36, box %26 ve %13 az; çöp mobda %63, boxta %38 az (düzeltilmiş araçla, tek tur); tick %2-8 az. 54 milyon paket, bayt ve sıra farkı 0. Sıkıştırma açıkken de doğrulandı, şifreleme denenmedi |
| PacketEvents kuruluyken de paketleri topla (`coalesceFrames` içinde) | `bench/packets.sh` | Eklenti her pakete ayrı "yazıldı" bildirimi eklediği için toplama devre dışı kalıyordu, artık bildirimler toplu yazmaya bağlanıyor. PacketEvents ile CPU: mob -%19,9 ve -%23,4, box -%14,9 ve -%15,8; tick -%3,0 ile -%5,3. Eklentisiz box değişmedi (tick +%0,9 ve +%0,5). Eklentinin gördüğü ve botlara ulaşan paket sayısı aynı |
| Birçok oyuncuya giden paketi bir kez kodla (`encodeOnce`) | `EncodeOnce.java`, `ReusablePacket.java` | Hareket, hız, konum eşitleme, kafa yönü, silme, blok ve animasyon paketleri. İlk kodlamanın baytları diğer oyunculara kopyalanır; araya giren eklenti yoksa ara adımlar da atlanır. 50 botla toplam CPU: mob **-%54,4 ve -%54,0**, box -%19,9 ve -%34,3; sıkıştırma açıkken mob -%61,4, box -%26,3 (tek tur). Tick değişmez (-%3,5 ile +%2,3), kazanç ağ thread'lerinde. 47 milyon paket yeniden kodlanıp karşılaştırıldı, fark 0. PacketEvents ile uyumlu ama kazancı az (ilk sürüm, tek tur: CPU -%2,4). Üç paket sınıfı artık `record` değil: onları record olarak okuyan bir eklenti bozulabilir |
| Eklentinin istediği sandık/hopper kopyasını NBT'ye yazıp okumadan doğrudan al (`directSnapshot`) | `Flags.java`, `RandomizableContainerBlockEntity.truvapaper$copy` | `InventoryMoveItemEvent` içinde `getHolder()` çağıran eklentiyle skyblock tick **-%30,9 ve -%26,9**, CPU -%23. Eklentisiz sunucuda etkisi yok. 246 bin kopya NBT ile birebir aynı; bağımsızlık testinde (`-Dbench.snapshot=true`) 22.680 kontrol, 0 hata. Kilitli, ganimet tablolu veya özel bileşenli bloklar eski yoldan gider. Çöp %50 az (tek tur) |
| Bir varlığın o tick'teki paketlerini her izleyiciye tek grup olarak ver (`groupPackets`) | `PacketGroup.java`, `TrackerBatch.java` | 50 botla tick: farm **-%10,5 ve -%7,5**, mob -%5,5 ve -%8,4, box -%13,1 ve -%20,1; CPU farm -%25,7 ve -%21,4, mob -%12 ve -%10, box +%0,2 ve -%7,2. Box'ın kapalı koşuları önceki ölçümlerden yavaştı (11 ms, önce 8,4 ms), oradaki kazanç abartılı olabilir. 52 milyon paketin sırası aynı. PacketEvents kuruluyken kazanç yok (farm, tek tur: tick +%2,6, CPU -%3,6) |
| Aynı oyuncuların gördüğü ardışık varlıkları tek grupta birleştir (`sameViewers`) | `TrackerBatch.java`, `PacketGroup.java` | 50 botla farm: tick **-%5,2 ve -%4,4**, CPU **-%10,6 ve -%11,2**, çöp %18 az. Mob: tick -%0,8 ve -%0,9, CPU -%2 civarı. Box: tick -%3,5 ile +%1,4 arası, CPU beş turda -%11,4 ile +%7,5 arası, yani belirgin etki yok. Yedi senaryoda 203 milyon paketin sırası aynı, PacketEvents ve ViaVersion testleri temiz. Sonradan iki düzeltme: sıralama yalnızca paket gönderen varlıkta yapılıyor; menzilden çıkan oyuncudan sonra liste yenileniyor (Leaf her pakette baştan kopyalıyordu), farm tick ayrıca -%3,4 ve -%3,6. Lobide dört turda tick -%9,8 ile +%12,7 (ortalama +%2), CPU ortalama -%1: aynı jar da ±%6,5 oynadığı için belirgin yük görünmüyor |
| Oyuncu hareket edince varlığı yalnızca o oyuncu için kontrol et (`trackerMovers`) | `ChunkMap.java`, `TrackerSkip.java` | Skyblock tick -%4,0 ve -%3,0. Lobi dört tur: CPU -%10,7 ile +%1,7 (ortalama -%6), tick -%12,9 ile +%11,4 (ortalama -%3). Box tick -%0,2 ve -%3,1, mob'da etki yok. Altı senaryoda 490 bin kontrolde fark yok |
| Çim yayılırken konum nesnesi üretme (`fastGrass`), tarla suyu önce son bulduğu yerde arasın (`waterHint`) | `SpreadingSnowyBlock.java`, `FarmlandBlock.java` | İkisi birlikte: skyblock tick -%6,2 ve -%11,4, CPU -%6,7 ve -%3,2. Piston farmı CPU -%3 ile -%17 (dört turda da az), çöp yaklaşık -%18, tick -%45,8 ile +%8,5; aynı ayar bu testte +%17,5'e kadar oynadığı için tick kesin değil. 11 milyon çim ve 211 bin su kontrolünde fark yok, hasat miktarı aynı aralıkta. Tek tek: `waterHint` CPU -%9,5 ve -%6,7, `fastGrass` CPU'da etkisiz. 16:10-16:28 arasındaki ölçümler geçersiz (monitör hatası masaüstünü bir çekirdek dolduruyordu) |
| Başka oyunculara eşyanın yalnızca görünen kısmını yolla, görünen kısım değişmediyse yollama (`minimalItems`, varsayılan KAPALI, `minimalItems.keep` listesi) | `MinimalItems.java`, `bench/plugin/ItemTest.java` | 50 bot yan yana, kazmanın canı ve sayacı 2 tick'te bir değişiyor (12 satır açıklama, 8 eklenti verisi; tek tur): eşya paketi 1753 MB -> 0,6 MB, toplam veri -%68, CPU 69,6 -> 28,7 ms/tick, tick -%17. 63.883 kontrol, 0 fark. Yere düşen eşyayı kapsamaz, ItemsAdder ile denenmedi |
| Çevrede tek biyom varsa biyom hücresi arama (`flatBiome`) | `BiomeManager.java` | Kullanıcının piston farmı, 10 Superior adası, doğal mob doğması açık: biyom araması ana thread'in %14,4'ünden %6,4'üne indi. 2,3 milyon kontrol, 0 fark. Tick süresindeki fark gürültüde kayboldu |
| Ekin ve kavun önce zar atsın (`rollFirst`), tarla suyu kat başına hatırlansın (`waterHint`) | `CropBlock.java`, `StemBlock.java`, `FarmlandBlock.java` | Aynı farm: büyüme hızı hesabı %1,7 -> %0,6. 565 bin kontrol, 0 fark. Küçük kazanç |
| Mob doğurmada chunk başına nesne üretme (`reuseSpawnCallbacks`) | `NaturalSpawner.java`, `ChunkMap.java` | Aynı farm: çöp 3,2-3,4 GB -> 1,7-2,1 GB (4000 tick). Tick süresinde ölçülebilir fark yok |
| DENEYSEL adil bölgeler (`fairRegions`, varsayılan KAPALI) | `FairRegions.java`, `bench/islands.sh` | BSkyBlock 10 ada, birinde 4000 mob: ağır ada 0,7, diğerleri 20 TPS (kapalı: hepsi 3,6). **SuperiorSkyblock2 10 ada, birinde 4000 mob: ağır ada 1,4, diğer dokuz 20 TPS (kapalı: hepsi 3,6)**; hasat, satış ve para tuttu. Sunucu yetişirken bedeli ölçülemedi (skyblock ve mob, ikişer tur). Superior'da daha önce görülen 0 TPS'lik adalar testtendi: sahibi başka dünyaya ışınlanınca chunk kapanıyor. Ada arası chunk'lar yüklüyse bölgeler birleşir; açılışta birkaç saniye gereksiz yavaşlatma görüldü |
| Varlık özelliklerini yalnızca oyuncuların bildiğinden farklıysa gönder (`sameAttributes`) | `AttributeInstance.java`, `AttributeMap.java`, `AttributeLedger.java` | Eşyanın canı/sayacı değişince özellikler çıkarılıp aynısı takılıyor ve herkese gidiyordu. Gerçekçi maden (`S=mine`, `bench/plugin/MineTest.java`: 50 bot, 22x12x22, Box ayarları: Paper eşya küçültme ve async tracker açık): özellik paketi 65 MB -> listede yok. `triggerIndex` ile birlikte iki tur: toplam veri -%31 ve -%30, tick -%49 ve -%28, CPU -%31 ve -%5. 2,9 milyon kontrol (sync tracker), 0 fark. Async tracker'da aynı süzgeç çalışır ama izleyici defteriyle doğrulanmadı |
| Envanter değişince yalnızca o eşyayla ilgili ilerlemelere bak (`triggerIndex`) | `PlayerAdvancements.java`, `InventoryChangeTrigger.java` | Aynı test, profilde ana thread'in %13,7'siydi. 29 milyon kontrol, 0 fark |
| Not: `minimalItems` Box ayarlarıyla | | Paper'ın eşya küçültmesi açıkken kazancı küçük: toplam veri -%5 ile -%9 |
| **Hata düzeltmesi:** `restingArmorStand` askının özellik değişikliklerini kaybettirebiliyordu | `AttributeMap.java`, `RestingArmorStand.java`, `bench/plugin/TruvaBench.java` | "Meşgul mü" kontrolü bekleyen özellikleri okurken siliyordu: boyutu değişen askıların 364/915'i eski boyutta kaldı, düzeltince 0/901. Ayrıca sudayken duruyor sayılan askı, su çekilince en çok 20 tick yanlış düşüş hızında kalabiliyordu. İkisini de botlu doğrulamaya eklenen rastgele özellik değişikliği yakaladı. Sekiz senaryo, 20 bot, 0 fark |
| Not: Box'ta maden yenilenmesi ve konum paketleri | `bench/mine/prep.sh` (gerçek CataMines + FAWE, Box ayarları) | Yama gerekmedi. Yenilemeden sonraki 40 tick'in en uzunu 50,6 ms, diğer ticklerde 47,7 ms: donma yok. Aynı madende 50 oyuncu: 2,2 ms/tick; oyuncu başına ~780 bayt/tick, konum paketleri bunun ~106 baytı |
| Boşlukta mob doğurmayı deneme (`emptySpawnSpace`), önce zemine sonra biyoma bak (`groundBeforeBiome`) | `EmptySpawnSpace.java`, `NaturalSpawner.java`, `bench/plugin/SpawnTest.java` (`S=spawn`) | Piston farmı, 10 Superior adası, üçer tur: tick ort. 4,87 → 4,41 ms (**%9 az**, bütün açık koşular kapalıların en iyisinden hızlı). Arazi üstünde ada: 1,50 → 1,23 ms (%17 az; iki sunucu yan yana koştu, kaba). Elenen 163.842 deneme yine de çalıştırıldı, hiçbiri mob doğurmadı. Doğan mob sayısı aynı: arazide 26.353 / 26.398, adada 937 / 918. Eklenti `PreCreatureSpawnEvent` dinliyorsa boşluk elemesi kendini kapatır |
| Yerde duran XP küreleri (`restingOrb`) | `ExperienceOrb.java`, `RestingArmorStand.java`, `bench/scenario.py` (`decor`'da 12 rahatsız edilen küre) | Toplanmayan ~2700 küre, 20 bot, ikişer tur: tick 6,16 → 3,48 ms (**%44 az**), CPU %27, çöp %40 az. Küre sayısı aynı aralıkta (birleşmeler sürüyor). 3,84 milyon kontrol, 0 fark; zemini kırılan, su/lav gelen, pistonla itilen, ışınlanan küreler dahil |
| Boş chunk bölümleri aynı nesneleri paylaşsın (`compactSections`) | `Strategy.java`, `PalettedContainer.java`, `LevelChunkSection.java`, `bench/heap.sh` | 50 Superior adası, 2,1 milyon chunk bölümü, neredeyse hepsi hava. Canlı bellek 2361 → 1518 MB (**%36 az**), nesne 67,0 → 33,5 milyon (birer koşu). GC duraklamaları için bir sonuç çıkarılamaz: önce buraya yazılan 829 ms'lik duraklama, ölçüm için alınan nesne dökümünden geliyordu. Tick süresi aynı. Dokuz senaryo, FAWE ile maden ve Paper anti-xray (mod 2) ile arazi: ~5,2 milyon kontrol, 0 fark |
| Kısa oyuncu listelerinde hash tablosu kurma (`smallLists`); chunk'lar dünyanın hazır blok/biyom tanımlarını kullansın (`compactSections`) | `ReferenceList.java`, `LevelChunk.java` | 50 adada 217 bin liste. `smallLists` ile canlı bellek 1510 → 1482 MB (%2, küçük). Tanım paylaşımı bellekte ölçülebilir fark yapmadı, yalnızca chunk yüklerken boşa üretilen nesneleri kaldırıyor. Liste 3,2 milyon rastgele işlemde beklenen sonucu verdi |
| Mob doğurmada en yakın oyuncuyu yalnızca çevredekiler arasında ara (`spawnPlayers`); `emptySpawnSpace` bir blok yüzünden bütün dünyanın bilgisini atmasın; elenen denemeler nesne üretmesin | `SpawnPlayers.java`, `EmptySpawnSpace.java`, `NaturalSpawner.java` | 50 Superior adası, piston farmı, ikişer tur: tick 23,98 → 20,42 ms (**%15 az**), CPU 28,1 → 23,6 ms/tick (%16 az). Mob doğurmanın payı %40'tan %31'e indi. En yakın oyuncu: ~22,9 milyon karşılaştırma, 0 fark. Dokuz senaryo temiz |
| Mob doğabilecek chunk'ları daha ucuza bul (`spawnChunks`); chunk rastgele tick alan bölümlerini hatırlasın (`tickingSections`); 50 ada aynı su kaydını birbirinin üstüne yazmasın (`waterHint` düzeltmesi) | `SpawnChunks.java`, `ChunkMap.java`, `LevelChunk.java`, `ServerLevel.java`, `FarmlandBlock.java` | 50 Superior adası, piston farmı, ikişer tur, üçü birlikte: tick 18,99 → 15,91 ms (**%16 az**), CPU 24,5 → 18,6 ms/tick (%24 az). Çöp azalmadı (örneklenen 2,9 → 3,8 GB; nedeni bu yamanın her tick oluşturduğu listelerdi, sonraki satırda düzeltildi). `isNearWater` payı değişmedi (%7), yani su düzeltmesinin ayrı kazancı gösterilemedi. Doğrulama 0 fark, dokuz senaryo temiz. Bölümlere doğrudan yazan eklentinin koyduğu bitkiler en çok 20 tick geç fark edilir |
| `spawnChunks` listelerini her tick yeniden kullan; `waterHint` 4×4 alan yerine her tarla bloğu için 1 bayt tutsun (dünya başına 1 MB) | `SpawnChunks.java`, `FarmlandBlock.java`, `ServerLevel.java` | 50 Superior adası, 3000 tick ısınma, ikişer tur: çöp 2,94 → 1,93 GB (**%34 az**, örnekleme), tick 16,01 → 15,56 ms (%3 az, küçük ama iki turda da var), `isNearWater` payı %7,3 → %5,2. Eski su kaydı aramaların ~%45'inde ıskalıyordu. Doğrulama 0 fark, dokuz senaryo temiz. **Geri alınan:** çevresi tamamen boş chunk'ta mob denememek (chunk'ların %24'ünde çalıştı, tick'te kazancı görünmedi) |
| **Hata düzeltmesi:** `restingArmorStand`, ışınlanıp aynı yere dönen askıda altındaki bloğu eski yerinden hatırlayabiliyordu (en çok 20 tick) | `RestingArmorStand.java`, `TruvaBench.java` | Tam doğrulamada 663.837 kontrolde 1 kez çıktı. Yeni git-gel testinde eski jar 65 hata, yeni jar 4 koşuda (7,7 milyon kontrol) 0. Konum, hız ve kutu hiç yanlış olmadı. Hız aynı: 3,76 / 3,67 ms, yama kapalı 5,98 ms |
| **Geri alınan:** biyomda doğabilecek mobları bir kez hesaplamak (`biomeMobs`) | – | 3 milyon kontrolde 0 fark, ama 50 adada 15,98 / 15,73 ms: turlar iç içe, kazanç gösterilemedi |
| Değişmeyen konum ve hız için yeni nesne üretme (`reusePositions`) | `Entity.java` | Kalabalık mob, üçer tur: çöp 4,32 → 3,76 GB (**%13 az**, bütün turlarda ayrı), tick'te gösterilebilir fark yok. Dokuz senaryo temiz |
| **Geri alınan:** yanma/görünmezlik işaretlerinin kopyasını entity'de tutmak (`flagsCopy`) | – | 101 milyon kontrolde 0 fark, ama box 6,87 → 6,81 ms: kazanç yok |
| **Geri alınan:** entity kutularının kaba kopyasını bellekte yan yana tutup uzaktakileri açmadan elemek (`entityBoxes`) | – | 271 milyon elemede 0 yanlış. Üçer tur: çiftlik 14,95 → 14,92 ms, kalabalık mob 14,86 → 14,67 ms: kazanç gösterilemedi. Sıkışık çiftlikte adayların çoğu gerçekten yakında |
| **Geri alınan:** bloğun köylüyle ilgisini bloğun kendisine yazmak (`poiField`) | – | 3,8 milyon kontrolde 0 fark, ama üçer tur: 5,80 / 6,03 / 5,83 → 6,65 / 5,99 / 5,44 ms: kazanç gösterilemedi |
| Ağ thread'ini her pakette uyandırma (`lazyPackets`) | commit 37597e0 | Küçük kazanç: tick box %3 ve %5, mob %1 ve %2 az; CPU aynı. Doğrulama modu yok. ViaVersion, ViaBackwards, ProtocolLib ve PacketEvents ile 20 botla denendi: eklentinin saydığı paketler botlara ulaşanla aynı, hata yok, sorun çıkarsa önce bu ikisini kapat |
| Konum çubuğunda kimin kimi bildiğini hash tablosu yerine düz dizide tut (`waypointSlots`, `waypointBatch` açık olmalı); izleyicileri sıralarken her numarayı bir kez oku (`sameViewers` ile kapanır) | `WaypointSlots.java`, `ServerWaypointManager.java`, `TrackerBatch.java` | İkisi birlikte, 200 bot, 20 TPS, üçer tur: box 21,2 → 19,4 ms (%9 az), lobi 13,9 → 12,6 ms (%10 az). Altı çiftin altısında yeni jar hızlı, ama turların aralıkları biraz örtüşüyor. CPU farkı gösterilemedi. 3,05 milyon kontrol, 0 fark |
| Oyuncuyu kimin gördüğünü yalnızca değişebilecekse kontrol et; biri chunk değiştirince bütün dünyayı yeniden kontrol etme (`trackerPlayers`, `trackerSkip` açık olmalı) | `TrackerSkip.java`, `ChunkMap.java`, `RegionizedPlayerChunkLoader.java` | Tek yerde 200 bot, 20 TPS, üçer tur: tick 15,3 → 12,8 ms (**%16 az**, turlar ayrı), CPU 0,60 → 0,55 çekirdek (%7 az). 50 bot, ikişer tur: tick 5,9 → 5,5 ms (küçük), CPU aynı. Eski yamamızda iki kusur vardı: bir oyuncu chunk sınırını geçince bütün varlıklar baştan kontrol ediliyordu; tek oyuncu görüşe girince sonraki tick herkes taranıyordu. İkincisi ayrı kapanmaz, `trackerMovers` ile kapanır. Teste seyirci modu ve kamera geçişleri eklendi. 6,1 milyon kontrol, 0 fark |
| Oyuncu konum çubuğunu her adımda değil, tick başına bir kez güncelle (`waypointBatch`, `waypointLookup` açık olmalı) | `ServerWaypointManager.java`, `WaypointTransmitter.java` | Tek yerde 200 bot, 20 TPS'te gerçek zamanlı, üçer tur: tick 41,2 → 15,6 ms (**%62 az**), CPU 1,74 → 0,61 çekirdek (%65 az), çubuk paketleri 529 → 121 MB. 50 bot, ikişer tur: tick 7,3 → 6,1 ms (%16 az), CPU 0,33 → 0,25 çekirdek. Sunucu bir hareketi işlerken oyuncuyu birkaç kez ileri geri koyuyor, eski kod her birinde herkese bakıyordu. Doğrulama 1,43 milyon kontrolde 0 fark; ilk sürümde görünen chunk'a geçen oyuncunun kaydı eski türde kalıyordu, düzeltildi. `locator_bar` kuralı kapalı sunucuda etkisi yok |
| Oyuncu konum çubuğunda bağlantı listesini kopyalama (`waypointLookup`) | commit 51015be | 50 botla mob tick %3,5 ve %4,2, CPU %2 ve %4 az. **Box'ta kazanç yok** (tick +%0,5 ve +%1,4, CPU +%4 ve +%5,5; nedeni bilinmiyor, tekrar bakılacak). 12,9 milyon karşılaştırma, 0 fark |
| Tracker paketlerini oyuncu başına 128'lik gruplarla ilet (`trackerBatch`) | commit d42cce4 | 50 botla tick: mob %17 ve %17, box %10 ve %14 az; CPU mob %18 ve %25 az. 40 milyon paketin sırası aynı. Eklenti olaylarından önce biriken paketler yollanır; gerçek eklentilerle denenmedi |
| Son bulunan oyuncu hâlâ yakınsa mob silinme kontrolünde bütün oyuncuları arama (`despawnSkip`) | commit c323213 | 50 botla mob tick %2,9 ve %4,2, CPU %7 ve %4 az. 1,16 milyon kontrol, 0 fark |

Hepsi `config/truvapaper.yml` dosyasından veya `-Dtruvapaper.<ad>=false` ile kapanır (ikisi çelişirse `-D` geçerli). Dosya ilk açılışta oluşur, değişiklik için yeniden başlatmak gerekir. Test: `bench/config.sh`.

Geri alınanlar (ölçülebilir kazanç yok):
- Bölüm başına sıkıştırılmış kutu listesi: farm +%0,1 / -%2,5, mob -%1,2 / -%2,0, box +%1,9 / -%0,4
- `insideAir`'i çimen gibi etkisiz bloklara genişletme: arazide -%2,4 / +%1,6. Yanlışlıkla ölçümden önce 3b36884'e girdi, sonraki commit'te çıkarıldı

Zırh askısı uykusunun sınırları: gövdesi blok içinde olan (halı, yarım blok, çim) ve blok kenarına basıp merkezi boşta kalan askılar uyumaz.
50 botlu ilk decor profili: tick'in %44'ü tracker, %30'u entity uyandırma (activation range). Yani çerçeve ve askı asıl oyuncu varken pahalı.

### Denendi, geri alındı (27 Aralık)
- **Sıkıştırılmış kutu listesi** (`packedBoxes`): 113 milyon elemede yanlış yok, ama mob tick yalnızca %0,6 ve %2,3 az, box ve farm %1-3 fazla.
- **İzleyici listesini her pakette kopyalamama:** mob tick %1-2 fazla.
- **Yanma işaretini boşuna yazmama** (`skipFireFlag`): profilde box'ın %7,5'i görünüyordu ama tick yalnızca %0,1 ve %0,3 az.
- **Yol noktası konumunu yeniden üretmeme** (`pathNoCopy`) ve **canı doğrudan okuma** (`directHealth`): altı senaryoda fark yok, ama mob ve farm'da tick -%2,2 ile +%1,8 arası. JFR çöpün %32'sini yol noktalarında gösteriyordu, gerçek çöp yalnızca ~%0,5 azaldı.
- **Tam blok kutularını tabloda saklama** (`blockBoxes`): yedi senaryoda 17,7 milyon kontrolde fark yok. Çöp farm'da %9-10, mob'da %4-5 az, ama farm tick +%3,5 ve +%1,3. Kısa ömürlü küçük nesneler G1'de ucuz; tek başına çöp azaltmak tick'i kısaltmıyor.
- **Leaf'in paralel tracker'ı** (`async-entity-tracker`): bizim tek thread'li tracker'a göre tick kısalmadı, CPU mob %66, box %99 fazla. Tek geçerli tur var: ilk turda ayar dosyası henüz yoktu ve seçenek açılmamıştı. Kapalı kalıyor.

**Ölçüm aracı düzeltmesi (27 Aralık):** `bench.sh` çöpü yalnızca iki GC duraklaması arasında sayıyordu, az duraklamalı koşularda gerçek çöpü değil genç bellek alanının boyutunu veriyordu. Artık koşunun başındaki ve sonundaki bellek de hesaba katılıyor. Aynı ayarla iki koşu %1'den az farklı. Eski çöp rakamları yeniden ölçüldü. Ayrıca `ab.sh` hep önce A'yı çalıştırıyordu ve ikinci koşu lobide %6,5 yavaş çıkıyor; artık sıra her turda değişiyor. Eski lobi ölçümlerinde bu kadar B aleyhine kayma olabilir.

## Sırada
1. Dünya prototipi: gerçek eklentilerle deneme, saatler süren koşu, kapalıyken hız ölçümü (5. adım)
2. ViaVersion ile eski sürümden giren oyuncu, şifreleme açıkken paket yamaları
3. Fırın gibi diğer blokların kopyası ve `BlockState.update()` hâlâ NBT üzerinden
4. Paralel mob AI: son profilde AI tick'in %15'i, kazanç sınırı bu. Dünya thread'lerinden sonra
5. **Kızıltaşsız piston farmı** (kullanıcı istedi): ölçüm testi `S=piston PLUGIN=1 bench/bench.sh ... -Dbench.piston=true`. **Gerçek eklentilerle deneme yapıldı:** `bench/worlds.sh <jar> "ciftci ada"` gerçek Farmer + PistonHarvest + BentoBox + BSkyBlock + PlaceholderAPI kurar, 10 botun her birine ada açar ve adaya pistonlu kamış tarlası koyar. Bağımsız dünyalar açıkken:
   - Yan dünya yavaşken (5 TPS) adalar 20 TPS, iptal edilen 1123 büyüme = çiftçide 1123 kamış
   - Ada dünyasının kendisi yavaşken (5 TPS) ana thread ve diğer dünyalar 20 TPS, 164 = 164
   - Hepsi dünya thread'inden geldi, ezilen veya düşen ürün yok, 174 çiftçi menüsü açıldı, thread kontrollerinde fark yok
   - Farmer, PlaceholderAPI yoksa `/farmer` komutunda hata veriyor (Farmer'ın kendi hatası, sunucuyla ilgisi yok)
   - Satış ve eşya toplama: Vault ve bilerek kilitsiz bir test cüzdanıyla, aynı çiftçiye hem ana thread hem dünya thread'i eşya bıraktı ve sattı. İki koşuda 182.777 buğday ve 9.994 satış, eşya ve para beklenenle birebir aynı
   - Denenmeyen: menüde gerçek tıklamayla satış, gerçek para eklentisi, saatlerce koşu, sunucudaki gerçek ada eklentisi. Botlar adada "moved wrongly" uyarısı alıyor; bağımsız dünya kapalıyken de çıkıp çıkmadığına bakılmadı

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

### Prototip 1. adım: kilitlenme testi (tamam)
`net.truva.truvapaper.world.WorldGate`, test `bench/gate.sh`. **Sunucuya bağlanması 2. adımda.**
- Eklenti kodu tek kilit altında çalışır. Başka dünyaya yalnızca o kilidin sahibi girebilir.
- Olay için kilidi bekleyen dünya, beklerken kendini ödünç verir. Çalışan dünya beklemez, bekleyen dünya elinde bir şey tutmaz: döngü oluşmaz.
- 8 dünya + ana thread, 20 sn, 109 milyon olay: kilitlenme 0, çift sahip 0, eşya 8000/8000. Ödünç verme kapatılınca (`KONTROL=1`) test kilitlenmeyi yakalıyor.
- Tick'i 150 ms süren dünya 6,7 TPS'te, diğer üçü 20 TPS'te. Yavaş dünyaya dokunan ana thread en çok 74 ms bekledi.
- Açık riskler: olay sırasında dünya, o olayla ilgisi olmayan eklenti kodunca da değişebilir. `Bukkit.isPrimaryThread()`, statik NMS alanları ve NMS kullanan eklentiler ayrıca ele alınmalı.

### Prototip 2. adım: sunucuya bağlandı (varsayılan KAPALI, gerçek sunucuda kullanma)
`WorldThreads`, test `bench/worlds.sh <jar>`. Açmak için `-Dtruvapaper.worldThreads=true` ve leaf-global.yml'de `parallel-world-ticking.enabled: true`.
- Ana thread dünyaları en çok 40 ms bekler (`-Dtruvapaper.worldThreads.patience`). Yetişemeyen dünya kendi tick'ine devam eder, oyuncularının paketleri sırayla bekletilir.
- Eklenti geciken dünyanın bloklarına veya entity listesine dokunursa o dünyanın tick'i bitene ya da bir olayda durana kadar bekler (`TickThread.isTickThreadFor`).
- Olaylar tek eklenti kilidiyle sıraya girer. Leaf'in paralel dünyalarında bu yoktu.
- Test: 15 dünya, birinin tick'i 150 ms uzatıldı, 10 bot (5'i yavaş dünyada), 25 sn, tek koşu:

| | Yavaş dünya | Diğer 14 dünya | Eşya | Aynı anda iki eklenti thread'i |
|---|---|---|---|---|
| Bekleme yok | 6,4 TPS | **17,3 TPS** | 960/960 | 0 |
| Kontrol: hepsi beklenir | 6,5 TPS | 6,5 TPS | 960/960 | 0 |

- 20 yerine 17,3 olmasının beklenen nedeni test eklentisi: her tick rastgele dünyalara, çoğu zaman yavaş dünyaya da dokunuyor (en uzun bekleme 115 ms).
- **Açık riskler:** Eklentinin elinde tuttuğu entity veya envanter nesnesi (`setHealth`, `getInventory`) kapıdan geçmiyor, geciken dünyada yarış oluşabilir. Dünya olayı içinden oyuncuyu başka dünyaya ışınlamak hata verir (Leaf'ten kalan kural). Chunk sistemi kilidi altında çağrılan olaylar denenmedi.

### Prototip 3. adım: entity ve envanter koruması
- `CraftEntity.getHandle()` (168 sınıf), oyuncu/sandık envanterleri ve komut hedefleri artık kapıdan geçiyor. Konum, UUID, ad ve oyuncuya paket/mesaj yollama beklemez.
- `-Dtruvapaper.worldThreads.verify=true`: her entity ve oyuncu envanteri değişikliğinde thread'in dünyanın sahibi olduğunu denetler. İlk koşuda 40 ihlal yakaladı (envanter ve `/tp`), düzeltildi.
- `-Dtruvapaper.worldThreads.report=true`: kapanışta hangi kodun ana thread'i beklettiğini yazar. Eklenti ararken işe yarar.

| 25 sn, tek koşu, yavaş dünyaya tick başına +150 ms | Yavaş dünya | Diğer 14 dünya |
|---|---|---|
| Eklenti yalnızca oyunculara mesaj yolluyor | 5,0 TPS | **20,0 TPS** |
| Eklenti her tick rastgele dünya ve oyunculara dokunuyor | 6,3 TPS | 14,4 TPS (eşya 960/960, 95.051 denetim, 0 ihlal) |
| Kontrol: hepsi beklenir | 6,4 TPS | 6,4 TPS |

- Prototip kapalıyken ölçülebilir bir maliyeti yok. Son jar: tick -%2,0 ile +%0,7 arası, CPU -%3,8 ile +%7,8 arası (4 ölçüm). Aynı jar kendisiyle karşılaştırılınca da CPU -%7,1 ile +%0,7 arasında oynuyor. Yani tek CPU ölçümünde %7 altındaki fark bir şey söylemez.
- Hâlâ açık: eklentinin sakladığı kopyasız `ItemStack` nesneleri, gerçek eklentiler.

### Prototip 4. adım: olay içinden dünya değiştirme
- Eklenti, dünya thread'inden gelen bir olayda oyuncuyu başka dünyaya ışınlayabilir. O thread yeni dünyayı kendi tick'i bitene kadar tutar, çünkü olaydan sonra aynı oyuncuyu işlemeye devam eder.
- Olay içinden `spigot().respawn()` kilitlenirdi (dünya ana thread'i, ana thread dünyayı bekler). Artık doğrudan çalışır.
- Test `bench/worlds.sh <jar> gezgin` (25 sn, tek koşu): 40 ışınlama, 15 doğma, 26 başka dünyada chunk yükleme, 3.748 chunk olayı. Eşya 960/960, her oyuncu tek dünyada, 89.281 denetimde 0 ihlal, kilitlenme yok.

### Prototip 5. adım: yavaş dünya kendini iki varlık arasında ödünç veriyor
Eskiden eklenti geciken dünyaya dokununca o tick'in bitmesini bekliyordu. Artık dünya, her varlık ve blok tick'inden sonra bekleyen var mı diye bakıyor ve varsa kısa süre yerini veriyor. Olay anında ödünç vermekle aynı kural, yani yeni bir davranış türü eklemiyor.

| 25 sn, tek koşu, eklenti her tick rastgele dünya ve oyunculara dokunuyor | Yavaş dünya | Diğer 14 dünya | En uzun eklenti görevi |
|---|---|---|---|
| Ödünç vermeden (`tampon` kontrolü) | 6,1 TPS | 14,8 TPS | 141 ms |
| Ödünç vererek | 5,0 TPS | **20,0 TPS** | 16 ms |

- Özellik kapalıyken önceki sürüme göre: mob tick +%3,4 ve +%1,1, 15 dünya +%1,4 ve -%9,3; CPU -%6,9 ile +%4,4 arası. Aynı jar da bu kadar oynuyor, ama mob'da iki tur da hafif artıda, küçük bir yük olmadığı kanıtlanmadı.
- PacketEvents ve ViaVersion yüklüyken `gezgin` ve `mesaj` testleri hatasız.
- Yapay gecikme artık 1 ms'lik parçalardan oluşuyor (çok sayıda varlık gibi). Tek bir varlık veya eklenti olayı 150 ms sürerse beklemek yine gerekir.
- 65 saniyelik `gezgin` koşusu: 61 ışınlama, 16 doğma, 9.703 chunk olayı, çalışırken 11 dünya açılıp silindi. Eşya 960/960, 143.489 denetimde 0 ihlal, diğer dünyalar 19,9 TPS.
- `bench/gate.sh` 72,6 milyon olayla yine temiz.

### Sonraki aşama: tek dünyada bağımsız chunk bölgeleri (plan, henüz kod yok)
Kullanıcının fikri: Paper/Spigot çağrıları çeviri katmanından geçsin, eklentiler bölgeleri bilmek zorunda kalmasın. Bağımsız dünyalardaki `WorldGate` bölge başına uygulanacak.

1. Eklenti bir bloğa, varlığa veya envantere dokununca katman onun bölgesini bulur, kısa süre ödünç alır, işi yapar ve sonucu hemen döndürür.
2. Olaylar yine tek eklenti kilidiyle sırayla çalışır.
3. Bütün dünyayı isteyen çağrılar (`getEntities()`, `getPlayers()` gibi) bütün bölgeleri kısa süre durdurur.
4. Birbirine yaklaşan bölgeler birleşir, uzaklaşanlar ayrılır.

Bilinen zorluklar: dünyada ortak duran veriler (varlık listesi, zamanlanmış tick'ler, rastgele sayı), sınırdan geçen mob, su, redstone ve hopper, doğrudan NMS kullanan eklentiler.
Başarı ölçütü: birbirinden uzak ada grupları, bir eklenti hepsine dokunurken eşya kaybı ve sahiplik ihlali olmadan ayrı TPS'te kalmalı. Olmazsa bırakılacak. Önce bağımsız dünyalar gerçek eklentilerle denenecek.

## İlk gerçek sunucu (28 Aralık)

- Ana lobide açıldı. İlk jar API sürümünü `26.3.local-SNAPSHOT` yazdığı için NativePackets sunucuyu her açılışta kapattı. Artık derleme numarası `gradle.properties` içinde (`buildNumber`), sürüm `26.3.build.N-alpha`.
- `/version` Leaf'in derlemeleriyle karşılaştırma yapmıyor, yalnızca kendi sürüm sayfamızı gösteriyor.
