# Akcomat

Android aplikace na akce z letáků: **Lidl, Kaufland, Penny, Hyper Albert Šumperk** (přes Kupi.cz) a **Rohlík** na jednom místě.

- akce pro zvolenou lokalitu (výchozí Mohelnice), filtrování podle obchodu, kategorie a hledání,
- u každé akce hodnocení **„Je to opravdu sleva?“** z historie cen (nejnižší a průměrná akční cena, běžná cena),
- srovnání stejného výrobku v dalších obchodech,
- nákupní košík rozdělený podle obchodů, sdílení seznamu,
- učení zvyků: po nákupu „Nakoupeno“ → aplikace sleduje, co a jak často se kupuje, a zvýrazní to v akcích,
- hlídání výrobků a slov s upozorněním, když jsou v akci,
- společný košík pro domácnost přes vlastní soukromý GitHub repozitář (token zůstává jen v telefonu),
- černá skříňka: záznam chyb, který jde poslat jako TXT,
- automatické aktualizace a tlačítko „Pozvat“.

## Instalace

Stáhni [Akcomat.apk](https://github.com/Ladirp/akcomat/releases/download/Latest%26Greatest/Akcomat.apk), otevři ho a povol „Instalovat neznámé aplikace“.

## Sestavení

Každý push do `main` sestaví APK v GitHub Actions a vydá ho jako release `Latest&Greatest`.

Složka `archive/` obsahuje starší, už nepoužívané části (Firebase, GitHub Pages, záložní čtení přes WebView) jen pro přehled.
