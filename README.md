# Player

Hudební přehrávač pro Android bez reklam a bez přístupu k internetu. Hraje soubory uložené v telefonu.

## Co umí
- Skladby, alba, interpreti, složky, žánry; řazení a hledání bez ohledu na diakritiku
- Vlastní playlisty, oblíbené, naposledy přehrané, nejhranější, nedávno přidané
- Přehrávání na pozadí, ovládání ze zamčené obrazovky, sluchátek a widgetu
- Nahrávky od 10 minut: pokračování od místa, kde poslech skončil, skok o 5, 10, 30 s a 1 min, rychlost 0,75–2×, přeskakování ticha, záložky
- Záloha a obnova do souboru, skrytí složek; přesunuté soubory zůstanou v playlistech
- Fronta, náhodné pořadí, opakování, časovač vypnutí (i vlastní počet minut), ekvalizér, barevná témata

Formáty: MP3, AAC/M4A, FLAC, OGG, Opus, WAV. APE a MIDI podporované nejsou.

## Oprávnění
| Oprávnění | Proč |
|---|---|
| `READ_MEDIA_AUDIO` | čtení hudby |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | přehrávání se zavřenou aplikací |
| `WAKE_LOCK` | procesor neusne uprostřed skladby |

`INTERNET` chybí záměrně. Kontrola hotového balíčku: `aapt2 dump permissions app-release.apk`.

## Sestavení
Potřebuje JDK 21 a Android SDK 37.2. Minimum je Android 13 (API 33).

    ./gradlew testDebugUnitTest lintDebug
    PLAYER_KEYSTORE_PROPERTIES=/cesta/keystore.properties ./gradlew assembleRelease

Podpisový klíč do repozitáře nepatří. Aktualizace musí být podepsaná stejným klíčem jako
nainstalovaná verze, jinak ji Android odmítne. Při každém vydání zvyš `versionCode`.

## Struktura
- `data/` – čtení MediaStore, playlisty (JSON v soukromém úložišti aplikace), nastavení
- `playback/` – služba s Media3 ExoPlayer, zvukové efekty, spojení s obrazovkami
- `ui/` – obrazovky v Jetpack Compose
- `widget/` – widget na plochu
