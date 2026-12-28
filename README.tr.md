<div align="center">

![TruvaPaper](public/banner.png)

**Gerçek sunucuların nasıl oynandığına göre hazırlanan, Paper uyumlu Minecraft sunucusu**

Minecraft 26.3 · Java 25 · [Leaf](https://github.com/Winds-Studio/Leaf) tabanlı

**Türkçe** · [English](README.md)

</div>

> [!WARNING]
> **Deneysel.** TruvaPaper bir test bilgisayarında botlarla ve gerçek eklentilerle denendi, henüz canlı bir sunucuda çalışmadı. Yedek al ve önce test sunucusunda dene.

> [!NOTE]
> **Bu bir yapay zekâ projesidir.** Kodu, testleri ve ölçümleri Truva Network kurucusu [@emirercan3459](https://github.com/emirercan3459) yönetiminde [Claude](https://claude.com/claude-code) (Anthropic) yazıyor. Claude, bize ait her commit'in ortak yazarı.

## Neden başladık?

Paper, Purpur, Leaf ve diğerleri çok iyi iş çıkarıyor, onlar olmasa TruvaPaper da olmazdı. Ama kendi ağımızı işletirken hep aynı duvarlara çarptık:

- **Çatallar genel kullanıma göre yapılıyor.** Box mining, skyblock, zırh askısı dolu bir lobi ve mob arenası bambaşka nedenlerle yavaşlar. Bu oyun modları için tek tek yapılmış ve onlarda ölçülmüş az optimizasyon bulduk.
- **Tek bir ağır oyuncu herkesi yavaşlatıyor.** Skyblock'ta bütün adalar aynı dünyayı ve aynı tick'i paylaşır. Bir ada dev bir farm kurunca herkes onunla birlikte kasar.
- **Bütün dünyalar birbirini bekliyor.** Yavaş dünya diğerlerinin TPS'ini de düşürür. Var olan çözümler ya eklentilerin yeniden yazılmasını istiyor ya da yine en yavaş dünyayı bekliyor.
- **"Daha hızlı" iddiası nadiren gösteriliyor.** Birçok ayar ne kadar, hangi durumda ve oyunda neyi değiştirerek hızlandırdığını söylemiyor.

Bu yüzden şu kuralları koyduk:

1. **Oyun moduna göre ölç.** Box, skyblock, farm, lobi, çok dünya; bağlantı kuran bot oyuncular ve gerçek eklentilerle.
2. **Sonuç aynı kalsın.** Performans yamaları orijinal kodla yan yana çalıştırılıp çoğu zaman milyonlarca kez karşılaştırılır. Tek fark bile varsa yama bitmemiştir.
3. **Her şeyin bir düğmesi olsun.** Her yama `config/truvapaper.yml` içinden kapatılabilir.
4. **Kazanç yoksa yama da yok.** İşe yaramayan geri alınır ve rapora yazılır.
5. **Eklentiler fark etmesin.** Bukkit, Spigot ve Paper API'leri olduğu gibi kalır.

## Neler yapıyor?

Her sayı aynı sunucunun **yalnızca o yama açık ve kapalı** halini karşılaştırır (çoğu iki tur, 50 bot). Başka çatallarla kıyas değildir ve sayılar toplanmaz.

| Yama | Nerede işe yarar | Sonuç |
|---|---|---|
| Kıpırdamayan zırh askıları uyur | Lobi, dekorasyon | tick -%46 / -%55 |
| Değişemeyecek görünürlük kontrolleri atlanır | Lobi / box / mob | tick en az -%39 / -%24 / -%13 |
| Oyuncu çevresindeki varlıklar tek geçişte uyandırılır | Lobi / mob | tick en az -%39 / -%14 |
| Yerde duran eşyalar uyur | Box mining | tick -%11 / -%15 |
| Bir tick'in paketleri tek tamponda yollanır | Çok oyuncu ve mob | toplam CPU -%36 (mob), -%13 / -%26 (box) |
| Paket grubu bütün izleyenlere bir kez hazırlanır | Mob farmı | tick -%7,5 / -%10,5, CPU -%21 / -%26 |
| Başkalarının eşyasının yalnızca görünen kısmı yollanır (`minimalItems`, varsayılan kapalı) | Box mining, dolu eşyalı kalabalık | giden veri -%68, toplam CPU -%59 (ağır test, tek tur) |
| Değişmeyen özellikler yeniden yollanmaz, yalnızca ilgili ilerlemelere bakılır | Box mining (tek madende 50 bot) | giden veri -%31 / -%30, tick -%49 / -%28 |
| Çim ve tarla tickleri hızlandı | Skyblock | tick -%6 / -%11 |

Bütün yamalar, başarısız denemeler ve açık sorular [çalışma raporunda](GECE-RAPORU.md).

### Deneysel, varsayılan olarak kapalı

**Adil adalar** (`fairRegions`, geliştiriliyor): Birbirine değen chunk grupları bir bölge olur. Sunucu yetiştiği sürece hiçbir şey değişmez. Yetişemeyince tick süresi adil paylaştırılır ve yalnızca ağır ada yavaşlar. Her şey ana thread'de kaldığı için eklentiler yine tek thread görür.

| İlk test: 10 gerçek skyblock adası, birinde 4000 mob | Ağır ada | Diğer 9 ada |
|---|---|---|
| Kapalı | 3,6 TPS | 3,6 TPS |
| Açık (BSkyBlock) | 0,7 TPS | **20 TPS** |
| Açık (SuperiorSkyblock2) | 1,4 TPS | **20 TPS** |

**Bağımsız dünyalar** (`worldThreads`): Yavaş dünya diğerlerini bekletmez. Eklenti çağrıları bir çeviri katmanından geçer, eklentiler yine tek thread görür.

| 15 dünya, biri çok yavaş, hepsine dokunan bir eklenti | Yavaş dünya | Diğer 14 dünya |
|---|---|---|
| Hepsi beklenirken | 6,4 TPS | 6,4 TPS |
| Bağımsız | 5,0 TPS | **20 TPS** |

## Derleme

Java 25 ve Git gerekir.

```bash
./gradlew applyAllPatches       # kaynak kodu üretir
./gradlew createLeafclipJar     # jar: truvapaper-server/build/libs/
```

Herhangi bir Paper sunucusu gibi başlatılır. Ayarlar ilk açılışta `config/truvapaper.yml` dosyasına yazılır.

`applyAllPatches` üretilen klasörleri yeniden oluşturur: kaydedilmemiş değişikliğin varsa önce yamaya çevir. Leaf'i güncellemek için `gradle.properties` içindeki `leafRef` değerini değiştir.

## Kendin dene

```bash
S=skyblock BOTS=50 bench/bench.sh deneme server.jar      # tek senaryonun hızı
bench/verify.sh server.jar                               # yamaları orijinal kodla karşılaştırır
bench/ab.sh "box farm" eski.jar yeni.jar                 # iki jar, sırayla
```

Sonuçlar bilgisayara göre değişir. Bizde aynı jar bile koşular arasında yaklaşık %7 oynadı, küçük farklar bir şey söylemez.

## Nerede ne var?

| Klasör | İçerik |
|---|---|
| `truvapaper-server/src/main/java` | Kendi sunucu sınıflarımız |
| `truvapaper-server/minecraft-patches` | Minecraft'taki değişikliklerimiz |
| `truvapaper-server/paper-patches` | Paper / CraftBukkit'teki değişikliklerimiz |
| `bench` | Senaryolar, botlar, doğrulama ve ölçüm araçları |

## Teşekkür ve lisans

TruvaPaper, [Leaf](https://github.com/Winds-Studio/Leaf), [Paper](https://github.com/PaperMC/Paper) ve onların dayandığı bütün projelerin üzerinde duruyor. Teşekkürler.

Lisans Leaf'ten gelir: yamalar başlıklarında aksi yazmadıkça MIT, derlenmiş jar GPL-3.0. Metinler [`licenses`](licenses) içinde. Banner arka planı Google Antigravity ile hazırlandı.

Mojang, Microsoft, PaperMC veya Winds Studio ile bağlantısı yoktur.
