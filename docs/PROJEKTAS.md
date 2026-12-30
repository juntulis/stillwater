# Projekto kontekstas

Vidinis aprašymas kūrėjams: sprendimai, sync formatas, kodo sandara, būsena. Naudotojams – `README.md` ir `README.lt.md`.

Atnaujinta 2026-12-29.

Žymėjimas: **[T]** patikrinta kode arba išmatuota, **[Š]** iš viešo šaltinio, **[S]** tik siūlymas, dar nenuspręsta.

## 1. Tikslas ir sprendimai

Asmeninis eksperimentinis projektas.

**Nuspręsta:**

1. Kuriame **savo** Android naršyklę pagal Zen. Tai nėra Sideraven forkas.
2. Iš Sideraven imame tik naudingas dalis, ne visą projektą.
3. **Pirmas ir svarbiausias tikslas: sinchronizuoti visus aktyvius tabus ir workspace'us** tarp kompiuterio Zen ir telefono, į abi puses.
4. Lygiagrečiai žiūrime, kuriuos Chromium greičio sprendimus galima perrašyti Gecko architektūrai, kad greitėtų ir Zen.
5. **Zen stiliaus GUI daromas prieš sync** (sprendimas 2026-12-26).
6. **Split View ir pilni nustatymai** – kaip Zen desktop (sprendimas 2026-12-26), po sync.

**Pirmai versijai nereikia:** Zen Mods, savo sync serverio.

## 2. Svarbiausios išvados

- Zen desktop kodo Android'ui tiesiogiai susibuildinti neišeis. Jo UI skirtas desktop Firefox, o Android sąsaja yra atskira Kotlin programa. Variklis tas pats Gecko. [T]
- Zen kompiuteryje **jau moka** dvikryptį aktyvių tabų sync, tik jis pagal nutylėjimą išjungtas. Zen pusės keisti nereikia. [T]
- Sideraven aktyvių tabų **pilnai nesinchronizuoja**: rodo kompiuterio tabus sąraše ir gali nusiųsti kopiją. Pilnai sinchronizuoja tik workspace'us, aplankus, prisegtus tabus ir Essentials. [T]
- Todėl didžiausias mūsų pačių darbas yra aktyvių tabų sync Android pusėje. Šifravimą, prisijungimą ir formatą galima paimti gatavus.

## 3. Zen workspace sync formatas [T]

Tikrinta `zen-browser/desktop` commit `77ebce8` (2026-12-24, Zen 1.28b, Firefox 162.0.2).

| Kas | Reikšmė |
|---|---|
| Kodas | `src/zen/sync/`: `ZenSpacesSync`, `ZenSpacesSyncModel`, `ZenSpacesSyncApplier` (`.sys.mjs`) |
| Firefox Sync kolekcija | `spaces` |
| Formato versija | 3 |
| Įrašo forma | `{ id, kind, data }`, užšifruota kaip kiti Firefox Sync įrašai |
| Workspace sync įjungimas | `services.sync.engine.spaces` = `true` |
| Aktyvių tabų įjungimas | `zen.spaces-sync.normal-tabs` = `true` |

| `kind` | Svarbiausi laukai |
|---|---|
| `space` | `uuid`, `name`, `icon`, `theme`, `containerGuid`, `children` |
| `tab` | `tabId`, `url`, `title`, `icon`, `containerGuid`, `essential`, `pinned`, `workspaceUuid`, `folderId`, `staticLabel`, `hasStaticIcon`, `defaultContainer` |
| `folder` | `folderId`, `name`, `icon`, `workspaceUuid`, `parentFolderId`, `live`, `children` |
| `split` | `splitId`, `gridType`, `pinned`, `tabs`, `workspaceUuid`, `folderId` |
| `container` | `guid`, `name`, `icon`, `color` |
| `layout` | `spaces` (eilės tvarka), `essentials` pagal konteinerį; įrašo id visada `layout` |

Aktyvus (neprisegtas) tabas yra `tab` įrašas su `pinned: false`. Jei `pinned` nėra, Zen jį laiko prisegtu.

### Kaip Zen elgiasi su aktyviais tabais

- Gavęs naują įrašą sukuria tabą fone, neužkrautą, reikiamame workspace.
- Jei tabas kompiuteryje **neužkrautas**, naujas URL jame pakeičiamas.
- Jei tabas kompiuteryje **užkrautas**, URL nuotoliniu būdu nepakeičiamas. Tame pačiame tabe naršant abiejuose įrenginiuose bus konfliktų.
- Ištrynimo įrašas uždaro tabą, taip pat ir Essentials.
- Sinchronizuojamas URL, pavadinimas ir vieta. Naršymo istorija tabo viduje, slinkties vieta ir formų duomenys nesinchronizuojami.

