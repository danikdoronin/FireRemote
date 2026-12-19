# Fire Remote – Fernbedienung für Fire TV (Android)

Steuert einen Amazon Fire TV Stick über WLAN (ADB, Port 5555).

## Funktionen
- Gerätesuche im WLAN oder IP manuell eingeben (wird gespeichert, Auto-Verbindung)
- Steuerkreuz mit OK, Zurück, Home, Menü, Power, Einstellungen
- Play/Pause, Vor-/Zurückspulen, Lautstärke, Stumm (Halten = wiederholen)
- Touchpad-Modus: wischen = navigieren, tippen = OK
- Tastatur: Text in Suchfelder tippen, Löschen, Enter
- App-Liste: installierte Apps direkt auf dem TV starten

## Fire TV vorbereiten (einmalig)
1. Einstellungen → Mein Fire TV → Info → 7× auf den Gerätenamen klicken
2. Einstellungen → Mein Fire TV → Entwickleroptionen → **ADB-Debugging: EIN**
3. Beim ersten Verbinden auf dem TV „Immer zulassen“ anhaken → OK

## APK bauen
**Variante A – Android Studio (PC):** Ordner öffnen → warten bis Gradle fertig ist →
Build → Build APK(s). Die APK liegt in `app/build/outputs/apk/debug/`.

**Variante B – ohne PC, über GitHub:** Projekt in ein (privates) GitHub-Repository hochladen.
Die mitgelieferte Action (`.github/workflows/build.yml`) baut automatisch.
Unter *Actions → letzter Lauf → Artifacts* „FireRemote-APK“ herunterladen und auf dem Handy installieren
(„Installation aus unbekannten Quellen“ erlauben).

## Technik
Kotlin, Jetpack Compose, [dadb](https://github.com/mobile-dev-inc/dadb) für das ADB-Protokoll.
