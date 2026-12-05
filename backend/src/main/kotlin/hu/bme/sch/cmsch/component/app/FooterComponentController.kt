package hu.bme.sch.cmsch.component.app

import hu.bme.sch.cmsch.component.ComponentApiBase
import hu.bme.sch.cmsch.service.ControlPermissions
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.RequestMapping

@Controller
@RequestMapping("/admin/control/component/footer")
@ConditionalOnBean(ApplicationComponent::class)
class FooterComponentController(
    services: ComponentApiServices,
    component: FooterComponent,
) : ComponentApiBase(
    services,
    component,
    ControlPermissions.PERMISSION_CONTROL_FOOTER,
    componentMenuName = "Lábléc",
    componentMenuIcon = "footprint",
    insertComponentCategory = false,
    componentCategory = ApplicationComponent.STYLING_CATEGORY,
    documentationMenuName = "Lábléc Dokumentáció",
    documentationMarkdown = """
A **Lábléc** a felhasználói oldalak alján minden oldalon megjelenő sáv. A beállításai a **Stílus** kategória **Lábléc** menüpontjában találhatók, a színei (**Footer színe**, **Footer alsó sáv színe**, **A footerre alkalmazott filter**) viszont a **Stílus beállítások** menüpontban állíthatók, világos és sötét témához külön.

## Felépítés

- Bal oldalon a **Footer szöveg**, mellette a szervező logója a linkjeivel és a Kir-Dev logó.
- Felette a támogatói logósáv három oszloppal (**Fő Támogatóink**, **Kiemelt Támogatóink**, **Többi Támogatónk**), legalul pedig egy fix, nem állítható sáv (Made with ♥ by Kir-Dev / Minden jog fenntartva, az aktuális évszámmal).

## Lábléc

- **Minimalisztikus lábléc** – elrejti a támogatói logósávot, valamint a szervező linkjeit (Weboldal, Facebook, Instagram); csak a logók, a **Footer szöveg** és az alsó sáv maradnak.
- **Esemény szervezőjének a logója** – feltölthető kép vagy URL; ha üres, nem jelenik meg kép. **Esemény szervezőjének alt szövege** – ha a kép nem tölt be, ez látszik.
- **Esemény szervezőjének oldala** – a logó melletti Weboldal link. **Facebook url**, **Instagram url** – üresen hagyva az adott ikon nem jelenik meg.
- **Footer szöveg** – a lábléc szöveges tartalma, Markdown formázással, több sorban is írható.
- **A kir-dev oldala**, **A kir-dev kapcsolat linkje** – a Kir-Dev logó melletti linkek, csak **Fejlesztő** (SUPERUSER) szerepkörrel szerkeszthetők.

## Támogatók

A **Fő Támogatóink**, **Kiemelt Támogatóink** és **Többi Támogatónk** csoport ugyanúgy működik, mindegyik egy oszlop a logósávban:

- **Oszlop címe** – a logók fölé kerülő cím (alapértéke a csoport neve); üresen hagyva nem jelenik meg cím.
- **BME logó**, **BME VIK logó**, **Schönherz logó**, **schdesign logó** – beépített logók, alapból kikapcsolva.
- **További … logók**, **… alt szövegei**, **… weboldalai** – vesszővel elválasztott listák, alapból üresek, és pozíció szerint párosulnak: az első logóhoz az első alt szöveg és az első weboldal tartozik. Ha egy weboldal üres, az adott logó nem lesz kattintható.
- Egy oszlop csak akkor jelenik meg, ha van bekapcsolt beépített logója vagy legalább egy további logója; ha egyik oszlop sem jelenik meg, a teljes logósáv elmarad. Külön láthatósági kapcsoló nincs.

## Figyelmeztetések

- A logó, alt szöveg és weboldal listák mindig ugyanannyi és ugyanolyan sorrendű elemet tartalmazzanak, különben elcsúsznak az alt szövegek és a linkek.
- A támogatói sáv a **Minimalisztikus lábléc** bekapcsolása esetén nem jelenik meg, hiába állítod be a többi beállítást.
- A Kir-Dev logó és linkjei az admin felületről nem kapcsolhatók ki, csak a frontend `VITE_HIDE_KIR_DEV_IN_FOOTER` beállításával.
"""
)