## 4. Pirmas etapas: aktyvių tabų ir workspace'ų sync

### Ką turi mokėti

| Veiksmas telefone | Ką siųsti |
|---|---|
| Naujas tabas | Naują `tab` įrašą su `pinned: false` ir jo id į `space.children` |
| Naršymas tabe | Atnaujintą `url` ir `title`, su uždelsimu, ne kiekvieną paspaudimą |
| Tabo uždarymas | Ištrynimo įrašą ir id pašalinimą iš `children` |
| Perkėlimas į kitą workspace | Pakeistą `workspaceUuid` ir abiejų `space` įrašų `children` |
| Tabo prisegimas | `pinned: true` |
| Naujas ar pervadintas workspace | `space` įrašą, naujam dar ir `layout` |

Tas pats turi veikti ir atgal, iš kompiuterio į telefoną.

### Saugumo taisyklės (privalomos)

1. Aktyvius tabus rašyti tik tada, kai kompiuteryje įjungtas `zen.spaces-sync.normal-tabs`. Jis matomas `prefs` kolekcijoje.
2. Prieš rašant patikrinti `spaces` versiją `meta/global`. Jei didesnė nei 3, tik skaityti.
3. Prieš rašant nuskaityti visą kolekciją. Jei bent dalis nenuskaityta ar neiššifruota, nieko netrinti.
4. Rašyti su sąlyga (`X-If-Unmodified-Since`). Gavus konfliktą, perskaityti iš naujo.
5. Nepažįstamus laukus grąžinti nepakeistus.
6. Tuščias tabų sąrašas programos starto metu nėra ištrynimas. Siųsti trynimus tik po to, kai programa pilnai atkūrė sesiją.
7. Android'ui iškrovus tabą iš atminties, jo nelaikyti uždarytu.
8. Privačių tabų niekada nesinchronizuoti.
9. Pirmą kartą prisijungus klausti: sujungti, imti iš kompiuterio ar palikti atskirai.

### Etapai [S]

1. **Tik skaitymas.** Prisijungti, iššifruoti ir parodyti visus workspace'us bei tabus. Nieko nerašyti.
2. **Naujas tabas** iš telefono atsiranda kompiuteryje.
3. **Naršymas, uždarymas, perkėlimas.**
4. **Workspace'ų kūrimas ir keitimas.**
5. **Darbas be interneto ir konfliktai.**

UI padarytas anksčiau, žr. `PLANAS.md` 1b etapą.

Pastaba: Firefox Sync nėra momentinis. Atnaujinama kas tam tikrą laiką ir po pakeitimų, tad kelių minučių vėlavimas normalus.

## 5. Ką imti iš kitų projektų

### Sideraven [T]

https://github.com/Dweep4269/sideraven, tikrinta v1.4.1 (2026-12-20). Licencija MPL-2.0. Sync kodas: `app/src/main/java/pt/dweep/sideraven/sync/`.

| Failai | Ką daro | Verdiktas |
|---|---|---|
| `RecordCrypto`, `Hawk` | Šifravimas ir užklausų pasirašymas | **Imti**, nuo Sideraven UI nepriklauso |
| `SyncStorage`, `ZenRecords`, `ZenBlobs` | Sync serverio užklausos, įrašų skaitymas, ikonos | **Imti** |
| `ZenConnection` | Prisijungimas, raktai, versijos tikrinimas | **Imti**, reikia tik Mozillos logger |
| `SyncBase`, `ZenMerge` | Paskutinė žinoma būsena ir sujungimas | Imti ir pritaikyti |
| `zen-contract` testai | Formato pavyzdžiai ir laukiami rezultatai | **Imti būtinai** |
| `ZenProjection`, `ZenOutbound` | Vertimas tarp Zen ir Sideraven duomenų | Tik pavyzdys, perrašyti savo modeliui |
| `ZenSync`, `ZenSyncRunner` | Sync eiga ir dažnis | Tik pavyzdys, surišta su Sideraven modeliu |

Originalus aprašymas čia nutrūko. Pilnas failų sąrašas ir žinomos Sideraven klaidos: `PLANAS.md`, 1 skyrius.

## 6. Kodas

```
sync/   grynas Kotlin/JVM modulis be Android: šifravimas, serveris, įrašai, sujungimas
app/    Android programa: Jetpack Compose sąsaja virš GeckoView
        model/      kas atidaryta: erdvės, Essentials, aplankai, skirtukai; išsaugojimas
        theme/      Zen temų spalvos, tekstūros ir parinkiklio taisyklės
        pages/      gyvi Gecko puslapiai, svetainių ikonos, dialogai, atsisiuntimai, plėtiniai
        settings/   nustatymų reikšmės; numatytosios – kaip Zen
        search/     paieškos sistemos ir jų pasiūlymai
        sync/       Mozilla paskyra, kompiuterio duomenų paėmimas ir sujungimas su telefono būsena
        ui/         ekranas, šoninė juosta, vilkimas, adreso langas, Split View
        ui/settings/ nustatymų langas, po failą skyriui
        Browser.kt  sujungia visa tai; vienas visam procesui
```

