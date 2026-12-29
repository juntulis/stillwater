# Darbo planas

Sudaryta 2026-12-25. Tikslas ir sprendimai – `PROJEKTAS.md`, privalomos taisyklės – `CLAUDE.md`.
Žymėjimas: **[T]** patikrinta kode, **[S]** siūlymas, **[?]** dar reikia patikrinti gyvai.

## 1. Kas paaiškėjo tikrinant kodą

Tikrinta: Zen `77ebce8`, Zen `1.27.1b` (įdiegta kompiuteryje), Sideraven `v1.4.1`, Mozilla Maven.

1. **Įdiegtas Zen tinka.** Kompiuteryje yra 1.27.1b, ne 1.28b, bet sync kodas (`src/zen/sync`) ir jo nustatymai identiški. Atnaujinti nebūtina. [T]
2. **Naršymas tame pačiame tabe – sunkiausia vieta.** Jei tabas kompiuteryje užkrautas, Zen gautą URL ne tik ignoruoja, bet ir **nusiunčia atgal savo seną URL**. Jei telefonas darys tą patį, įrenginiai be galo perrašinės vienas kitą. Todėl reikia aiškios taisyklės (žr. 3 skyrių). [T]
3. **Naujam tabui užtenka vieno įrašo.** Zen tabą padeda pagal `workspaceUuid` ir pats atnaujina `space.children`. README siūlo rašyti ir `space`; be to rašome mažiau ir rečiau konfliktuojame. Tas pats uždarant ir perkeliant. [T kode, ? gyvai]
4. **Konteineris privalo sutapti.** Jei `containerGuid` kompiuteriui nežinomas, Zen įrašo nepritaiko. Naujas tabas paveldi workspace'o `containerGuid`. [T]
5. **Workspace'o ištrynimą Zen patvirtina langu kompiuteryje.** Atsakius „Ne“, workspace'as grįžta į serverį. [T]
6. **Leidimą rašyti matome tik jei kompiuteryje sinchronizuojami ir nustatymai** (Firefox Sync „Settings“). Jei `normal-tabs` nerandamas arba `null`, laikome išjungtu. [T]
7. **Pagrindas paruoštas.** Mozilla publikuoja GeckoView ir Android Components; versija `162.0.2` atitinka Zen 1.28b variklį. Firefox kompiliuoti nereikia, tad turėtų užtekti Windows be WSL. [T bibliotekos, ? build'as]

### Sideraven klaidos, kurių nekopijuoti [T]

- `readAll` po 50 puslapių arba pasikartojus `offset` grąžina **dalinį** sąrašą kaip pilną. Pas mus tai turi būti klaida (3 taisyklė).
- Nauji įrašai rašomi be `X-If-Unmodified-Since`. Pas mus – su `0`, t. y. „sukurti tik jei nėra“ (4 taisyklė).
- Neiššifruoti įrašai nesustabdo trynimų (3 taisyklė).
- Konfliktas sprendžiamas lyginant telefono ir serverio laikrodžius. Jei telefono laikrodis skuba, jis visada laimi.
- Serveryje dingęs įrašas be ištrynimo žymos laikomas ištrintu. Išvalius serverį, telefone dingtų viskas. Pas mus trina tik aiški ištrynimo žyma.
- `normal-tabs` ieškoma visuose `prefs` įrašuose, nors Firefox kiekvienai programai laiko atskirą. Pas mus skaitomas tik Zen įrašas. Zen ID sutampa su Firefox, tad jei ta pati paskyra naudojama ir kompiuterio Firefox, nustatymas gali dingti – tada tik skaitome.

### Ką imti iš Sideraven (papildo `PROJEKTAS.md` 5 skyrių)

| Failai | Verdiktas |
|---|---|
| `RecordCrypto`, `Hawk`, `SyncStorage`, `ZenRecords`, `ZenMerge` | Imti: nuo Android nepriklauso, tik `java.*`, `javax.crypto`, `org.json` |
| `ZenConnection` | Imti, pakeisti Mozilla `Logger` |
| `SyncBase`, `Canonical` (iš `ZenSyncSettings`) | Imti, saugojimą perrašyti |
| `ZenBlobs` | Vėliau, kai reikės ikonų |
| `zen-contract` pavyzdžiai, `ZenContractTest`, `HttpSyncStorageTest`, `TokenEndpointTest`, `FakeSyncServer` | Imti |
| `DesktopTabSender` | Pavyzdys 3 etapui (naujo tabo įrašo laukai) |
| `ZenSync`, `ZenSyncRunner` | Tik pavyzdys: eiga, dažnis (kas 5 min. ir 3 s po pakeitimo), pirmojo sync variantai |
| `ZenProjection`, `ZenOutbound`, `DesktopSendQueue`, `DesktopView` | Tik pavyzdys, surišta su Sideraven modeliu |
| `ZenSyncPreferences`, `ZenSyncSettings` (likusi dalis) | Neimti: UI. Tik `FenixZenAccount` (10 eilučių) – prisijungimo pavyzdys |

Papildomas šaltinis: **Tara Browser** (buvęs Z-Sync, `Kjell6/Z-Sync`), iš kurio kilę `zen-contract` pavyzdžiai. Jo `shared/contract/SPEC.md` – išsamus formato aprašas. Kodas nuo 2026-12-02 yra GPL-3.0, todėl jo **nekopijuojame**, tik skaitome. Android versija naudoja WebView, ne Gecko.

## 2. Architektūra [S]

```
sync/   grynas Kotlin/JVM modulis be Android: šifravimas, serveris, įrašai, sujungimas
app/    Android: GeckoView, tabų būsena, prisijungimas, minimalus ekranas
```

- **Kodėl atskiras `sync/`:** visa rizikinga logika testuojama kompiuteryje be telefono, prieš netikrą serverį.
- **Naršyklė:** tiesiai ant GeckoView, su savu būsenos modeliu pagal Zen (erdvės, Essentials, aplankai). Prisijungimui – tik Mozillos biblioteka `fxaclient`, be Android Components (2026-12-26). Ne Fenix kopija.
- **Versija:** prisegta `162.0.2`, keliama kartu su Zen. minSdk 26, targetSdk 37, compileSdk 37.2, tik `arm64-v8a`. [T]
- **Viena vieta rašymui.** Visi rašymai eina per vieną klasę, kuri tikrina taisykles 1–5. Kitas kodas serverio rašyti negali.
- **Licencija:** iš Sideraven paimti failai lieka MPL-2.0 su savo antraštėmis.

## 3. Konfliktų taisyklė [S]

Elgiamės taip, kaip Zen, kad abi pusės sutartų:

1. Pasikeitė tik viena pusė – imame ją. Pasikeitė abi – laimi serveris.
2. Išimtis: tabas uždarytas vienur, o pakeistas kitur – lieka pakeistas (neprarandame tabo).
   Uždarytu telefone laikomas tik tas tabas, kurį **vartotojas pats uždarė** (atskiras sąrašas `closed`). Jei tabo tiesiog trūksta, jis grįžta iš serverio.
3. Atidaryto (užkrauto) tabo telefone nuotoliniu būdu neperkrauname. Neužkrautam URL pakeičiame.
4. Jei kompiuteris grąžino savo URL, telefonas savo puslapį palieka, bet **nesiunčia iš naujo, kol vartotojas pats nenueina kitur**. Tai nutraukia begalinį perrašinėjimą.

Pasekmė: jei tas pats tabas atidarytas abiejuose įrenginiuose, juose gali būti skirtingi puslapiai. Be Zen pakeitimų to išvengti negalima.

## 4. Etapai

Kitas etapas pradedamas tik tada, kai ankstesnis atitinka „Baigta, kai“.

### 0. Pasiruošimas

- Atskiras **testinis** Zen profilis ir **testinė** Mozilla paskyra. Rašymo klaida gali uždaryti tikrus tabus, todėl iki 6 etapo rašome tik ten (sprendimas 2026-12-26).
- Testinį Zen paleidžia `tools\zen-test.cmd`: atskiras langas su savo duomenimis aplanke `.zen-test` (ne git'e). Kasdienio Zen profilio, jo sync ir `profiles.ini` jis neliečia, abu gali veikti vienu metu. Prisijungti jame **tik testine** paskyra.
- `services.sync.engine.spaces` ir `zen.spaces-sync.normal-tabs` jame įjungti iš karto (`tools\zen-test.user.js`); Sync nustatymuose ranka įjungti „Settings“.
- Programa iki 6 etapo rašo tik į paskyrą, kurioje yra įrenginys „Zen testas“ (taip vadinasi testinis Zen): prisijungus tikra paskyra, rašymas lieka išjungtas.
- **Baigta, kai:** testinis Zen susisinchronizavęs, jame 2–3 workspace'ai su prisegtais ir aktyviais tabais, vienas su konteineriu.

### 1. Karkasas

- Gradle projektas su `sync/` ir `app/`, `.gitignore`, licencija.
- `sync/`: perkelti Sideraven failai ir testai, ištaisytos klaidos iš 1 skyriaus.
- `app/`: vienas langas, adreso laukas, atidaro puslapį per GeckoView.
- **Baigta, kai:** `sync/` testai žali, telefone atsidaro puslapis.

### 1b. Zen stiliaus GUI

Perkeltas prieš sync (sprendimas 2026-12-26). Sync dalis prisijungs prie jau esančio modelio.

- Šoninė juosta: Essentials tinklelis, prisegti, aplankai, atviri skirtukai, erdvių eilė apačioje. Siaurame ekrane ji išslenka, išlankstytame stovi šalia puslapio.
- Erdvės: kūrimas, ikona, tema (Zen gradiento parinkiklis), braukimas tarp jų, tvarka, trynimas.
- Vilkimas ilgu paspaudimu, meniu, adreso langas su atidarytais skirtukais, uždarymo atšaukimas.
- Skirtukai išlieka uždarius programą; puslapiai kraunami tik atidarius.
- **Baigta, kai:** viskas veikia telefone sulankstytame ir išlankstytame ekrane, testai ir lint žali.

### 2. Tik skaitymas

- Prisijungimas prie Mozilla paskyros, raktai, `spaces` ir `prefs` skaitymas, `meta/global` versija.
- Kompiuterio erdvės, prisegti ir aktyvūs tabai, aplankai ir Essentials – esamoje šoninėje juostoje.
- Rodyti būseną: ar leidžiama rašyti, kiek įrašų neperskaityta.
- Rašymo kodo programoje dar nėra.
- **Baigta, kai:** sąrašas telefone sutampa su testiniu Zen, tada ir su tikru (tik skaitant).

### 2b. Split View kaip Zen kompiuteryje

Sprendimas 2026-12-26 (anksčiau pirmajai versijai buvo nereikalingas).

- Iki 4 skirtukų viename vaizde: greta, vienas po kitu, tinkleliu; dydžiai keičiami tempiant.
- Šoninėje juostoje grupė rodoma kaip vienas elementas, kaip kompiuteryje.
- Iš kompiuterio atėjusios grupės rodomos kaip grupės.
- Į kompiuterį Split View siunčiamas tik įjungus atskirą jungiklį; siunčiama, kas rodoma greta, o skydelių dydžiai ir tvarka lieka kiekvienur savi.
- **Baigta, kai:** veikia išlankstytame ir sulankstytame ekrane, testai ir lint žali.

### 2c. Nustatymai kaip Zen kompiuteryje

Sprendimas 2026-12-26. Pavyzdys – Zen nustatymų langas (`src/zen/settings`, yra ir 1.27.1b, ir 1.28b): kairėje skyriai, dešinėje kortelės su eilutėmis. Telefone siaurame ekrane pirma skyrių sąrašas, tada skyrius. Yra paieška po visus nustatymus.

Taisyklė: rodomas tik tas nustatymas, kuris telefone iš tikrųjų kažką keičia. Numatytosios reikšmės – Zen.

| Zen skyrius | Telefone | Nerodoma ir kodėl |
|---|---|---|
| Bendrieji | Paskyra ir Sync langas (kas sinchronizuojama), numatytoji naršyklė ir klausimas dėl jos, atsisiuntimai (vieta, „Klausti kaskart“) | „Atidaryti ankstesnius langus“: išjungus dingtų atviri skirtukai, o sync tai suprastų kaip uždarymą (6 taisyklė). Paleidimas su kompiuteriu, įspėjimas išeinant, programos atnaujinimai: telefone nėra |
| Išvaizda | Trys išdėstymai (viena juosta, kelios juostos, suskleista), kompaktinis režimas, adreso juosta apačioje / viršuje, juosta dešinėje, naujo skirtuko mygtukas ir jo vieta, svetainių šviesi / tamsi tema | Lango fonas (Mica), juostos spalva pagal puslapį: tik kompiuterio langui |
| Kortelės (Skirtukai) | Iškart pereiti į naują skirtuką, į paskutinį naudotą uždarius, uždaryti grįžtant be istorijos, klausti prieš uždarant kelis, prisegtų adresų atkūrimas paleidus, atskiri konteinerių Essentials | Ctrl+Tab, langai |
| Konteineriai | Sąrašas iš kompiuterio, atskiri slapukai (`contextId`), „Atidaryti konteineryje“ skirtuko meniu | Kūrimas, keitimas, tvarka ir erdvės konteineris – su 5 etapu |
| Nuorodos | Glance, Little Zen, taisyklės, kurioje erdvėje atidaryti (Space Routing), nuorodos iš kitų programų | Taisyklės su kompiuteriu nesinchronizuojamos: Zen jas laiko faile |
| Paieška | Numatytoji sistema, pasiūlymai (numatyta išjungta, kaip Zen), adreso užbaigimas iš istorijos ir žymių, sistemos su raktažodžiais, sava sistema, atkurti numatytąsias | Privatūs langai: telefone jų dar nėra. Paieškos svetainėje klavišas: reikia klaviatūros |
| Kalba | Svetainių kalbos, puslapių vertimas (siūlymas, visada / niekada, kalbos be interneto) | Programos kalba parenkama pagal telefoną (lietuvių arba anglų) arba Android programos nustatymuose. Rašyba: tikrina telefono klaviatūra. Pažymėto teksto vertimas: GeckoView tam neturi API |
| Spartieji klavišai, Integracijos, Mods | – | Reikia klaviatūros, pelės užvedimo arba tai atskiras etapas |
| Papildomi | Sklandus slinkimas, DRM, vaizdas vaizde | Lango ir plokštės nustatymai |
| Privatumas ir saugumas | Apsauga nuo sekimo (standartinė / griežta / pasirinktinė) ir jos išimtys, GPC, tik HTTPS, DNS per HTTPS, pavojingų svetainių blokavimas, istorija (atsiminti, ištrinti), duomenų trynimas ranka ir uždarius | Telemetrija: jos nėra. Vieno puslapio trynimas iš istorijos: vėliau |
| Slaptažodžiai | Žr. 2d | |
| Leidimai | Svetainėms duoti leidimai ir jų atšaukimas | Kitos svetainės slapukai: dingsta po mėnesio arba išvalius slapukus. Pranešimai: svetainės telefone jų dar nesiunčia |
| Prieinamumas | Teksto dydis, visada leisti didinti | |
| Plėtiniai | Žr. 2e | |
| Apie | Versija, variklis, Zen naujienos, privatumas, licencijos | |

- Dizainas – Zen kortelės ir eilutės visiems skyriams, taip pat tiems, kurie kompiuteryje dar yra seni Firefox puslapiai (sprendimas 2026-12-29).
- Būsena 2026-12-29: visi lentelės punktai parašyti; telefone patikrinta tik dalis (žr. `PROJEKTAS.md` „Būsena“). Vertime atskirai patikrinti „Atgal“ į išverstą puslapį: tokį Gecko grąžina iš atminties ir apie jį nieko nepraneša, tad būseną prisimena programa.
- **Baigta, kai:** kiekvienas rodomas nustatymas patikrintas telefone (pakeitus matyti skirtumas), testai ir lint žali.

### 2d. Slaptažodžiai ir kiti Sync duomenys

- Iš tos pačios paskyros, tik skaitymas: `passwords` (pildymas svetainėse), `bookmarks` ir `history` (adreso pasiūlymuose). Viskas ateina prisijungus iš karto, kaip desktop; kiekvieną galima išjungti Sync lange.
- Slaptažodžiai telefone laikomi tik užšifruoti Android Keystore raktu; sąrašas (paieška, kopijavimas) rodomas tik atrakinus telefono apsauga (pirštas, PIN) ir į ekrano vaizdus nepatenka.
- Pildoma tik toje pačioje svetainėje (`origin`), niekada kitoje. Kai tinka vienas prisijungimas, jis įrašomas iš karto; išjungus „Užpildyti prisijungimus“ puslapis negauna nieko, kol naudotojas nepasirinko.
- Įrašymas atgal į paskyrą – atskiras sprendimas vėliau. Iki jo telefone nėra ir naujų slaptažodžių išsaugojimo, keitimo, generavimo bei įspėjimų apie nutekėjimus.
- Būsena 2026-12-29: skaitymas ir pildymas telefone veikia tikroje paskyroje; slaptažodžių sąrašas telefone dar nepatikrintas.
- **Baigta, kai:** prisijungimo forma užsipildo pasirinkus, išjungus ar atsijungus duomenys telefone ištrinami, Copilot peržiūra švari.

### 2e. Plėtiniai

Zen įmontuoto blokavimo neturi: pirmo paleidimo lange siūlo uBlock Origin iš Mozilla parduotuvės. Telefone taip pat.

- Nustatymai → Plėtiniai: uBlock Origin vienu paspaudimu, kiti – iš `addons.mozilla.org` puslapio; įjungti, išjungti, pašalinti, leidimai, atnaujinimas.
- Prieš diegiant ir prieš naują leidimą visada klausiama ir parodoma, ką plėtinys galės. Tinka tik Mozillos pasirašyti plėtiniai.
- Plėtinio mygtukas – prie adreso, jo langas atsidaro iš apačios.
- Plėtiniai su kompiuteriu nesinchronizuojami: kompiuterio plėtiniai dažnai telefone neveikia.
- Dar nėra: plėtinių pačių pradedami atsisiuntimai.
- **Baigta, kai:** uBlock Origin telefone įdiegtas, blokuoja reklamas, jo langas ir nustatymai atsidaro, išjungus ir pašalinus nieko nelieka.

### 3. Naujas tabas iš telefono

- Rašymo klasė su taisyklėmis 1–5, paskutinės žinomos būsenos saugojimas.
- Pirmojo prisijungimo klausimas (9 taisyklė), privačių tabų atmetimas (8 taisyklė).
- Telefono tabas turi nuolatinį Zen `tabId`, kuris išlieka perkrovus programą.
- Testas visam keliui: perskaityti įrašą su nepažįstamais laukais → pakeisti URL → sujungti → patikrinti, kad išsiųsta su visais laukais.
- Gyvai patikrinti, ar serveris priima `X-If-Unmodified-Since: 0.00` („sukurti tik jei nėra“). [?]
- **Baigta, kai:** tabas atsiranda reikiamame workspace'e ir nedingsta bei nesidubliuoja po kelių sync abiejose pusėse. Patikrinta 1.3 prielaida, kad `space` rašyti nereikia.

### 4. Naršymas, uždarymas, perkėlimas, prisegimas

- Naršymas su uždelsimu ir 3 skyriaus taisyklėmis. Testas: kompiuteris grąžina seną URL, telefono tabas lieka savo puslapyje → pakartotinio siuntimo nėra.
- Uždarymas ir pakartotinis atidarymas keičia `closed` ir tabų sąrašą vienu veiksmu.
- Uždarymas = ištrynimo įrašas. Siunčiamas tik kai vartotojas tabą **uždarė pats**, ne kai jo „trūksta“ sąraše (6 ir 7 taisyklės).
- **Baigta, kai:** veikia abi kryptys, o šie bandymai nieko neištrina: priverstinis programos sustabdymas, telefono perkrovimas, tabo iškrovimas iš atminties, dingęs internetas sync viduryje.

### 5. Workspace'ai

- Kūrimas, pervadinimas, eilės tvarka (`layout`), tabų tvarka (`children`), trynimas su patvirtinimu.
- **Baigta, kai:** veikia abi kryptys, nepažįstami laukai (`theme`, `live`) lieka nepakeisti.

### 6. Be interneto ir perėjimas prie tikrų duomenų

- Pakeitimų eilė, kartojimas, `Retry-After`/`X-Weave-Backoff`, atnaujinimas programai grįžus į ekraną.
- Prieš pirmą rašymą į tikrą paskyrą: Zen profilio kopija ir `spaces` kolekcijos kopija telefone.
- **Baigta, kai:** kelios dienos su tikra paskyra be dingusių ar dvigubų tabų.

### 7. Greitis

- `PROJEKTAS.md` 1.4 punktas (Chromium greičio sprendimai Gecko varikliui) – atskiras tyrimas. Siūlau pradėti tik čia, nes tam reikia kompiliuoti patį Gecko.

## 5. Saugumo taisyklės → testai

| Taisyklė | Etapas | Testas |
|---|---|---|
| 1. `normal-tabs` įjungtas | 3 | Nėra, `null`, `false` → aktyvus tabas nerašomas |
| 2. Versija ≤ 3 | 3 | `meta/global` = 4 → jokio rašymo |
| 3. Pilnas nuskaitymas | 1, 3 | Nutrūkęs puslapiavimas, sugadintas HMAC → jokių trynimų |
| 4. Sąlyginis rašymas | 1, 3 | 412 → perskaito iš naujo, ne perrašo |
| 5. Nepažįstami laukai | 3 | Papildomas laukas grįžta nepakeistas |
| 6. Tuščias startas | 4 | Tuščia sesija → 0 trynimų |
| 7. Iškrautas tabas | 4 | Iškrovimas → 0 trynimų |
| 8. Privatūs tabai | 3 | Privataus tabo nėra jokiame rašyme |
| 9. Pirmas prisijungimas | 3 | Be pasirinkimo nerašoma nieko |

## 6. Kas ką daro

- **1 etapas** skyla į dvi nepriklausomas dalis: `sync/` ir `app/`. Galima leisti lygiagrečiai.
- **2 etapas:** prisijungimas ir skaitymas – vienas agentas, sąrašo ekranas – kitas.
- **3–6 etapai** eina iš eilės: visi keičia tą pačią rašymo logiką.
- **Peržiūra:** kiekvieno etapo pakeitimus prieš užbaigiant peržiūri Copilot (sprendimas 2026-12-26).

## 7. Rizikos

| Rizika | Ką darome |
|---|---|
| Prisijungimui reikia OAuth kliento ID; savo neturime. `reference-browser` ID viešas, bet priklauso Mozillai ir gali būti išjungtas | Naudojame jį (veikia nuo 2026-12-26). Išjungus niekas neprisijungs, kol nepakeisime `CLIENT_ID` ir neišleisime naujos versijos; telefono skirtukai lieka |
| Zen pakeis formatą (versija 4) | Programa pereina į tik skaitymą |
| Sync nėra momentinis | Vėlavimą išmatuoti 3 etape |
| Klaida ištrina tikrus tabus | Testinė paskyra iki 6 etapo, profilio kopija prieš perėjimą |

## 8. Viešinimas

Repo `juntulis/stillwater` viešas nuo 2026-12-29, pirma versija – v0.1.0 (GitHub „Releases“, pavadinime – „early alpha“). Prieš tai padaryta: savas vardas ir ikona, `LICENSE`, `legal/licenses.md`, `legal/privacy.md`, pastaba „nesusijusi su Zen ir Mozilla“, iš failų pašalinti asmeniniai duomenys, Sync serveriams programa prisistato savo vardu, švari git istorija, kodo nuoroda skiltyje „Apie“ (to reikalauja MPL-2.0).

Galioja ir lieka padaryti:

- **Pasirašymas:** platinamą versiją pasirašo savininkas; tam skirtas failas laikomas ne repo, su atsargine kopija. Jį pametus, programos atnaujinti nebeįmanoma.
- **Naujos versijos** – su didesniu `versionCode`. Saugumo pataisymai naudotojus pasiekia tik taip, o Gecko atnaujinamas maždaug kas mėnesį.
- **Mozillos kliento ID** (7 skyrius): sprendimas 2026-12-29 – viešoje versijoje sync lieka su `reference-browser` ID, nes dėl sync programa ir kuriama. Įspėjimas yra README ir prie prisijungimo mygtuko. Dabar, kai repo viešas, paprašyti Mozillos savo ID.
- **Mozillos sąlygos** svetimiems Sync klientams: privatumo aprašas turi likti viešai pasiekiamas.
- **Sync klaidos kitų žmonių duomenims** – didžiausia rizika. 6 etapas dar nebaigtas, todėl siuntimas pradžioje išjungtas, o README ir versijos aprašyme yra įspėjimas.
- **Platinimas – per GitHub** (sprendimas 2026-12-29). Google Play taisyklės netikrintos. F-Droid netiktų dėl neatviros `play-services-fido`.
- Kodo paketų pervadinimas iš `dev.zenmobile` – nebūtinas, naudotojas jų nemato.
