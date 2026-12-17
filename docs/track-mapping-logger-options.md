# Pályatérképező adatnaplózó (Assetto Corsa pályákhoz) – lehetőségek

Ág: `feature/track-mapping-logger` (a `feature/ai-assists` csúcsáról indítva).
Állapot: **B + D kiválasztva** (2026-12-10); a 7–9. fejezet a telefon adataiból készült mérés, baud-költségvetés és felépítés. Kész (1. fázis, app-oldal, `app/.../mapping/`): UBX-keretolvasó, NAV-PVT dekóder, `MappingFix`, minőségkapu, kiesés-számláló, GPX/CSV export, 20 egységteszt. 2. fázis kész: `BluetoothMappingClient` (nyers UBX a Bluetooth-on, `MODE:MAP`), `mapping_session` + `mapping_fix` Room-táblák (DB 12-es verzió, migráció, séma), `MappingRecorder`. 3. fázis kész: felvétel képernyő és a normál GPS-szolgáltató átadása. 4. fázis kész (a 11. fejezet): utófeldolgozás (D), `mapping/processing/`. Kész a firmware (`TrackPro_ESP`, `feature/map-mode`), a több felvétel összevonása és a lidar import. Kész a pályaszélesség is (a 11. fejezet vége). Hátra van: a firmware padtesztje valódi eszközön, valódi UBX-felvételen való hangolás és validálás, barométer/IMU.

## 1. Mi a valódi probléma?

A térképedben a **magasság** és a **ívek** hibásak, még lidar-adattal is. Ezt a naplózó csak akkor
javítja, ha a gyenge pontot találja el, ezért érdemes tisztázni, mit tud és mit nem tud az M10Q:

| Állítás | Valóság |
|---|---|
| „A 25 Hz pontosabb lesz" | **Nem.** A frekvencia a mintasűrűséget növeli (100 km/h-nál 25 Hz ≈ 1,1 m/minta), a pozíció hibáját nem. |
| „Az M10Q centiméteres" | **Nem.** Egysávos (csak L1), kb. 1,5 m CEP vízszintesen. A függőleges hiba ennél jellemzően rosszabb (adatlapon ellenőrizendő). |
| „Sok kör átlagolása segít" | **Részben.** A zaj átlagolódik (≈ 1/√N), de a multipath és a légköri eltolás egy menet alatt korrelált, nem átlagolódik. Más napszakon / más műhold-állásnál kell menni. |
| „Az ívek a pozíciókból számolhatók" | **Rosszul.** A görbület a pozíció második deriváltja, ami felerősíti a zajt. Jobb: Doppler-sebesség (`velN/velE`, `headMot`) és giroszkóp a görbülethez. |

Következmény: a nyers 25 Hz-es M10Q logból **önmagában nem lesz AC-minőségű magassági profil**.
Három dolog számít: (1) milyen adatot mentünk (pontossági mezők, Doppler-sebesség), (2) milyen
szenzorral egészítjük ki (barométer, IMU), (3) hogyan dolgozzuk fel (többkörös átlag, jó simítás).

Hardver-megjegyzés: az „M10Q" kétféle lehet (SAM-M10Q beépített chip-antennával, MIA-M10Q kicsi
modul). **Autóban a külső, tetőre tett aktív antenna sokat számít**, többet, mint a frekvencia.
A 25 Hz a gyártói közleményben szerepel, de a SAM-M10Q adatlapja egy konstellációval 18 Hz-et ad:
a konkrét panelnél és firmware-nél ellenőrizni kell.

## 2. Ami a TrackPro-ban már megvan

- `GpsManager` + `LineStreamGpsProvider`: ESP32 + GPS Wi-Fi TCP-n vagy Bluetooth Classic-on,
  soronként JSON (`latitude, longitude, altitude, speed, satellites, valid, timestamp`), `RATE:<hz>` parancs.
- `GpsClock`: a modul saját fix-idejét használja időbélyegnek (jó, 25 Hz-hez is kell).
- `RecordingService`: a képernyő kikapcsolása mellett is él a felvétel.
- Pályaépítő: `RoadRouter` (útra illesztés), `TrackCoordinatesData` (altitude opcionális).

Ami **hiányzik** a térképezéshez:

- Nincs irány (heading), pontossági mező (`hAcc/vAcc`), DOP, fix-típus; a `fixQuality` oszlop valójában a műholdszám.
- `PostProcessing`: 15 mintás mozgóátlag lat/lon/alt-on. 25 Hz-nél ez 0,6 s, 150 km/h-nál ~25 m, és **befelé vágja az íveket**: térképezéshez ezt nem szabad használni.
- Nincs export (GPX/CSV/GeoJSON), nincs többkörös összevetés, nincs szélesség, nincs bankolás.
- Az ESP32 firmware külön repóban van (`Aredarn/TrackPro_ESP`), itt nincs kicsekkolva: a firmware-t érintő opciókhoz az is kell.

## 3. Lehetőségek

### A) „Csak az app": mapping mód a mostani ESP32 + M10Q láncon
Új munkamenet-típus, ami 25 Hz-en, **simítás nélkül** menti a fixeket, GPX/CSV exporttal.

- Előny: gyors, firmware nélkül megy, kockázata kicsi.
- Hátrány: marad az NMEA-ból jövő adat (nincs `hAcc/vAcc`, nincs Doppler, nincs irány); a magasság továbbra is gyenge.
- Munka: kicsi (1–2 nap).

### B) Gazdag UBX-napló (ESP32 firmware + app)
Az ESP32 UBX-ben konfigurálja az M10Q-t (`CFG-VALSET`: 40 ms, csak `NAV-PVT`), és továbbít:
`lat, lon, hMSL, hAcc, vAcc, velN/E/D, gSpeed, headMot, headAcc, fixType, numSV, pDOP, iTOW`.
Az ESP32 SD-kártyára is naplózza a nyers UBX-et (ha a Bluetooth megszakad, nem vész el semmi).

- Előny: a feldolgozó **tudja, melyik mintának hihet** (hibabecslés alapján súlyoz), és a Doppler-sebességből simább ív számolható. A JSON-parser már `ignoreUnknownKeys` + alapértékes, tehát a régi firmware-rel is kompatibilis marad.
- Hátrány: firmware-munka a másik repóban; Room-séma bővítés (új nullable oszlopok vagy külön `mapping_fix` tábla + migráció + androidTest).
- Munka: közepes (3–5 nap).

### C) Szenzor-kiegészítők: barométer + IMU (olcsó, kb. 15–30 €)
Pl. BMP390/DPS310 (relatív magasság ~0,1 m nagyságrend) + 6/9 tengelyes IMU (pl. ICM-42688 / BNO085), I2C-n az ESP32-re.

- Barométer: nagyfrekvenciás relatív magasság, a GNSS csak a lassú sodródást korrigálja. Ez közvetlenül a **magassági hibádat** célozza.
- IMU: dőlésszög (lejtés), **oldaldőlés (bankolás/camber)**, forgási sebesség (ívek görbülete). Az AC-ben a bankolás számít.
- Hátrány: be kell kalibrálni a beszerelési szöget; a gyorsulásból számolt dőlést a GNSS-sebesség deriváltjával kell tisztítani; a barométert védeni kell a ventilátor/ablak huzatától és a hőmérséklettől.
- Munka: közepes–nagy, a B-re épül.