Kaip tai veikia:

- **Būsena** (`BrowserState`) nekintama, keičiama grynomis funkcijomis. Kur yra skirtukas, pasako tik sąrašas, kuriame yra jo ID.
- **Uždarytas** yra tik tas skirtukas, kurį pašalino `Browser.update`. Android iškrautas puslapis lieka sąraše ir atsidaro iš naujo.
- **Puslapis** yra atskiras paviršius po Compose langu, todėl fonas piešiamas aplink jį su iškirpta užapvalinta skyle.
- **Nuo 600 dp pločio** (išlankstytas telefonas) šoninė juosta stovi šalia puslapio, siauriau – išslenka virš jo.
- **Dvi kalbos** (`Texts.kt`): tekstas rašomas ten, kur naudojamas – `tr("English", "Lietuviškai")`, skaičiai su daiktavardžiu – `counted(…)`. Lietuviškai rodoma, kai tokia telefono (ar Android nustatymuose šiai programai parinkta) kalba, visiems kitiems – angliškai. Kalba gali pasikeisti programai veikiant, todėl teksto negalima laikyti `val` lauke, tik `get()` ar funkcijoje. `pages/` dialogų tekstai – `values/strings_pages.xml` (anglų) ir `values-lt/`. Privatumo aprašas – `legal/privacy.md` ir `privacy.lt.md`, abu keičiami kartu. Daugiau kalbų neplanuojama (sprendimas 2026-12-29).
- **Kompiuterio versija** (`Tab.desktop`, `Page.showDesktop`) – mygtukas adreso juostoje šalia plėtinių (rodo esamą versiją: telefonas – mobili, ekranas – kompiuterio, ši dar ir paryškinta) ir jungiklis skirtuko meniu. Kai adresui liktų per mažai vietos, mygtukas dingsta, meniu lieka. Perjungus telefonas trumpai suvibruoja (tik mygtukas), o puslapio apačioje 3 s matyti, į kurią versiją perjungta: daug svetainių abiem atvejais atrodo beveik vienodai. Svetainei prisistatoma kaip kompiuterio Firefox ir puslapis rodomas kompiuterio pločiu; iš `m.` adreso pereinama į įprastą. Įsimenama skirtukui, naujas skirtukas iš jo nuorodos ją paveldi; į kompiuterį nesiunčiama.
- **Juostos ištraukimas braukiant per puslapį** (`ui/SidebarPull.kt`, `ui/PageView.kt`) – bet kurioje puslapio vietoje, ne nuo krašto: ten Android „Atgal“. Prieš atiduodant judesį juostai klausiama dviejų: Gecko (ar pats puslapis slenka į šoną, ar elementas piršto judesį tvarko pats) ir įtaisyto plėtinio `assets/swipes` (ar po pirštu yra kas dar slenka į šoną: Gecko to nepasako; pakeitus jį, būtina pakelti versiją manifeste). Jei plėtinys neatsako per 250 ms (klaidos puslapis, `about:`), pakanka Gecko. Paleidus stabtelėjusį pirštą, juostai atsidaryti užtenka 15 % jos pločio (traukiant už adreso juostos – pusės): braukimas per puslapį ketinimą jau parodė. Kol langas dar tuščias (pirma sekundė po paleidimo), judesys neveikia. Išjungiama „Išvaizdoje“. Atgal ji uždaroma braukiant per ją pačią (`SidebarPush`): prie adreso, Essentials ir erdvių ikonų – visada, skirtukų sąraše – tik kai ta kryptimi nebėra kitos erdvės, nes kitaip braukimas perjungia erdvę, kaip Zen.
- **Essential užmigdymas patraukus žemyn** (`ui/SleepPull.kt`) – ikona leidžiasi paskui pirštą, iš viršaus atslenka mėnulis; jam atsistojus į vietą telefonas suvibruoja ir paleidus puslapis iškraunamas. Mažas brūkšnelis plytelės apačioje rodo, kad puslapis įkeltas ir jį galima patraukti. Adresas lieka tas pats, į pradinį grąžina tik meniu „Grąžinti ir užmigdyti“. Užmigdžius ekrane esantį, rodomas paskiausiai naudotas dar įkeltas skirtukas, kad migdant kelis iš eilės jie nebūtų vėl pažadinti; padalyta plytelė užmiega visa. Suskleistoje ikonų juostoje šito nėra: ten Essentials patys slenka aukštyn ir žemyn.
- **Split View** (`model/Split.kt`, `ui/SplitPanes.kt`) – kaip Zen: iki 4 skirtukų greta, vienas po kitu ar tinkleliu. Dydžiai keičiami tempiant tarpą, skydelis perkeliamas tempiant jo rankenėlę, skirtukas pridedamas per jo meniu arba užtempus jį ant puslapio. Šoninėje juostoje tai vienas elementas. Siaurame ekrane skydeliai rodomi vienas po kitu, žemame – greta; pats išdėstymas dėl to nepasikeičia.
- **Nustatymai** – kaip Zen lange, bet rodoma tik tai, kas telefone ką nors keičia. Naujas skyrius: failas `ui/settings/<Vardas>Pane.kt` su kortelėmis (`Cards.…`) ir eilutė `SettingsPane` sąraše; į nustatymų paiešką jis patenka pats. Reikšmės – `settings/`, ką jos keičia variklyje – `pages/Engine.kt`.
- **Išdėstymai** (`ui/ScreenLayout.kt`) – kaip Zen: viena juosta, kelios juostos (adresas virš puslapio) arba suskleista ikonų juosta; šoninę juostą ir adreso juostą galima slėpti atskirai. Kas kur telpa pagal ekrano plotį, nusprendžia viena funkcija `screenLayout`.
- **Glance ir Little Zen** (`model/Peek.kt`, `ui/Glance.kt`) – puslapis kortelėje virš kito, kuris **dar nėra skirtukas**: nei būsenoje, nei diske, nei sync jo nėra, kol naudotojas nepaspaudžia „Atidaryti“. Kol kortelė atidaryta, naudojamas puslapis yra `browser.peekPage`, ne `browser.page`. Glance atsidaro iš nuorodos meniu ir iš prisegto skirtuko einant į kitą svetainę (tai pastebi įtaisytas plėtinys `assets/links`: pakeitus jį, būtina pakelti versiją jo manifeste).
- **Svetainės langelis** (`ui/SiteSheet.kt`, `pages/Connection.kt`) – atsidaro paspaudus spyną prie adreso (adreso juostoje, šoninėje juostoje ir kortelėje): ryšys, sertifikatas, apsauga nuo sekimo, duoti leidimai. Kai Gecko svetainės dėl blogo sertifikato neatidaro, paties sertifikato programai neperduoda (`GeckoSession` klaidoje jis visada `null`), todėl rodoma tik priežastis.
- **Nuorodų taisyklės** (`model/Routing.kt`) – kurioje erdvėje atidaryti adresą, kaip Zen „Space Routing“. Blogą naudotojo reguliariąją išraišką nutraukia 300 ms riba. Adresas naujoje vietoje atidaromas iš naujo, todėl siunčiama forma (POST) ir ryšys su ją atidariusiu puslapiu (`window.opener`) neišlieka.
- **Atsisiuntimai** (`pages/Downloads.kt`, `DownloadService`) – siunčia pats Gecko su puslapio slapukais, failas rašomas į telefono Atsisiuntimus arba pasirinktą aplanką; kol siunčiama, programą gyvą laiko pranešimas su eiga. Konteinerio skirtuke nuorodos ilgu paspaudimu atsisiųsti negalima: Gecko jos siųstų su ne to konteinerio slapukais.
- **Vaizdas vaizde** (`pages/FloatingVideo.kt`, `VideoActivity`, `ui/SmallWindow.kt`) – kaip Firefox: vaizdo įrašas lieka savo puslapyje, o mažas langas rodo jo kopiją.
- **Plėtiniai** (`pages/Extensions.kt`) – Gecko WebExtensions iš `addons.mozilla.org`. Reklamų blokavimas – uBlock Origin, kaip siūlo ir Zen. `moz-extension://` skirtukai į kompiuterį nesiunčiami. Atnaujina pati programa kartą per parą: GeckoView to nedaro.
- **Adreso laukas** (`AddressInput`) pirma bando suprasti adresą, tik tada ieško. Ar galūnė tikra, tikrina pagal IANA sąrašą `domain-endings.txt` (iš `data.iana.org/TLD/tlds-alpha-by-domain.txt`; atnaujinamas pakeitus failą).
- **Kai Android sustabdo puslapio procesą** (`pages/Page.kt` `lost`, `revive`, `pages/Pages.kt` `killed`, `crashed`) – fone Android dėl atminties sustabdo puslapių ir piešimo procesus, o pati programa lieka. Gecko tada uždaro sesiją ir paleidžia vaizdo paviršių; atidaryta iš naujo ji jo negauna, todėl puslapis užsikrautų, bet liktų nematomas. Dėl to sesija ekranui atiduodama iš naujo (`showIn`). Ar puslapį sustabdė Android, ar jis lūžo, Gecko nepasako: jei per 30 s nuo atgaivinimo, naudotojui niekur neišėjus, jis dingsta vėl, rodomas pranešimas, o ne kraunama be galo.
- **Adreso užbaigimas** (`ui/AddressCompletion.kt`, `ui/SavedPages.kt`) – kaip Firefox: „del“ tampa „delfi.lt/“, po „/“ užbaigiama po vieną kelio dalį. Siūloma tai, kas dažnai ir neseniai lankyta telefone ar kompiuteryje arba yra žymėse. Likutis tik piešiamas lauke, kol naudotojas jo nepriima („Enter“, bakstelėjimas, →): klaviatūra kitaip pasimestų. Pirmas trynimas nuima tik likutį.
- **Telefono istorija** (`search/PhoneHistory.kt`) – iki 5000 puslapių, lieka tik telefone. Glance ir Little Zen puslapiai neįrašomi, kol netampa skirtuku. Išjungti ir ištrinti: Privatumas → Istorija.
- **Nuorodos iš kitų programų** (`Incoming`) atsidaro Little Zen kortelėje arba, jei naudotojas taip pasirinko, naujame skirtuke; „Atgal“ jį uždaro ir grąžina į tą programą. Atidaromi tik `http` ir `https` adresai.
- **Svetainių leidimai** (`pages/Permissions.kt`, `Asking.kt`) – vieta, kamera, mikrofonas, vietinis tinklas, kitos svetainės slapukai. Pirma sutinka naudotojas, tik tada klausia Android. Vietą ir vietinį tinklą Gecko įsimena, dėl kameros ir mikrofono klausiama kaskart. Įterptos svetainės atsakymas dėl tinklo neįsimenamas: Gecko jį priskirtų pagrindinei svetainei. Ko neleista, valandą nebeklausiama, kol naudotojas pats neperkrauna puslapio (kaip Firefox). Peržiūrėti ir pamiršti: Privatumas → Leidimai.

