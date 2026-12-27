# TruvaPaper

Truva Network'ün sunucu yazılımı. [Leaf](https://github.com/Winds-Studio/Leaf) 26.3 (o da Paper) üzerine kuruludur.
Repoda sunucu kodunun tamamı değil, yalnızca kendi dosyalarımız ve yamalarımız durur.

## Kurulum ve derleme (Java 25)

```bash
./gradlew applyAllPatches       # kaynak kodu üretir
./gradlew createLeafclipJar     # jar: truvapaper-server/build/libs/
```

`applyAllPatches` üretilen klasörleri yeniden oluşturur: kaydedilmemiş değişikliğin varsa önce yamaya çevir.

## Nerede ne var?

| Klasör | İçerik | Repoda mı? |
|---|---|---|
| `truvapaper-server/src/main/java` | Kendi sunucu sınıflarımız | evet |
| `truvapaper-api/src/main/java` | Eklentilerin kullanacağı kendi event/API'lerimiz | evet |
| `truvapaper-server/src/minecraft/java` | Minecraft kodu | hayır, yama olur |
| `paper-server`, `paper-api` | Paper/CraftBukkit kodu | hayır, yama olur |
| `leaf-server`, `leaf-api` | Leaf'in kendi sınıfları | hayır, yama olur |

Mümkün olduğunca kodu kendi sınıfına yaz, yamada yalnızca o sınıfı çağır. Güncellemelerde daha az çakışma çıkar.
Yamalanan satırları `// TruvaPaper` ile işaretle.

## Leaf'i güncelleme

`gradle.properties` içindeki `leafRef` değerini yeni Leaf commit'iyle değiştir, `applyAllPatches` çalıştır, çakışmaları çöz,
yamaları yeniden üret ve test sunucusunda dene.

## Lisans

Leaf'ten miras alınır: yamalar başlıklarında aksi yazmadıkça MIT, derlenmiş jar GPL-3.0. Metinler `licenses/` içinde.