### D) Utófeldolgozó csővezeték (a legnagyobb hatás hardvertől függetlenül)
- Körök igazítása távolság szerint, robusztus átlag (medián/súlyozott), outlier-szűrés `hAcc/vAcc` alapján.
- Középvonal-illesztés görbületkorlátos simítással (nem mozgóátlag), Doppler-sebesség és (ha van) giroszkóp bevonásával.
- Magasság: a lidar/DEM lassú, nagy léptékű alapnak, a napló és a barométer a finom részletnek (vagy fordítva: a hibás szakaszoknál a napló felülírja). Ezt kimérjük, nem találgatjuk.
- **Szélesség**: külön kör a pálya bal, majd jobb szélén → szélesség-profil.
- Export: GPX / CSV / GeoJSON (Blenderbe, majd FBX → KN5), plusz hibabecslés-riport („itt gyenge az adat, menj még egy kört").
- Munka: nagy, de ez adja a legjobb eredményt; az A/B-vel párhuzamosan építhető.

### E) RTK-frissítés (ha A–D nem elég)
Kétsávos RTK-vevő (pl. ZED-F9P vagy hasonló) + NTRIP-korrekció (szolgáltató vagy saját bázis).

- Előny: cm-es nagyságrend vízszintesen és függőlegesen, ez az egyetlen „igazi" megoldás a magasságra.
- Hátrány: ~100–250 € a vevő + antenna, korrekciós szolgáltatás kell, a frissítési ráta jellemzően alacsonyabb (kb. 10–20 Hz, ellenőrizendő).
- Teendő most: a naplóformátumot **vevő-függetlenre** tervezzük, így E később csak vevőcsere.

## 4. Összehasonlítás

| | Magasság javul | Ívek javulnak | Firmware kell | Költség | Munka |
|---|---|---|---|---|---|
| A) App-only mapping mód | alig | alig | nem | 0 | kicsi |
| B) UBX gazdag napló | kicsit | jelentősen | igen | 0 | közepes |
| C) Baro + IMU | **jelentősen** | jelentősen | igen | ~15–30 € | közepes–nagy |
| D) Utófeldolgozás | jelentősen | **jelentősen** | nem | 0 | nagy |
| E) RTK | **nagyon** | **nagyon** | igen | ~100–250 € | közepes |

## 5. Javaslat

**B + D most, C opcionális hardver-kiegészítőként, E később, ha kell.** Az A-t külön nem
érdemes kiadni: B-nek része. Sorrend:

1. Naplóformátum + export (vevő-független), mapping munkamenet-típus.
2. UBX-NAV-PVT a firmware-ben, `hAcc/vAcc/velN/E/D/headMot` az appban.
3. Többkörös feldolgozás + hibariport + GPX/CSV/GeoJSON.
4. Barométer/IMU a kész protokollra.

## 6. Hatás a repo szabályaira

- **Web ikertestvér (`PARITY.md`):** a Bluetooth/ESP32 oldal eleve Android-specifikus, a mapping mód ezért valószínűleg „On purpose" sor lesz (Web Serial később). A táblázatot ugyanabban a commitban kell frissíteni, mint a funkciót.
- **Közös fixture:** ha a görbület/magasság számítás közös logika lesz, kell neki eset a `shared/fixtures/`-ban és a `SharedFixturesTest`-ben.
- **Szövegek:** minden új felirat `values/strings.xml` és `values-hu/strings.xml`.
- **Meglévő adatok:** a mapping fixek külön táblában legyenek, hogy a drag/time-attack sessionöket és a TrackBoard szinkront ne érintsük.

---

# Döntés: B + D. Mérések a telefon adatbázisából (2026-12-10)

A telefon `esp_database` fájlját csak olvasásra másoltam le. 22 session van: 13 drag (`raw_gps_data`,
3698 sor), 7 körös/sprint session (`lap_info_data`, 25 426 sor), forrás: Wi-Fi, Bluetooth, telefon-GPS.

## 7. Amit az adatok mutatnak