Kaip veikia sync:

- **Prisijungimas** (`MozillaAccount`) – Mozillos biblioteka `fxaclient`, tos pačios versijos kaip Gecko. Slaptažodis vedamas Mozillos puslapyje, programa jo nemato. Prisijungus vien per Google Sync raktų nėra: paskyrai reikia Mozilla slaptažodžio. Paskyros įrenginių sąraše atsiranda „Stillwater telefone“ (prisijungusiems anksčiau – „Zen telefone“, kol neprisijungs iš naujo). Prisijungimo ID – Mozillos bandomosios programos: savo neturime, Mozilla gali jį išjungti, tada keičiama viena eilutė (`CLIENT_ID`). Paskyros raktai telefone laikomi užšifruoti (`SecretFile`), atsarginės kopijos išjungtos.
- **Paėmimas** (`ComputerSync`, `ZenWatch`) – kol programa ekrane, kas ~20 s viena maža užklausa klausia, ar kas pasikeitė; skaitoma tik tai, kas pasikeitė.
- **Sujungimas** (`ComputerMerge`) – lygina, ką telefonas jau buvo paėmęs (`computer.json`), su tuo, kas serveryje dabar, ir pritaiko tik kompiuterio pakeitimus. Pakeitus abiejose pusėse, laimi kompiuteris. Telefone dingsta tik tai, kas serveryje pažymėta ištrinta ir anksčiau buvo atėję iš kompiuterio; tuščias atsakymas nieko netrina. Ekrane esantis ar grojantis skirtukas nekeičiamas, pasiveja vėliau.
- **Essentials** – kiekviena erdvė rodo tik savo konteinerio Essentials, kaip Zen.
- **Siuntimas** (`PhoneChanges`) – **išjungtas, kol jo neįjungia pats naudotojas** nustatymuose; prieš tai parodoma, kas kompiuteryje užsidarys, atsidarys ir pasikeis. Siunčiami skirtukai: uždaryti, nauji, perkelti, prisegti, pervadinti ir nuėję kitur; ne erdvės ir ne aplankai.
  - Trinama tik tai, ką naudotojas pats uždarė (`BrowserState.closed`). Kas dingo kartu su telefone ištrinta erdve, tik paslepiama (`hidden`), kompiuteryje lieka.
  - Siunčiamas tik adresas, į kurį nuėjo naudotojas (`Tab.unsent`), ne automatinis nukreipimas, pvz. į prisijungimą.
  - `ZenView.takes` – paskutinė apsauga prieš serverį (saugumo taisyklės 1–5). Rašoma po ne daugiau kaip 20 įrašų, tarp jų pasižiūrint, ar niekas nepasikeitė.
  - Prieš pirmą rašymą telefone išsaugoma kopija, kas buvo kompiuteryje (`computer-before.json`).
  - Kompiuteris pakeitimus pasiima pats: kai paskyroje daugiau nei vienas Sync įrenginys – maždaug kas 10 min., paspaudus „Sync Now“ – iškart. Todėl įjungus siuntimą telefonas įsirašo į Sync įrenginių sąrašą (`clients`).
