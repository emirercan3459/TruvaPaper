package net.truva.truvapaper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * config/truvapaper.yml. Every setting becomes the system property truvapaper.&lt;name&gt; before the classes that read it are loaded,
 * so a change needs a restart. A property given with -D wins over the file.
 */
public final class TruvaConfig {

    private record Setting(String standard, String comment) {
        boolean text() {
            return this.standard.indexOf('_') >= 0;
        }
    }

    private static final Map<String, Setting> SETTINGS = new LinkedHashMap<>();

    static {
        add("restingCollision", "true", "Yerde duran varlıkların çarpışma hesabını atla");
        add("insideAir", "true", "Yalnızca havaya değen varlıklarda blok etkisi aramasını atla");
        add("reuseBox", "true", "Yeri değişmeyen varlığın çarpışma kutusunu yeniden oluşturma");
        add("skipEmptyEffects", "true", "İksir etkisi olmayan varlıklarda etki listesini gezme");
        add("pushSelfOnce", "true", "İtişmede varlığın kendisini bir kez kontrol et");
        add("restingItem", "true", "Yerde duran eşyaların tick'ini kısalt");
        add("restingArmorStand", "true", "Duran zırh askılarının tick'ini kısalt");
        add("restingOrb", "true", "Yerde duran XP küreleri için gereksiz hareket ve çarpışma hesaplarını atla");
        add("fastActivation", "true", "Oyuncu çevresindeki varlıkları daha hızlı uyandır");
        add("despawnSkip", "true", "Yakınında oyuncu olan mobda silinme kontrolünü kısalt");
        add("trackerSkip", "true", "Görünürlüğü değişemeyecek varlıklarda oyuncu kontrolünü atla");
        add("trackerMovers", "true", "Bir oyuncu hareket edince varlığı görüp görmediğini yalnızca o oyuncu için kontrol et (trackerSkip gerekir)");
        add("trackerPlayers", "true", "Oyuncuyu kimin gördüğünü yalnızca değişebilecekse kontrol et, biri chunk değiştirince bütün dünyayı yeniden kontrol etme (trackerSkip açık olmalı)");
        add("waypointLookup", "true", "Oyuncu konum çubuğu aramasını hızlandır");
        add("waypointBatch", "true", "Oyuncu konum çubuğunu her adımda değil, tick başına bir kez güncelle (waypointLookup açık olmalı)");
        add("waypointSlots", "true", "Oyuncu konum çubuğunda kimin kimi bildiğini hash tablosu yerine düz dizide tut (waypointBatch açık olmalı)");
        add("trackerBatch", "true", "Varlık paketlerini ağ thread'ine toplu ver");
        add("groupPackets", "true", "Bir varlığın o tick'teki paketlerini oyunculara tek grup olarak ver (trackerBatch gerekir)");
        add("sameViewers", "true", "Aynı oyuncuların gördüğü ardışık varlıkları tek grupta birleştir (groupPackets gerekir)");
        add("lazyPackets", "true", "Bekleyen paketler için ağ thread'ini boşuna uyandırma");
        add("coalesceFrames", "true", "Paketleri oyuncu başına tek tamponda birleştir");
        add("encodeOnce", "true", "Birden çok oyuncuya giden paketi bir kez kodla");
        add("directSnapshot", "true", "Eklenti sandık veya hopper kopyası isteyince kaydedip geri okumak yerine doğrudan kopyala");
        add("fastGrass", "true", "Çim yayılırken her deneme için konum nesnesi üretme, taban bloğunu bir kez ara");
        add("waterHint", "true", "Tarla suyu önce en son bulunduğu yerde arasın");
        add("flatBiome", "true", "Çevrede tek biyom varsa en yakın biyom hücresini arama");
        add("rollFirst", "true", "Ekin önce zar atsın, büyüyemeyecekse çevresindeki bloklara bakmasın");
        add("reuseSpawnCallbacks", "true", "Mob doğurmada her chunk için yeni nesne üretme");
        add("emptySpawnSpace", "true", "Çevresi bütünüyle hava olan yükseklikte mob doğurmayı hiç deneme (ada altındaki boşluk)");
        add("groundBeforeBiome", "true", "Mob doğurmada önce zemine, sonra biyoma bak");
        add("spawnPlayers", "true", "Mob doğurmada en yakın oyuncuyu yalnızca çevredekiler arasında ara");
        add("spawnChunks", "true", "Mob doğabilecek chunk'ları daha ucuza bul");
        add("tickingSections", "true", "Chunk, rastgele tick alan blokları hangi bölümlerinde tuttuğunu hatırlasın");
        add("reusePositions", "true", "Değişmeyen konum ve hız için yeni nesne üretme");
        add("compactSections", "true", "Boş chunk bölümleri aynı nesneleri paylaşsın (bellek)");
        add("smallLists", "true", "Chunk başına tutulan kısa oyuncu listeleri için hash tablosu kurma (bellek)");
        add("sameAttributes", "true", "Varlık özelliklerini (kazma hızı, saldırı gücü...) yalnızca gerçekten değiştiyse gönder. Eşyanın canı veya sayacı değişince aynı değerler yeniden gidiyordu");
        add("triggerIndex", "true", "Envanter değişince yalnızca o eşyayla ilgili ilerlemelere bak");
        add("minimalItems", "false", "Oyuncuların elindeki ve üstündeki eşyaları diğer oyunculara yalnızca görünen kısmıyla gönder, görünen kısım değişmediyse hiç gönderme. Oyuncunun kendi envanteri değişmez");
        add("minimalItems.keep", net.truva.truvapaper.network.MinimalItemsStandard.KEEP, "minimalItems: gönderilecek parçalar. Bir eklenti veya kaynak paketi başka parçaya bakıyorsa ekle: lore, damage, enchantments, count (adet), custom_data (bütün eklenti verisi), custom_data/itemsadder (yalnızca o anahtar)");
        add("fairRegions", "false", "DENEYSEL: sunucu yetişemeyince ağır bölgeyi (örneğin farmı çok büyük ada) yavaşlat, diğerleri 20 TPS kalsın. parallel-world-ticking ile birlikte çalışmaz");
        add("fairRegions.target", "40", "fairRegions: bir tick en çok kaç milisaniye sürsün (5-50)");
        add("worldThreads", "false", "DENEYSEL, gerçek sunucuda açma: yavaş dünya diğerlerini bekletmez. leaf-global.yml'de parallel-world-ticking de açık olmalı");
        add("worldThreads.patience", "40", "Yavaş dünyaların en çok kaç milisaniye bekleneceği (0-50)");
    }