| # | Lelet | Bizonyíték | Mit jelent a térképezésnek |
|---|---|---|---|
| 1 | **A 25 Hz már most is veszít mintát.** | A 2026.12.02-i Devi Ring (s59, Bluetooth): 7003 fix, 93,5 % pontosan 40 ms, 5,1 % 80 ms (kimaradt fix), 23 darab 320–960 ms-os rés. Effektív ráta 23,0 Hz. | A naplót nem szabad az élő kapcsolatra bízni: az ESP32-nek SD-re is kell írnia, a rekordban pedig `iTOW` kell, hogy a kiesés pontosan kimutatható legyen. |
| 2 | **A 10 Hz-es kapcsolat is ingadozik.** | 2026.10.28 (s51–53, Lexus): az intervallumok ~10 %-a 200 ms. Ugyanaznap a 20:47-es Audi-futamok (s47–50) hibátlanok: 100 ms mind. | Kapcsolatfüggő, nem a vevő hibája. Ugyanaz a mérési elv kell: kimaradás-számláló. |
| 3 | **A magasság session-ről session-re mást mond.** | Devi Ring ugyanazon szakaszán a telefon-GPS ~250 m-ről ~222 m-re megy, az ESP32 25 Hz-es session ~215 m-ről ~185–200 m-re, helyenként 40 m-es kiugrásokkal (s59, t=180 s: 154 m, a szomszédos mintákban ~190 m). A drag-pályán 3–4 m-es különbség van futamok között (pl. s47: 222,0–222,8 m, s49: 223,6–225,0 m). | Pontosan az a hiba, amit leírtál. Egy menet alatt a magasság sodródik, és ez **nem átlagolódik ki egy körön belül**. Kell: `vAcc`, barométer, több menet külön napon. |
| 4 | **Telefon és ESP32 magassága ~40 m-rel eltér.** | A két forrás átlagos különbsége a Devi Ringen kb. 44 m (szórás ±15 m). Ez egyezik a magyarországi geoid-hullámossággal (~40 m): a telefon valószínűleg ellipszoid-, az ESP32/NMEA tengerszint feletti magasságot ad. (Feltevés, nem bizonyított.) | A mapping rekordnak **mindkettőt** tárolnia kell (`height` és `hMSL`, a NAV-PVT-ben megvan), és a forrást jelölni kell. Különben a lidar/DEM-mel összevetés elcsúszik. |
| 5 | **A vízszintes zaj sessionönként nagyon eltér, de az app nem tudja.** | Egyenes drag-szakaszon az egyeneshez mért eltérés szórása: s47/48/50/52: 0,10–0,21 m; s53: 0,51 m; s51: **1,28 m** (max 5,7 m, 12 műhold!); s55: **4,10 m** (max 10,3 m, 4–9 műhold). Mind `valid=true`. | A relatív alakzat jó napon nagyon szép (10–20 cm), rossz napon használhatatlan. Minőségkapu kell (`hAcc`, `pDOP`, `fixType`, `numSV`), a rossz futamot a feldolgozó eldobja. |
| 6 | **A műholdszám nem informatív.** | Az s35–s53 futamokban végig pontosan 12 (valószínűleg levágott érték), az s51-ben is 12 volt, mégis 1,3 m-es zaj. | `numSV` helyett `hAcc/vAcc/pDOP` alapján szűrjünk. |
| 7 | **Az első mintát a pálya-session hamisan tárolja.** | s46 és s59 első `lap_info_data` sora 105 m ill. **1124 m**-re van a másodiktól, és 54 s ill. 85 s-mal korábbi időbélyegű. A hossz/távolság és a görbület-számítás ezt egy hatalmas ugrásnak látná. | Valószínűleg a start-kapu élesítésekor eltárolt minta. Külön kivizsgálandó (nem mapping-specifikus). A mapping mód ne vegye át; a feldolgozó dobja el az 1 s-nál régebbi ugrást. |
| 8 | **A régebbi (szeptemberi, Wi-Fi) drag-adat összefolyt.** | s27/s28/s35: az időközök 3–11 ms-tól 1 s-ig, a pozícióból számolt sebesség nem egyezik a jelentettel. | Már megoldott (`GpsClock`, az s47-től minden időköz pontosan 100 ms). Csak a régi adatot kell kizárni a kalibrációból. |
| 9 | **Megszakadt felvételek.** | s14/s16 (Kakucs ring): 3933 ill. 10 651 pont, **időbélyeg nélkül**, "IN PROGRESS". | A sima `fix/interrupted-sessions` ág ezt kezeli. Időbélyeg nélkül mapping-célra nem használható. |
| 10 | **Telefon-GPS: 1 Hz.** | s43/44/54: 1 s-os időköz, 8–16 s-os rések. | Térképezésre nem alkalmas; a mapping mód csak ESP32-vel indulhat. |

„Az úton van-e" ellenőrzés: a mentett pálya (OSM-útra illesztett) és a vezetett nyom távolsága a
25 Hz-es Devi Ring menetnél (s59) medián 3,7 m, 95. percentilis 13,5 m, 12 % esik 10 m fölé; ebbe
belefér a sávon belüli ofszet és a GNSS-hiba, tehát tartós „nincs az úton" hibát nem látok (az 1124 m-es
maximum a 7. pont hamis első mintája). Az 1 Hz-es telefon-menetnél (s54) medián 3,1 m. Az s43 és s14/s16
nyoma jórészt távol van a mentett pályától (s43 medián 1,85 km); valószínűleg a felvétel a pályáig
tartó utat is tartalmazza, ezt nem ellenőriztem.
A mentett pálya viszont **magasság nélküli**: a Devi Ring mind a 143 pontjának `altitude` mezője üres.