- **Split View** – iš kompiuterio atėjusios grupės rodomos kaip grupės. Į kompiuterį jos siunčiamos tik įjungus atskirą jungiklį „Siųsti ir Split View“ (numatytasis – išjungtas). Skydelių dydžiai ir vieta lieka kiekvienur savi: Zen jų nesinchronizuoja.
- **Slaptažodžiai, žymės ir istorija** (`SavedData`, `Saved`) – tik skaitomi iš tos pačios paskyros, kiekvienas įjungiamas ir išjungiamas atskirai Sync lange. Kaip ir kompiuteryje, viskas ateina prisijungus iš karto. Telefone laikomi užšifruoti (`SecretFile`), o išjungus ar atsijungus ištrinami. Prisijungimas siūlomas tik toje pačioje svetainėje. Kai tinka vienas, naršyklė jį įrašo pati; išjungus „Užpildyti prisijungimus“ – tik pasirinkus.
- **Konteineriai** (`model/Container.kt`) – ateina iš kompiuterio, telefone tik naudojami. Kiekvieno slapukai ir leidimai atskiri (Gecko `contextId` = konteinerio `guid`). Naujas skirtukas gauna savo erdvės konteinerį, nuoroda iš puslapio – to puslapio. Skirtukas kompiuteriui nežinomame konteineryje nesiunčiamas: Zen jo nepriimtų.

