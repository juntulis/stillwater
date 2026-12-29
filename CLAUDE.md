# Stillwater (anksčiau „Zen browser“)

## Kas tai

Asmeninis eksperimentinis projektas, ruošiamas viešinti. Kuriama **sava Android naršyklė** pagal Zen desktop. Ne Sideraven forkas – iš Sideraven imamos tik naudingos dalys.

**Pirmas ir svarbiausias tikslas:** dvikryptis visų aktyvių tabų ir workspace'ų sinchronizavimas tarp kompiuterio Zen ir telefono.

Pirmajai versijai **nereikia:** Zen Mods, savas sync serveris. Split View reikia, kaip Zen desktop (sprendimas 2026-12-26).

## Technologijos

- **Variklis:** Gecko (tas pats kaip Zen desktop Firefox pagalba)
- **Android UI:** Kotlin (atskirta programa, ne Zen desktop kodas – tiesiogiai nesusibuildins)
- **Sync:** Firefox Sync infrastruktūra, kolekcija `spaces`, formato versija 3
- **Šifravimas / prisijungimas:** imama iš Sideraven (`RecordCrypto`, `Hawk`, `ZenConnection`, `SyncStorage`)
- **Zen desktop nuoroda:** `zen-browser/desktop` commit `77ebce8` (2026-12-24, Zen 1.28b, Firefox 162.0.2)
- **Sideraven nuoroda:** `Dweep4269/sideraven` v1.4.1 (2026-12-20), MPL-2.0

## Planuojama struktūra (pasiūlymas, nenuspręsta)

```
app/
  src/main/java/.../
    sync/          ← Sync logika (iš Sideraven pritaikyti failai)
    model/         ← Savas duomenų modelis (tab, space, folder, container)
    ui/            ← Android UI (kol kas minimalus)
  src/test/        ← Zen formato kontrakto testai (būtina imti iš Sideraven)
```

Sync etapai (iš eilės, nešokti į priekį):

1. **Tik skaitymas** – prisijungti, iššifruoti, parodyti workspace'us ir tabus
2. **Naujas tabas** iš telefono atsiranda kompiuteryje
3. **Naršymas, uždarymas, perkėlimas** tarp workspace'ų
4. **Workspace'ų kūrimas ir keitimas**
5. **Darbas be interneto ir konfliktų sprendimas**
6. Šiokia tokia UI

## Kaip paleisti / testuoti

Projekto kontekstas (sprendimai, kodo sandara, komandos, būsena) – `docs/PROJEKTAS.md`: perskaityk prieš pradėdamas darbą. `README.md` ir `README.lt.md` skirti naudotojams: trumpi, abu keičiami kartu. Testai: `./gradlew :sync:test :app:testDebugUnitTest :app:lintDebug`.

## Taisyklės agentui

- **Kalba su savininku:** lietuviškai.
- **Jokių slaptažodžių, rakų ar prisijungimo duomenų** į repo – niekada. Taip pat jokių asmeninių duomenų: vardų, el. pašto, telefono modelio, naršymo turinio.
- **Kiekvieną reikšmingą žingsnį** aprašyti `docs/PROJEKTAS.md` arba commit žinutėje.
- **Sync saugumo taisyklės yra privalomos** (visos 9 iš aprašymo žemiau) – jų negalima apeiti:
  1. Aktyvius tabus rašyti tik kai kompiuteryje įjungtas `zen.spaces-sync.normal-tabs`.
  2. Prieš rašant patikrinti `spaces` versiją `meta/global`; jei > 3 – tik skaityti.
  3. Prieš rašant nuskaityti visą kolekciją; jei kas nenuskaityta – nieko netrinti.
  4. Rašyti su `X-If-Unmodified-Since`; gavus konfliktą – perskaityti iš naujo.
  5. Nepažįstamus laukus grąžinti nepakeistus.
  6. Tuščias tabų sąrašas starto metu **nėra** ištrynimas; siųsti trynimus tik po pilno atkūrimo.
  7. Android'ui iškrovus tabą iš atminties – nelaikyti uždarytu.
  8. Privačių tabų **niekada** nesinchronizuoti.
  9. Pirmą kartą prisijungus klausti: sujungti, imti iš kompiuterio ar palikti atskirai.
- **Nekeisti Zen desktop pusės** – ten viskas jau veikia, reikia tik įjungti prefs.
- **Zen stiliaus GUI – prieš sync** (sprendimas 2026-12-26, `docs/PLANAS.md` 1b etapas).

## Atviri klausimai

- **Android build sistema:** KTS/Gradle versija, minimum SDK, tikslinė SDK – (patikslinti)
- **Sideraven `ZenSync` ir kiti failai:** aprašymas nutrauktas ties `ZenSyncRu...` – reikia pilno sąrašo, ką imti ir ko ne.
- **Firefox Sync prisijungimas telefone:** ar naudojamas tas pats Mozilla accounts kaip desktop, ar atskiras?
- **Tabų konfliktų sprendimo strategija:** last-write-wins ar klausti vartotojo?
- **Repo vieta:** kur sukursime GitHub repozitoriją?
- **Testavimas:** kokią įrangą naudosime – tik vienas telefonas, ar galima emuliatorius?
- **Prieš viešinant:** kas dar liko – `docs/PLANAS.md` 8 skyrius.