## 8. Baud-költségvetés

Feltevés: a 112 500 valószínűleg a szabványos **115 200 baud** (8N1 = 10 bit/bájt). Ha tényleg a
112 500-at használod, az 2 %-kal kevesebb; az arányok lényegében ugyanazok.

- 115 200 baud ≈ **11 520 B/s**; 112 500 baud ≈ 11 250 B/s.
- Ha ez a **GPS-modul → ESP32** UART: az M10 gyári soros sebessége 38 400 baud (ellenőrizendő), ezt a
  `CFG-UART1-BAUDRATE`-tel kell felemelni, mielőtt a rátát emeled.
- Ha ez az **ESP32 → USB/Web Serial** link is: ugyanez a költségvetés érvényes. A telefon felé a
  Bluetooth SPP sokkal gyorsabb, ott a baud nem korlát.

| Mi megy át | Bájt / epoch | 10 Hz | 25 Hz | 115 200-ból (25 Hz) |
|---|---|---|---|---|
| NMEA GGA + RMC (ma) | ~150 | 1,5 kB/s | 3,8 kB/s | 33 % |
| NMEA GGA + RMC + GSA | ~210 | 2,1 kB/s | 5,3 kB/s | 46 % |
| NMEA gyári csomag (GGA, GLL, GSA, GSV, RMC, VTG) | ~800 és több | 8 kB/s | 20 kB/s | **174 %, nem fér át** |
| **UBX NAV-PVT** (92 B payload + 8 B keret) | **100** | 1,0 kB/s | **2,5 kB/s** | **22 %** |
| NAV-PVT 25 Hz + NAV-SAT 1 Hz (~30 műhold, ~370 B) | | | 2,9 kB/s | 25 % |
| A mostani JSON-sor (kb. 130 B, becsült) 25 Hz-en | 130 | 1,3 kB/s | 3,3 kB/s | 28 % |
| Bővített JSON (14 mező, kb. 330 B) 25 Hz-en | 330 | 3,3 kB/s | 8,3 kB/s | **72 %, Web Serialon kényes** |

A méretek becslések az üzenetformátumokból, nem mérések: a firmware itt nincs meg, így azt nem
tudom, mely NMEA-mondatok vannak most bekapcsolva.

**Mi jön át 25 Hz-en egy NAV-PVT epochban (100 B):**
`iTOW` (idő, ms), UTC év/hó/nap/ó/p/mp, `fixType`, `flags` (carrSoln, gnssFixOK), `numSV`,
`lon/lat` (1e-7°), `height` (ellipszoid, mm), **`hMSL`** (tengerszint, mm), **`hAcc`**, **`vAcc`**
(mm), **`velN/velE/velD`** (mm/s), `gSpeed`, **`headMot`** (irány), **`sAcc`**, **`headAcc`**,
**`pDOP`**. Vagyis minden, ami a minőségkapuhoz és a Doppler-alapú ívszámításhoz kell, 22 %-ot
foglal a 115 200-ból.

**Mi nem fér át 25 Hz-en, és nem is kell:** a GSV (műhold-lista) NMEA-ban, a teljes NMEA-csomag, a
nyers műholdmérések. A műhold-állapot 1 Hz-en (NAV-SAT) bőven elég a feldolgozáshoz.

## 9. Javasolt felépítés (B + D)

**Adatút:** M10Q → (UART 115 200, csak `UBX-NAV-PVT` 25 Hz + `NAV-SAT` 1 Hz) → ESP32 →
1. **SD-kártyára a nyers UBX** (igazság-forrás, nem veszik el kiesésnél),
2. **Bluetooth/Wi-Fi a telefonra** (élő nézet, kiesés-számláló az `iTOW`-ból).

**A telefonon új, külön „mapping" munkamenet**, saját tábla (`mapping_fix`: `iTOW`, lat, lon,
`height`, `hMSL`, `hAcc`, `vAcc`, `velN/E/D`, `headMot`, `pDOP`, `fixType`, `numSV`, forrás), a
drag/time-attack adatok és a TrackBoard szinkron érintetlen marad.