Reikia JDK 21 ir Android SDK su platforma `android-37.2`; SDK kelias – `local.properties` (`sdk.dir=…`, į git nededamas).

| Komanda | Ką daro |
|---|---|
| `./gradlew :sync:test` | Sync testai kompiuteryje, prieš netikrą serverį |
| `./gradlew :app:testDebugUnitTest :app:lintDebug` | Programos testai ir lint |
| `./gradlew :app:assembleDebug` | APK: `app/build/outputs/apk/debug/app-debug.apk` |
| `./gradlew :app:assembleRelease` | Platinama versija, nepasirašyta: `app/build/outputs/apk/release/app-release-unsigned.apk`. Ją pasirašo pats savininkas |

Programos vardas – „Stillwater“, platinimo ID – `app.stillwater.browser`. Kūrimo (debug) versijos ID lieka `dev.zenmobile.browser`, kad telefone išliktų jos duomenys. Kodo paketai kol kas irgi `dev.zenmobile`.

**Licencijos.** Pilnas sąrašas – `legal/licenses.md`; pridėjus svetimą kodą ar biblioteką, jį būtina papildyti. Iš Sideraven paimti `sync/` failai lieka MPL-2.0 (antraštės failuose), `sync/src/test/resources/zen-contract/` – iš Z-Sync, MIT. Erdvių ikonos `app/src/main/res/raw/zen_icons.txt` – Ionicons, MIT. Kitos Zen sąsajos ikonos yra komercinės (nucleo), todėl nenaudojamos: mūsų nupieštos pačių. Programos ikona sava (sprendimas 2026-12-29): pusė žiedų virš trijų vandens linijų. Ji sąmoningai primena Zen, bet oficialus Zen ženklas nenaudojamas.

## Būsena

Darbo planas: `PLANAS.md`.

