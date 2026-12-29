# Stillwater

Neoficiali [Zen Browser](https://zen-browser.app) versija Android telefonams, kuriama pagal atvirą Zen kodą.

[English](README.md)

<p align="center"><img src="docs/screenshots/unfolded-tabs.png" width="600" alt="Stillwater išlankstytame telefone: kairėje skirtukai, dešinėje puslapis"></p>

Kompiuteryje naudoju Zen ir norėjau tų pačių erdvių bei skirtukų telefone. Zen Android versijos neturi, bet jo kodas atviras, todėl pradėjau pats kelti jį į telefoną. Dabar programa jau tiek veikia, kad gali išbandyti ir kiti.

> Stillwater nesusijusi su Zen Browser ir Mozilla: jos šio projekto nekūrė, neremia ir netikrina.

## Ką ji moka

- **Tavo Zen erdvės telefone.** Atviri ir prisegti skirtukai, aplankai bei Essentials ateina per Firefox Sync. Jei leisi, pakeitimai iš telefono grįš ir į kompiuterį.
- **Atrodo ir veikia kaip Zen.** Erdvių temos, Split View iki keturių puslapių, Glance, kompaktinis režimas, tie patys trys išdėstymai.
- **Variklis – Gecko**, tas pats kaip Firefox ir Zen, todėl veikia uBlock Origin ir kiti plėtiniai.
- **Slaptažodžiai, žymės ir istorija** iš tos pačios Mozilla paskyros. Telefonas juos tik skaito.
- Puslapių vertimas pačiame telefone, vaizdas vaizde, atsisiuntimai.
- Išlankstytame telefone ar planšetėje šoninė juosta stovi šalia puslapio, paprastame telefone išslenka virš jo: perbrauk į dešinę bet kurioje puslapio vietoje.

<p align="center">
  <img src="docs/screenshots/folded-page.png" width="250" alt="Puslapis paprastame telefone">
  <img src="docs/screenshots/folded-sidebar.png" width="250" alt="Šoninė juosta su erdve">
  <img src="docs/screenshots/folded-settings.png" width="250" alt="Išvaizdos nustatymai">
</p>

<p align="center"><img src="docs/screenshots/unfolded-split.png" width="600" alt="Du puslapiai šalia vienas kito, Split View"></p>

## Iš ko ji padaryta

Kompiuterinio Zen kodas atviras: [zen-browser/desktop](https://github.com/zen-browser/desktop), licencija – Mozilla Public License 2.0. Juo Stillwater ir remiasi, bet tiesiog sukompiliuoti jo Android sistemai neišeina: jis pastatytas ant kompiuterinės Firefox sąsajos, kurios telefone nėra. Todėl dalys po vieną perkeliamos į Android programą, parašytą Kotlin kalba:

- **Paimta iš Zen kodo:** kaip apskaičiuojamos erdvių temų spalvos.
- **Parašyta iš naujo pagal Zen kodą:** erdvės, aplankai, Essentials, Split View, Glance, nustatymai ir sinchronizuojamų skirtukų formatas.
- **Iš Mozillos:** variklis – oficiali Gecko versija Android sistemai.
- **Iš [Sideraven](https://github.com/Dweep4269/sideraven),** kito atviro kodo projekto: šifravimo ir sync kodo pradžia.

Zen kūrėjai šios programos nedarė, todėl apie jos klaidas rašyk čia, ne jiems.

## Prieš diegiant

Tai ankstyva bandomoji versija. Pirma perskaityk:

- **Sync klaida gali uždaryti ar pakeisti skirtukus kompiuteryje.** Siuntimas išjungtas, kol pats jo neįjungi. Prieš įjungdamas pasidaryk Zen profilio kopiją arba bandyk su atskira Mozilla paskyra.
- **Sync kada nors gali nustoti veikti.** Prisijungiama viešu Mozillos pavyzdinės naršyklės ID, nes savo projektas dar neturi. Jei Mozilla jį išjungs, sync neveiks, kol išeis nauja versija. Skirtukai liks, kur buvę.
- **Atnaujink programą.** Variklis yra jos viduje, todėl saugumo pataisymai ateina tik su nauja Stillwater versija.
- Programa rodoma lietuviškai, jei tokia telefono kalba, kitiems – angliškai.
- Privačių skirtukų ir svetainių pranešimų dar nėra. Telefone pakeistos erdvės ir aplankai lieka tik telefone.

## Diegimas

Reikia Android 8 ar naujesnės ir 64 bitų ARM telefono – toks yra beveik kiekvienas pastarųjų metų telefonas.

1. Iš [Releases](../../releases) atsisiųsk APK ir atidaryk.
2. Android paklaus, ar leisti diegti iš šio šaltinio. Leisk.

Google Play jos nėra.

## Kaip pasiimti skirtukus iš Zen

Kompiuteryje:

1. Zen naršyklėje prisijunk prie Mozilla paskyros ir įjunk sinchronizavimą.
2. Atidaryk `about:config` ir nustatyk `services.sync.engine.spaces` į `true`. Taip sinchronizuojamos erdvės, prisegti skirtukai ir Essentials.
3. Jei nori ir paprastų atvirų skirtukų, nustatyk `zen.spaces-sync.normal-tabs` į `true` ir sinchronizuojamų dalykų sąraše pažymėk „Settings“. Be to telefonas nežino, ar tuos skirtukus galima keisti, todėl juos tik rodo.

Telefone:

1. Atidaryk šoninę juostą ir paspausk krumpliaratį apačioje.
2. Skyriuje **Bendrieji** paspausk **Prisijungti…**. Paskyrai reikia Mozilla slaptažodžio: vien prisijungimas per Google sinchronizuotų duomenų neatrakina.
3. Erdvės atsiras po akimirkos.

Kad pakeitimai keliautų ir iš telefono, atidaryk **Sync nustatymai…** ir įjunk **Siųsti pakeitimus**. Pirma pamatysi, kas kompiuteryje pasikeis. Zen pakeitimus dažniausiai pasiima per dešimt minučių, o paspaudus „Sync Now“ – iškart.

## Privatumas

Savo serverio, statistikos ir gedimų ataskaitų nėra. Sinchronizuojami duomenys užšifruojami tavo įrenginiuose ir keliauja tik tarp jų ir Mozillos. Plačiau: [legal/privacy.lt.md](legal/privacy.lt.md).

## Jei kas neveikia

Sukurk „Issue“: parašyk telefono modelį, Android versiją ir ką darei prieš pat klaidą. Nedėk adresų ir ekrano vaizdų, kurių nenorėtum rodyti visiems. Projektą darau laisvalaikiu, todėl atsakymo gali tekti palaukti.

## Kaip susikompiliuoti pačiam

Reikia JDK 21 ir Android SDK su platforma `android-37.2`.

```
./gradlew :app:assembleDebug
./gradlew :sync:test :app:testDebugUnitTest :app:lintDebug
```

Kodo sandara ir kaip veikia sync: [docs/PROJEKTAS.md](docs/PROJEKTAS.md).

## Padėka

[Zen](https://github.com/zen-browser/desktop) – už pačią naršyklę ir atvirą jos kodą. [Sideraven](https://github.com/Dweep4269/sideraven) ir [Z-Sync](https://github.com/Kjell6/Tara-Browser) – už šifravimo ir sync kodo pradžią. Mozillai – už Gecko, [Ionicons](https://github.com/ionic-team/ionicons) – už erdvių ikonas. Didelė kodo dalis parašyta padedant Claude.

Kodas platinamas pagal [Mozilla Public License 2.0](LICENSE). Viskas, kas paimta iš kitur, surašyta [legal/licenses.md](legal/licenses.md), o ekrano vaizdų nuotraukos – [CREDITS.md](docs/screenshots/CREDITS.md).