**Feldolgozás (D):** minőségkapu, körök igazítása, görbületkorlátos simítás, Doppler-sebesség
integrálás, többmenetes átlag, magasság-összevetés a lidarral, GPX/CSV/GeoJSON export.

**Eldöntendő (a firmware miatt):**
- **B1** – az ESP32 értelmezi az UBX-et és bővített JSON-t küld. Egyszerű az app oldalán, de a
  JSON-sor 330 B, ami Web Serialon 72 %.
- **B2** – az ESP32 **átengedi a nyers UBX-et** (és SD-re is írja), a telefon értelmezi. Kisebb a
  firmware-munka és a hibalehetőség, a keret ellenőrző-összeges, teszt-fixture-rel (valódi M10Q
  felvétellel) az appban tesztelhető. Új bináris olvasó kell az `LineStreamGpsProvider` mellé.

Javaslat: **B2**, új `MODE:MAP` paranccsal, a régi JSON-vonal érintetlenül marad a drag/körhöz.

## 10. ESP32 ↔ telefon protokoll (amit a firmware-nek tudnia kell)

A telefon a Bluetooth SPP kapcsolat felépítése után (és minden újracsatlakozáskor) elküldi:

```
MODE:MAP\n
RATE:25\n
```

- `MODE:MAP`: az ESP32 a vevő **nyers UBX bájtjait** adja tovább változtatás nélkül (a vevő `NAV-PVT`-t
  küldjön 25 Hz-en, `NAV-SAT`-ot 1 Hz-en), és ugyanazt az SD-kártyára is írja. A JSON-sorok szünetelnek.
- `RATE:25`: ugyanaz a parancs, mint a normál módban; a mapping módban a vevő mérési ráta.
- A telefon csak a `NAV-PVT` (0x01 0x07, 92 B payload) keretet használja, a többit átugorja.
- Ha az ESP32 firmware nem ismeri a `MODE:MAP`-ot, JSON-t küld tovább: a telefon ezt 4096 bájt
  után "rossz protokoll"-ként jelzi (`MappingLinkHealth.wrongProtocol`).
- Egy ESP32 egy SPP-klienst szolgál ki: mapping közben a normál GPS-szolgáltatót le kell állítani.


## 11. Utófeldolgozás (D): `mapping/processing/`

Tiszta Kotlin, a felvételekből (`MappingFix` listák) egy `ProcessedTrack`-et készít: középvonal 1 m-es
állomásokkal, magassággal, görbülettel, és a vékony szakaszok jelzésével. A felületen a felvételek sorában a
„Térkép CSV" és „Térkép GeoJSON" gomb indítja (egy session, körpálya-felismeréssel).

### Mit csinál, sorrendben

1. **Minőségkapu**, majd menetekre bontás: hosszabb csend (2 s), pozícióugrás (a hamis első minta) és körpályánál
   a startkapu átlépése új menetet nyit.
2. **Kezdeti középvonal** a legjobb menetből, a Doppler-sebesség integrálásával (nem a zajos pozíciólépések
   összegével), majd görbületkorlátos simítás (Whittaker). Nem mozgóátlag: az a kanyart befelé vágja és a
   dombtetőt leviszi.
3. **Konszenzus-iteráció (3×):** minden menet minden fixét a középvonalra vetíti, az állomásonkénti oldaleltolások
   súlyozott mediánja (1/hAcc²) mozgatja a vonalat. A kilógó menetet így leszavazza, nem beleátlagolja.
   Ellentétes irányú menetet megfordít. Körpályán a start és a vége közti eltérést szétosztja a körön (hurokzárás),
   különben a varratnál törés lesz.
4. **Magasság:** minden menet lassú sodródását (400 m hullámhossz felett) a többi menethez képest becsüli és
   levonja, majd konszenzus és simítás. Opcionális **lidar/DEM referencia**: a hosszú hullámot a referencia adja,
   a részleteket a felvétel (átváltás 300 m-nél). Jelenti a két forrás átlagos különbségét (`referenceOffsetM`).
5. **Görbület:** a Doppler-irányból (`headMot`) az út menti irányváltozás, nem a pozíciók második deriváltja.
   Ha nincs használható irány, a pozíciókból számol.