    private TruvaConfig() {}

    private static void add(final String name, final String standard, final String comment) {
        SETTINGS.put(name, new Setting(standard, comment));
    }

    public static void load(final Path file) {
        final Map<String, String> found = new LinkedHashMap<>();
        try {
            if (Files.exists(file)) {
                int number = 0;
                for (final String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    number++;
                    final String text = line.replaceFirst("(^|\\s)#.*", "").strip();
                    final int colon = text.indexOf(':');
                    if (text.isEmpty()) {
                        continue;
                    }
                    final String name = colon < 0 ? text : text.substring(0, colon).strip();
                    final String value = colon < 0 ? "" : text.substring(colon + 1).strip().replaceAll("^['\"]|['\"]$", "");
                    final Setting setting = SETTINGS.get(name);
                    if (setting == null) {
                        warn(file + " satir " + number + ": bilinmeyen ayar '" + name + "'");
                    } else if (!valid(setting, value)) {
                        warn(file + " satir " + number + ": '" + name + "' icin gecersiz deger '" + value + "', " + setting.standard + " kullaniliyor");
                        found.put(name, setting.standard);
                    } else {
                        found.put(name, setting.text() ? value : value.toLowerCase(java.util.Locale.ROOT));
                    }
                }
            }
            writeMissing(file, found);
        } catch (final IOException e) {
            warn(file + " okunamadi veya yazilamadi, eksik ayarlarda varsayilan kullaniliyor: " + e);
        }
        final List<String> changed = new ArrayList<>();
        found.forEach((name, value) -> {
            if (System.getProperty("truvapaper." + name) == null) {
                System.setProperty("truvapaper." + name, value);
            }
        });
        SETTINGS.forEach((name, setting) -> {
            final String value = System.getProperty("truvapaper." + name, setting.standard);
            if (!value.equals(setting.standard)) {
                changed.add(name + "=" + value);
            }
        });
        if (!changed.isEmpty()) {
            System.out.println("[TruvaPaper] Varsayilandan farkli ayarlar: " + String.join(", ", changed));
        }
    }

    private static boolean valid(final Setting setting, final String value) {
        if (setting.standard.equals("true") || setting.standard.equals("false")) {
            return value.equalsIgnoreCase("true") || value.equalsIgnoreCase("false");
        }
        if (setting.text()) {
            return value.matches("[\\w:/., -]*");
        }
        return value.matches("\\d{1,2}") && Integer.parseInt(value) <= 50;
    }

    /** Leaves what is there alone, new settings go to the end. */
    private static void writeMissing(final Path file, final Map<String, String> found) throws IOException {
        final StringBuilder text = new StringBuilder();
        SETTINGS.forEach((name, setting) -> {
            if (!found.containsKey(name)) {
                text.append("\n# ").append(setting.comment).append('\n').append(name).append(": ").append(setting.standard).append('\n');
            }
        });
        if (text.isEmpty()) {
            return;
        }
        String old = "# TruvaPaper ayarları. Değişiklik için sunucuyu yeniden başlat. Bir sorun çıkarsa ilgili yamayı false yap.\n";
        if (Files.exists(file)) {
            old = Files.readString(file, StandardCharsets.UTF_8);
            if (!old.isEmpty() && !old.endsWith("\n")) {
                old += "\n";
            }
        } else if (file.getParent() != null) {
            Files.createDirectories(file.getParent());
        }
        Files.writeString(file, old + text, StandardCharsets.UTF_8);
    }

    private static void warn(final String text) {
        System.err.println("[TruvaPaper] UYARI: " + text);
    }
}