- **1 etapas (karkasas) – baigtas 2026-12-26.** `sync/` skaito ir skaičiuoja sujungimą, `app/` atidaro puslapį (patikrinta sulankstomame telefone, Android 37).
- **1b etapas (Zen stiliaus GUI) – kodas parašytas 2026-12-26**, 138 testai (kartu su `sync/`) ir lint be klaidų, peržiūrėta Copilot. Patikrinta išlankstytame telefone: erdvės, temos, aplankai, meniu, puslapių dialogai, pilnas ekranas, klaidų puslapiai, puslapio atidaryti langai, istorija po programos atnaujinimo, paslėpta šoninė juosta po paleidimo iš naujo, Android padalintas ekranas (siauras išdėstymas). **Dar nepatikrinta:** sulankstytas ekranas, skirtuko tempimas pirštu į aplanką ar Essentials, prisegimas per meniu, erdvės pervadinimas ir trynimas su „Atšaukti“. Kol kas nėra: privačių skirtukų, svetainių pranešimų. Gecko trūkumai, kurių programa nepataiso: `<datalist>` pasiūlymų nerodo pats GeckoView (Mozilla klaida 1535985); datos ir laiko lauko langas neatsidaro paspaudus jo ikoną, tik patį lauką (`datetimebox.js` Android'e tą patį paspaudimą apdoroja du kartus: atidaro ir iškart uždaro; tikrinta 2026-12-26, `main` šakoje irgi).
- **2 etapas (sync, tik skaitymas) – veikia tikroje paskyroje nuo 2026-12-26:** erdvės, skirtukai, aplankai ir Essentials pagal erdvę. **Dar nepatikrinta:** atsijungimas.
- **3–4 etapai (naujas skirtukas, naršymas, uždarymas, perkėlimas) – siuntimas tikroje paskyroje įjungtas 2026-12-27**, telefone atidarytas skirtukas kompiuteryje atsirado. **Dar nepatikrinta kompiuteryje:** uždarymas, naršymas, perkėlimas, prisegimas.
- **Split View – kodas ir sync parašyti 2026-12-27**, peržiūrėta nepriklausomo agento (Copilot tuo metu neveikė). Išlankstytame telefone patikrinta: du skydeliai, dydžio keitimas, aktyvaus skydelio perjungimas, skydelio meniu, viena eilutė šoninėje juostoje, išardymas; 2026-12-29 – 3 ir 4 skydeliai, tempimas iš juostos, abi ribos, „Atskirti“. **Dar nepatikrinta** telefone: sulankstytas ekranas; grupių siuntimas į kompiuterį neįjungtas.
- **Nustatymai kaip Zen desktop, numatytoji naršyklė, nuorodos iš kitų programų, svetainių leidimai, Sync slaptažodžiai, žymės ir istorija – kodas parašytas 2026-12-27**, peržiūrėta nepriklausomų agentų. Telefone patikrinta, kad skyriai ir paieška atsidaro ir rodomi teisingai. **Dar nepatikrinta** telefone: ar pakeitus nustatymą matyti skirtumas, nuorodos iš kitų programų, leidimų klausimai. Slaptažodžiai, žymės ir istorija tikroje paskyroje atėjo, prisijungimo forma užsipildė (2026-12-29).
- **Konteineriai – kodas parašytas 2026-12-27**, peržiūrėta nepriklausomo agento. **Dar nepatikrinta** telefone.
- **Kol skirtukas telefone yra ekrane, jo adreso kompiuteris nekeičia:** kompiuterio pakeitimas pritaikomas, kai skirtukas atsilaisvina (perjungus kitą ar išardžius Split View). Tada puslapis pasikeičia „pats“ – taip ir numatyta.
- **Puslapių vertimas – kodas parašytas 2026-12-27:** verčia pats Gecko telefone (`pages/Translation` – vienas puslapis, `pages/Translations` – kalbos, taisyklės ir kalbų failai). Nepriklausoma peržiūra (2026-12-27) rado 2 vidutines ir 6 smulkias klaidas, visos ištaisytos su testais. Telefone patikrinta: siūlymas, vertimas, „Rodyti originalą“. **Dar nepatikrinta** telefone: peržiūros pataisymai, kalbos keitimas, „visada“ / „niekada“, klaida be interneto, kalbų failų atsisiuntimas ir trynimas.
- **Trūkę Zen nustatymai – kodas parašytas 2026-12-29:** trys išdėstymai ir kompaktinis režimas, atsisiuntimai, vaizdas vaizde, Glance, Little Zen, nuorodų taisyklės, pasirinktinė apsauga ir jos išimtys, duomenų trynimas uždarius, slaptažodžių sąrašas, plėtiniai su uBlock Origin, adreso užbaigimas ir telefono istorija. Iš viso 607 testai (499 programos ir 108 `sync/`), lint be klaidų. Atsisiuntimų kodas nepriklausomai peržiūrėtas: iš 7 radinių 5 ištaisyti, 2 palikti kaip apribojimai (nutrūkęs suspaustas failas gali atrodyti atsiųstas iki galo; „Atsisiųsti nuorodą“ nepastebi `http:` tarpinio peradresavimo ir gali siųsti svetainės slapukus). Telefone siaurame ekrane visi nustatymų skyriai atsidaro ir rodomi tvarkingai (ar kiekvienas jungiklis veikia, dar netikrinta); veikia Little Zen, Glance, vaizdas vaizde, uBlock Origin, adreso užbaigimas ir atsisiuntimai (eiga, „Atšaukti“, „Bandyti dar kartą“, nutrūkimas uždarius programą). Plėtinių, Glance, taisyklių ir išdėstymų kodas nepriklausomai peržiūrėtas, radiniai ištaisyti. Plačiame ekrane patikrinti visi trys išdėstymai, kompaktiniai režimai, juosta dešinėje ir nustatymai; ką rado (skirtukų sąrašas neprasislinko iki atidaryto, suskleistoje juostoje Essentials užėmė per daug vietos), pataisyta ir patikrinta emuliatoriuje, kaip ir šviesi tema bei sulankstymas veikiant (Split View iš gretimų tampa vienas virš kito ir atgal). **Dar nepatikrinta:** atsisiuntimai be interneto ir į pasirinktą aplanką.
- **Juostos ištraukimas braukiant per puslapį – 2026-12-29.** Emuliatoriuose (paprastas ir sulankstomas) patikrinta: paprastas tekstas, nuorodos, mygtukai, rėmeliai, klaidos puslapis, Split View, juosta dešinėje, išjungtas nustatymas; judesį sau pasilieka paslinktos karuselės, žemėlapiai, `touch-action` karuselės, slankikliai, vaizdo įrašo valdikliai ir teksto žymėjimo rankenėlės. **Dar nepatikrinta:** tikras pirštas telefone, priartintas puslapis.
- **Kompiuterio versijos mygtukas adreso juostoje ir juostos uždarymas braukiant – 2026-12-29.** Emuliatoriuje patikrinta: juosta kairėje ir dešinėje, trys erdvės, siauras (360 dp) ir platus ekranas, prišvartuota ir paslėpta juosta, tempimas palaikius skirtukų sąraše ir tarp Essentials; telefone – pasirašyta 0.1.1 (viena erdvė).
- **Pranešimas perjungus versiją (0.1.2) – 2026-12-29.** Emuliatoriuje patikrinta: pranešimas į abi puses, iš adreso ir šoninės juostos, greitai paspaudus kelis kartus, trukmė, vibracija; telefone – pasirašyta 0.1.2, pranešimas ir mygtukas.
- **Svetainės langelis (0.1.3) – 2026-12-29.** Emuliatoriuje patikrinta: saugi, nešifruota, blogo sertifikato ir neegzistuojanti svetainė, ėjimas tarp jų pirmyn ir atgal, sertifikato duomenys, apsaugos jungiklis, vietos leidimas ir jo pamiršimas, kortelė, šoninė juosta, siauras (360 dp) ir platus ekranas, abi kalbos, šviesi ir tamsi tema; telefone – pasirašyta 0.1.3, saugi svetainė. **Dar nepatikrinta:** konteinerio skirtukas; iš dalies saugus ryšys (tik testuose).
- **Essential užmigdymas patraukus žemyn (0.1.3) – 2026-12-30.** 633 testai (525 programos ir 108 `sync/`), lint be klaidų. Emuliatoriuje patikrinta: lėtas traukimas, brūkštelėjimas, per mažai patraukus ir persigalvojus grįžta, ekrane esantis Essential, trys iš eilės, padalyta plytelė, adresas pažadinus, palaikymas (meniu ir tempimas), juostos uždarymas braukiant per plyteles, siauras ir platus ekranas, suskleista juosta, šviesi ir tamsi tema; telefone – pasirašyta 0.1.3, vienas Essential. **Dar nepatikrinta** telefone: vibracija, padalyta plytelė.
- **Tuščias (pilkas) puslapis grįžus į programą (0.1.4) – 2026-12-30.** Emuliatoriuje pakartota ir ištaisyta: puslapio, piešimo ar abu procesai sustabdyti fone ir ekrane, žinia apie tai atėjusi jau grįžus (taip nutinka, kai Android programą užšaldo), puslapio lūžis vieną ir kelis kartus iš eilės, Split View, Glance, šviesi ir tamsi tema, rašymas ir slinkimas po grįžimo. 633 testai (525 programos ir 108 `sync/`), lint be klaidų; peržiūrėta nepriklausomo agento. Žinoma riba: lūžus puslapiui ir iškart įvedus naują adresą, dingsta skirtuko „Atgal“ istorija. Kartojant: `am freeze` tuoj po išėjimo užmuša pačią programą, todėl ją stabdyti `kill -STOP`. Telefone 0.1.4 įdiegta ant 0.1.3: skirtukai liko, puslapis įsikelia, trumpam išėjus ir grįžus – vietoje. **Dar nepatikrinta** telefone: grįžimas po to, kai Android pats sustabdo puslapio procesą.
- **Anglų kalba ir „Kompiuterio versija“ – 2026-12-29**, 612 testų (504 programos ir 108 `sync/`), lint be klaidų, peržiūrėta nepriklausomo agento, radiniai ištaisyti. **Dar nepatikrinta** telefone.
- **README vaizdai** (`docs/screenshots/en`, `lt`) daryti Android emuliatoriuose (Pixel 9 ir Pixel 9 Pro Fold dydžio) su išgalvotais skirtukais, ne tikrame telefone; kiekviena kalba turi tą patį rinkinį. Nuotraukų autoriai – `screenshots/CREDITS.md`.
- **Dabar:** patikra telefone, tada erdvių bei aplankų keitimas.