6. **Vékony szakaszok:** kevés menet (<2), nagy oldalszórás (>2,5 m) vagy nagy magasságszórás (>1,5 m).

### Mérés szintetikus, ismert igazságú úton

Az út alakja, magassága és görbülete pontosan ismert; a „vevő" a telefonadataid mért hibáit mutatja (futamonkénti
lassú pozíció- és magasságeltolás, 3 m-es magassági sodródás, 25 m-es kiugrás, 1°-os irányzaj). 7 menet, 1,6 km:

| | egy nyers menet | 7 menet feldolgozva |
|---|---|---|
| oldalirányú hiba (RMS) | 0,57 m | **0,35 m** (a 0,8/√7 ≈ 0,3 m az elméleti alja) |
| magasság hiba (RMS) | 2,88 m | **1,24 m** |
| magasság hiba lidar-referenciával | | **0,17 m** (1 m-es lidar-zaj és +40 m-es datum mellett) |
| görbület hiba | 0,041 (differenciálva) | **0,00043**, korreláció 0,999, csúcs 1,00× |
| körpálya (5 kör) görbületi hiba | | 0,00054; a varratnál legfeljebb 0,0027 |

A magasságban a 7 menet közös (átlagos) hibája nem választható le: ez a referencia nélküli alsó határ
(≈ menetenkénti eltolás σ/√7). **Ezért kell a lidar vagy a barométer.**

### Valódi adaton: csak füstteszt

A 2026.12.02-i 25 Hz-es Devi Ring menet (7003 fix, benne a 1,1 km-re lévő hamis első minta) lefutott: 222 ms,
7359 m hosszú (a mentett pálya 7377 m), nincs NaN, irány nélkül a pozícióalapú görbületre vált, és az egész
pályát „vékony"-nak jelöli, mert egy menetből a magasság-vándorlás nem javítható. **Valódi UBX-felvételen és
több menettel még nem validáltam;** a szintetikus számok a hibamodell helyességétől függenek.

### Ismert korlátok

- **Nyílt út végei:** az első és utolsó ~30 m görbülete egyoldalú ablakból jön, zajosabb. A CSV-ben a radius oszlop
  csak 1000 m alatt van kitöltve (efölött a görbület a becslés zaján belül van).
- **Datumok:** egy feldolgozásba ne keverj telefon (ellipszoid) és ESP32 (tengerszint) magasságot: a lassú
  sodródás levonása a különbséget átlagolná. Egy vevő, egy datum.
- **Oldaldőlés (banking):** IMU nélkül nem mérhető. A `leftExtentM`/`rightExtentM` a menetek tényleges kiterjedése
  a középvonaltól; a szélességet a szélső menetek adják (lásd lent).
- **Alapértékek:** a kapu határértékei (3 m / 6 m / 3,0) és a hullámhosszak (20 / 30 / 400 m) kezdőértékek;
  az első valódi 25 Hz-es felvételből kell hangolni (`ProcessingConfig`).
- **Több felvétel:** a felvételek sorában kijelölhetők, és egy térképpé vonhatók össze (ez adja a legjobb
  magasságot, mert a napi eltolások kiátlagolódnak). Szintetikusan: két nap 3,3 és 3,9 m hibája együtt 0,8 m.

### Lidar referencia importja

A „Lidar referencia" szakaszban pontokat lehet betölteni az út mentén: **CSV, GPX vagy GeoJSON**,
szélességgel, hosszúsággal és magassággal (méter, tengerszint felett). A formátumot a tartalom dönti el.

- **CSV:** vessző, pontosvessző vagy tabulátor; fejléccel (`lat`/`lon`/`ele`, `latitude`/`longitude`/`elevation`,
  `szelesseg`/`hosszusag`/`magassag`…) bármilyen oszlopsorrendben, fejléc nélkül szélesség, hosszúság, magasság
  (vagy egyértelműen hosszúság, szélesség). Pontosvesszős fájlban tizedesvessző is jó, ahogy a magyar táblázatkezelők írják.
- **GPX:** `trkpt`, `rtept`, `wpt` `<ele>` elemmel. **GeoJSON:** Point/LineString/MultiLineString/Feature(Collection),
  a magasság a harmadik koordináta.
