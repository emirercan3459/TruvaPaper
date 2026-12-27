# Araştırma: büyük Skyblock/survival sunucularında lag nedenleri

Büyük Skyblock ağlarının (Hypixel dahil) resmi, teknik bir "neden lag oldu" yazısı **bulunamadı**. Aşağıdakiler okunan kaynaklar
ve bizim kodda gördüklerimiz. Tek sunucunun deneyimi genel kanıt sayılmaz.

| Sorun | Neden | Kaynak | TruvaPaper'da |
|---|---|---|---|
| Hopper | 1.12.2'de 2302 hopper'lı sunucuda profilin ~%80'i. Eşya taşıma event'ini dinleyen eklenti (WorldGuard) varken her taşımada BlockState kopyası üretiliyordu; ayrıca Timings'in sınıf adı araması yavaştı. TPS 10. | [SPIGOT-3595](https://hub.spigotmc.org/jira/si/jira.issueviews:issue-html/SPIGOT-3595/SPIGOT-3595.html) (çözüldü) | Event DİNLEYEN eklentiyle hopper testi şart; bizim test dinleyicisiz |
| Dev mob farmları | 80 oyuncuda yeni harita ~33 ms, eski harita 50-60 ms. Çarpışma ve yol bulma öne çıkıyor; yalnızca zombi-köylü hedeflemesi tick'in %15'ine çıkmış | [Purity Vanilla](https://blog.purityvanilla.com/2020/07/08/Why-Do-Survival-Servers-Lag/) (2020, survival) | `farm` senaryosu |
| Eşzamanlı chunk yükleme | Işınlanma, harita ve bazı API çağrıları ana thread'i bekletir: kısa ama sert donma | aynı | Ada ışınlanması için ayrı test gerekli |
| GC | Yanlış ayarda ani donma | aynı | Çöp her testte ölçülüyor |
| Tek thread | Büyük ağlar oyuncuyu çok sayıda sunucuya bölüyor | aynı | Bağımsız dünyalar hedefi |

Okunamayan (bot koruması) kaynaklar: EcoCityCraft "Skyblock Anti-Lag Measures", BuiltByBit "low tps skyblock entities". Arama özetlerine göre
ilki hopper hızını düşürüp blok-entity sınırı koymuş, ikincisinde ~100 oyuncuda TPS 14'e inmiş; doğrulanmadı.

## Zırh askısı ve eşya çerçevesi (koddan)
- **Zırh askısı pahalı:** `armor-stands.tick: true` iken her tick tam `LivingEntity.tick` (hareket, blok etkisi, vagon araması) çalışır.
  Paper'da kapatılabilir ama yerçekimi, piston ve su etkisi de kapanır. `restingArmorStand` yaması duran askıyı uyutur, bir şey değişince uyandırır: test yükünde tick yaklaşık yarıya indi.
- **Eşya çerçevesi ucuz:** Yalnızca `hanging-tick-frequency` aralığında bir yerinde mi diye bakar. Asıl yük oyuncu görünce tracker/paket ve
  oyuncunun FPS'i. Oyuncusuz `S=decor` profilinde üst sıralarda değil; oyunculu maliyet ölçülmedi.