- A magasság a pontok közti **szakasz mentén interpoláltan** adódik (10 %-os lejtőn a legközelebbi pont 1 m-t tévedne),
  30 m-nél messzebb az úttól nincs érték, így egy út referenciája nem ad magasságot egy másik útnak.
- A térkép-export az **legújabb, az utat lefedő** referenciát használja, és kiírja, mennyire tér el a magassága a
  vevőétől. 5 m fölött figyelmeztet: az két magassági datum (ellipszoid és tengerszint) valószínű különbsége.
- A referencia fájlként tárolódik az app mappájában (nincs adatbázis-változás), egy fájl egy referencia.
- Nincs raszteres (GeoTIFF/ASC) DEM-import: az formátum- és vetületkezelést kíván (Magyarországon gyakran EOV).
  Ha a lidar rasztert egy GIS-ben mintavételezed az útvonal mentén, az a fenti formátumok egyikében jó.

### Pályaszélesség: szélső menetek

Az Assetto Corsa-nak a pálya két széle kell, nem csak a középvonal. Minden felvételnek van **szerepe**: *Közép*,
*Bal szél* vagy *Jobb szél* (felvétel indítása előtt választható, a sorban a feliratra koppintva átállítható;
adatbázis 13-as verzió, a régi felvételek Közép).

- **Vezetés:** a külső kerekekkel a szélvonalon, felvételenként egy oldalt, ugyanabban az irányban, mint a
  középső menetek (a bal/jobb mindig a vezető szemszöge; az ellenkező irányban vezetett menet a másik oldalra
  számít, ezt a feldolgozó kezeli).
- **Középvonal:** csak a Közép menetekből készül. A szélső menetek más sugarú, eltolt pályák, és ha többen vannak,
  a medián a szélre ugrik: szintetikusan 3 középső és 5 bal + 1 jobb szélső menettel a vonal hibája 0,35 m, ha a
  szerepek meg vannak jelölve, és 3,04 m, ha nem.
- **Csak szélső menetek:** a vonal a két oldal konszenzusának közepe (a két szél kétmóduszú adat, a medián az
  egyiken ülne).
- **Szélesség:** az élek eltolása a kész vonaltól, robusztus konszenzussal és enyhe simítással (10 m), plusz fél
  autószélesség (`vehicleWidthM`, 1,8 m), mert az antenna ennyivel a szélvonalon belül fut. A `left_width_m` és
  `right_width_m` oszlop (és a térkép-export üzenete) csak ott ad értéket, ahol szélső menet volt; ha csak az egyik
  szél van meg, a másik üres, és az app szól.
- **Pontosság (szintetikus, 3+3 szélső menet, 8 m-ről 11 m-re táguló út):** bal 0,65 m, jobb 0,75 m, együtt 0,61 m
  RMS hiba; a kiszélesedést 3,9 m-nek méri a valódi 3,0 helyett. A hibát a menetenkénti vevőeltolás adja, ezért
  több szélső menet (és később RTK) jobb. Rossz oldalra megjelölt menet nem ad hamis szélességet, hanem üres értéket.

### Assetto Corsa felé: helyi méteres koordináták és a két szél vonala

A Blender és az AC-pályaépítő eszközök sík, méteres jelenetet várnak, nem szélességi/hosszúsági fokot. A térkép-export ezért
tartalmaz:

- **CSV:** `x_m`, `y_m` (méter kelet/észak az első állomástól), valamint `left_edge_x_m`, `left_edge_y_m`, `right_edge_x_m`,
  `right_edge_y_m` ugyanabban a keretben, üresen ott, ahol nem volt szélső menet. A bal/jobb a haladási irány szerint
  értendő; a bal oldali él és a jobb oldali él távolsága pontosan `left_width_m + right_width_m` (teszt védi).
- **GeoJSON:** a `centerline` mellett `left_edge` és `right_edge` LineString-ek (szakaszonként, ahol szélső menet volt), és
  a középvonal tulajdonságai között `origin_lat`/`origin_lon`, az első állomás helye.
- **Autó szélessége:** a felvétel-indító panelen állítható (alapérték 1,8 m, 0,1 m-es lépés), és megmarad. A szélső menet
  útvonala fél autószélességgel van a szélvonalon belül, ezért a szélesség ezt hozzáadja.
